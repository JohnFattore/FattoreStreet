package com.fattorestreet.sec_api.marketdata;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

import com.fattorestreet.sec_api.corporateaction.PriceAdjustmentService;
import com.fattorestreet.sec_api.repository.DailyPriceRepository;
import com.fattorestreet.sec_api.util.MarketTime;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * One-shot entrypoint for running the IEX HIST price load and then exiting.
 *
 * <p>Activated only when {@code app.run-mode=hist-load} (env {@code APP_RUN_MODE=hist-load}); in the
 * default {@code server} mode this bean is not created and the application serves the API as usual.
 * Designed for an ephemeral Fargate scheduled task: the task <em>is</em> the work, so there is no
 * inbound HTTP call and no JWT verification. The application still boots as a normal web app (the
 * runner executes once the context is up, then exits) — port 8080 binds but receives no traffic
 * inside the isolated task, which keeps the boot path identical to the running service.
 *
 * <p>After a successful load, the corporate-action price adjustment runs (no force) unless
 * {@code app.hist-load.adjust-enabled=false}: the newly loaded rows have NULL adjusted columns, which
 * selects exactly the tickers needing recomputation, and the service's rolling staleness window plus
 * price-jump trigger keep SEC detection fresh. yfinance validation is never invoked here (dev-only
 * diagnostics).
 *
 * <p>{@code app.hist-load.equity-only=true} (env {@code HIST_LOAD_EQUITY_ONLY}) restricts the adjustment
 * phase to non-fund tickers. ETF detection has no XBRL equivalent, so it fetches hundreds of filings per
 * fund against the SEC rate limit and dominates the task's runtime; the scheduled Fargate task sets this
 * so the nightly run stays short, leaving ETFs to the admin endpoint. Defaults to {@code false} so a
 * manual {@code hist-load} run still covers everything.
 *
 * <p>Exit codes (surfaced as the container exit code): {@code 0} on completion, {@code 1} when the
 * load throws, every attempted day failed, the adjustment phase throws, or the newest price in
 * {@code daily_prices} is older than {@value #MAX_PRICE_AGE_DAYS} days after the run. Per-day errors
 * with at least one day processed exit {@code 0} — the load is idempotent ({@code existsByTradeDate}
 * skips), so the next run retries; per-ticker adjustment failures also exit {@code 0} because failed
 * tickers keep NULL adjusted columns and are retried next run.
 *
 * <p>The staleness check exists because a day IEX never publishes is indistinguishable from one it
 * withholds: both answer 403, so a revoked feed or a renamed file would otherwise finish every night
 * with {@code processed=0} and no alert.
 */
@Component
@ConditionalOnProperty(name = "app.run-mode", havingValue = "hist-load")
public class HistLoadRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(HistLoadRunner.class);

    /**
     * Calendar days the newest stored price may lag today before the run fails. A healthy run lags
     * by up to 5: the 02:00 ET run never sees the previous day's file (IEX posts it around 05:00–09:00
     * ET), and a holiday next to a weekend adds up to two more days. So 6 alerts after roughly three
     * missed trading days, without false alarms on long weekends.
     */
    static final int MAX_PRICE_AGE_DAYS = 6;

    private final IexHistService iexHistService;
    private final PriceAdjustmentService priceAdjustmentService;
    private final DailyPriceRepository dailyPriceRepository;
    private final ConfigurableApplicationContext context;

    @Value("${app.hist-load.days:20}")
    private int days;

    @Value("${app.hist-load.adjust-enabled:true}")
    private boolean adjustEnabled;

    @Value("${app.hist-load.equity-only:false}")
    private boolean equityOnly;

    public HistLoadRunner(IexHistService iexHistService,
                          PriceAdjustmentService priceAdjustmentService,
                          DailyPriceRepository dailyPriceRepository,
                          ConfigurableApplicationContext context) {
        this.iexHistService = iexHistService;
        this.priceAdjustmentService = priceAdjustmentService;
        this.dailyPriceRepository = dailyPriceRepository;
        this.context = context;
    }

    @Override
    @SuppressFBWarnings(
            value = "DM_EXIT",
            justification = "One-shot Fargate task: exiting the JVM with the load's status code is"
                    + " how the task reports success or failure to EventBridge. SpringApplication.exit"
                    + " runs shutdown hooks first, so this is the documented Spring Boot pattern for"
                    + " a task that must propagate an exit code.")
    public void run(ApplicationArguments args) {
        int exitCode = runLoad();
        // Terminate the JVM so the ephemeral task stops. SpringApplication.exit runs shutdown hooks.
        System.exit(SpringApplication.exit(context, () -> exitCode));
    }

    /**
     * Runs the load, then the price adjustment, and returns the process exit code: {@code 0} on
     * completion (including per-day load errors as long as something was processed, and per-ticker
     * adjustment failures, since both phases are idempotent and retry next run), {@code 1} when the
     * load throws, every attempted day failed, the adjustment phase throws, or the stored prices are
     * stale. Adjustment still runs when prices are stale: the rows that did load need it either way.
     */
    int runLoad() {
        long startTime = System.currentTimeMillis();
        log.info("Starting one-shot IEX HIST load (days={})", days);
        try {
            Map<String, Object> result = iexHistService.loadHistData(days);
            long elapsedMs = System.currentTimeMillis() - startTime;
            int processed = ((Number) result.getOrDefault("processed", 0)).intValue();
            int errors = ((Number) result.getOrDefault("errors", 0)).intValue();
            log.info("IEX HIST load finished in {}m {}s -- processed={}, skipped={}, notAvailable={}, errors={}",
                    elapsedMs / 60000, (elapsedMs % 60000) / 1000,
                    processed, result.get("skipped"), result.get("notAvailable"), errors);
            if (errors > 0 && processed == 0) {
                log.error("Every attempted day failed; exiting non-zero so the task is marked failed.");
                return 1;
            }
        } catch (Exception e) {
            log.error("IEX HIST load failed", e);
            return 1;
        }
        int adjustmentExit = runAdjustment();
        int freshnessExit = checkFreshness();
        return Math.max(adjustmentExit, freshnessExit);
    }

    private int checkFreshness() {
        LocalDate today = LocalDate.now(MarketTime.MARKET);
        Optional<LocalDate> latest = dailyPriceRepository.findLatestTradeDate();
        if (latest.isEmpty()) {
            log.error("daily_prices is empty after the load; exiting non-zero so the task is marked failed.");
            return 1;
        }
        LocalDate oldestAllowed = today.minusDays(MAX_PRICE_AGE_DAYS);
        if (latest.get().isBefore(oldestAllowed)) {
            log.error("Newest price is {}, more than {} days before {}: IEX files are not reaching us"
                            + " (feed withheld, URL changed, or every download failing). Exiting non-zero.",
                    latest.get(), MAX_PRICE_AGE_DAYS, today);
            return 1;
        }
        log.info("Newest price is {} (within {} days)", latest.get(), MAX_PRICE_AGE_DAYS);
        return 0;
    }

    private int runAdjustment() {
        if (!adjustEnabled) {
            log.info("Price adjustment disabled (app.hist-load.adjust-enabled=false); skipping");
            return 0;
        }
        long startTime = System.currentTimeMillis();
        log.info("Starting corporate-action price adjustment (equityOnly={})", equityOnly);
        try {
            PriceAdjustmentService.AdjustmentOptions options =
                    new PriceAdjustmentService.AdjustmentOptions(false, false, equityOnly, false);
            Map<String, Object> result = priceAdjustmentService.adjustAllTickers(options);
            long elapsedMs = System.currentTimeMillis() - startTime;
            log.info("Price adjustment finished in {}m {}s -- tickersProcessed={}, failedTickers={}, "
                            + "scheduledDetections={}, jumpTriggeredDetections={}, pricesUpdated={}, snappedActions={}",
                    elapsedMs / 60000, (elapsedMs % 60000) / 1000,
                    result.get("tickersProcessed"), result.get("failedTickers"),
                    result.get("scheduledDetections"), result.get("jumpTriggeredDetections"),
                    result.get("totalPricesUpdated"), result.get("totalSnappedActions"));
            return 0;
        } catch (Exception e) {
            log.error("Price adjustment failed", e);
            return 1;
        }
    }
}
