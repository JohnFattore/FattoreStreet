package com.fattorestreet.sec_api.marketdata;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.fattorestreet.sec_api.model.DailyPrice;
import com.fattorestreet.sec_api.repository.DailyPriceRepository;
import com.fattorestreet.sec_api.util.MarketTime;
import com.fattorestreet.sec_api.util.PcapParser;
import com.fattorestreet.sec_api.util.PcapParser.TradeReport;

@Service
public class IexHistService {

    private static final Logger log = LoggerFactory.getLogger(IexHistService.class);
    /**
     * Public GCS object for one day's TOPS capture; {@code %1$s} is the {@code yyyyMMdd} date. IEX
     * retired the JSON index at {@code iextrading.com/api/1.0/hist} (it answers 403), so the link is
     * built from the date instead of looked up. The bucket allows anonymous object reads but not
     * listing, so a day that was never published (holiday, not yet uploaded) answers 403, not 404.
     */
    private static final String TOPS_URL_TEMPLATE =
            "https://iex.storage.googleapis.com/data/feeds/%1$s/%1$s_IEXTP1_TOPS1.6.pcap.gz";
    private static final DateTimeFormatter KEY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private static final String USER_AGENT = "FattoreStreet/1.0";

    private static final Set<MonthDay> NYSE_HOLIDAYS = Set.of(
            MonthDay.of(1, 1),   // New Year's Day
            MonthDay.of(6, 19),  // Juneteenth
            MonthDay.of(7, 4),   // Independence Day
            MonthDay.of(12, 25)  // Christmas Day
    );

    private final DailyPriceRepository dailyPriceRepository;
    private final HttpClient httpClient;
    private final ExecutorService downloadExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "iex-download");
        t.setDaemon(true);
        return t;
    });

    @org.springframework.beans.factory.annotation.Autowired
    public IexHistService(DailyPriceRepository dailyPriceRepository) {
        this(dailyPriceRepository, HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(60))
                .build());
    }

    IexHistService(DailyPriceRepository dailyPriceRepository,
                   HttpClient httpClient) {
        this.dailyPriceRepository = dailyPriceRepository;
        this.httpClient = httpClient;
    }

    /**
     * Run the full pipeline: probe each recent trading day's TOPS PCAP, download them (with
     * prefetch pipelining), parse trades, aggregate to OHLCV, and batch-insert into the database.
     */
    public Map<String, Object> loadHistData(int days) throws Exception {
        List<LocalDate> dates = tradingDates(days);

        List<DayTask> toProcess = new ArrayList<>();
        int skipped = 0;
        int notAvailable = 0;
        int errors = 0;

        for (LocalDate date : dates) {
            if (dailyPriceRepository.existsByTradeDate(date)) {
                skipped++;
                continue;
            }
            String link = topsUrl(date);
            OptionalLong size;
            try {
                size = probeSize(link);
            } catch (IOException e) {
                // One day's failed probe (a transient 5xx, a timeout) must not stop the other days.
                // It counts as an error, so a night where every probe fails still exits non-zero.
                log.error("[{}] Probe failed: {}", date, e.getMessage());
                errors++;
                continue;
            }
            if (size.isEmpty()) {
                log.warn("[{}] TOPS file not published (or not public): {}", date, link);
                notAvailable++;
                continue;
            }
            toProcess.add(new DayTask(date, link, size.getAsLong() / (1024 * 1024)));
        }

        int processed = 0;

        CompletableFuture<Path> nextDownload = null;

        if (!toProcess.isEmpty()) {
            DayTask nextTask = toProcess.get(0);
            log.info("[{}] Prefetching TOPS ({} MB)...", nextTask.date, nextTask.sizeMb);
            nextDownload = startAsyncDownload(nextTask.link);
        }

        for (int i = 0; i < toProcess.size(); i++) {
            DayTask current = toProcess.get(i);
            long dayStart = System.currentTimeMillis();

            Path tempFile = null;
            try {
                // Non-null whenever this loop runs: the prefetch above is started under the same
                // non-empty check that gates the loop. Asserted rather than assumed so a future
                // edit that breaks the pairing fails loudly instead of NPEing mid-ingest.
                tempFile = Objects.requireNonNull(nextDownload, "prefetch not started before ingest loop").join();
                long dlMs = System.currentTimeMillis() - dayStart;
                log.info("[{}] Download ready ({}s), parsing trades...", current.date, dlMs / 1000);

                if (i + 1 < toProcess.size()) {
                    DayTask ahead = toProcess.get(i + 1);
                    log.info("[{}] Prefetching TOPS ({} MB) in background...", ahead.date, ahead.sizeMb);
                    nextDownload = startAsyncDownload(ahead.link);
                }

                Map<String, OhlcvAccumulator> accumulators = new HashMap<>(16384);
                long tradeCount = PcapParser.parseGzip(tempFile.toFile(), tr ->
                    accumulators.computeIfAbsent(tr.symbol(), k -> new OhlcvAccumulator()).add(tr)
                );

                log.info("[{}] {} trades across {} symbols", current.date, tradeCount, accumulators.size());

                List<DailyPrice> batch = new ArrayList<>(accumulators.size());
                for (var entry : accumulators.entrySet()) {
                    OhlcvAccumulator acc = entry.getValue();
                    DailyPrice dp = new DailyPrice();
                    dp.setTicker(entry.getKey());
                    dp.setTradeDate(current.date);
                    dp.setOpenPrice(acc.openPrice);
                    dp.setHighPrice(acc.highPrice);
                    dp.setLowPrice(acc.lowPrice);
                    dp.setClosePrice(acc.closePrice);
                    dp.setVolume(acc.volume);
                    batch.add(dp);
                }

                dailyPriceRepository.saveAll(batch);

                long totalMs = System.currentTimeMillis() - dayStart;
                log.info("[{}] Saved {} symbols ({}m {}s total)", current.date, batch.size(),
                        totalMs / 60000, (totalMs % 60000) / 1000);
                processed++;

            } catch (Exception e) {
                log.error("[{}] Error: {}", current.date, e.getMessage());
                errors++;
                if (i + 1 < toProcess.size()) {
                    DayTask ahead = toProcess.get(i + 1);
                    nextDownload = startAsyncDownload(ahead.link);
                }
            } finally {
                if (tempFile != null) Files.deleteIfExists(tempFile);
            }
        }

        log.info("Done. Processed: {}, Skipped: {}, Not in index: {}, Errors: {}",
                processed, skipped, notAvailable, errors);

        return Map.of(
                "processed", processed,
                "skipped", skipped,
                "notAvailable", notAvailable,
                "errors", errors
        );
    }

    private CompletableFuture<Path> startAsyncDownload(String url) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return downloadToTempFile(url);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }, downloadExecutor);
    }

    static String topsUrl(LocalDate date) {
        return TOPS_URL_TEMPLATE.formatted(date.format(KEY_FMT));
    }

    /**
     * HEADs the TOPS object and returns its size, or empty when it is not there. 403 and 404 both
     * mean "not published": the bucket denies listing, so GCS answers a missing object with 403.
     * Any other non-200 status is unexpected and thrown, so an outage is counted as an error for
     * that day rather than mistaken for a gap.
     */
    private OptionalLong probeSize(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofSeconds(60))
                .method("HEAD", HttpRequest.BodyPublishers.noBody())
                .build();
        HttpResponse<Void> response = httpClient.send(request, HttpResponse.BodyHandlers.discarding());
        int status = response.statusCode();
        if (status == 403 || status == 404) {
            return OptionalLong.empty();
        }
        if (status != 200) {
            throw new IOException("HEAD " + url + " returned HTTP " + status);
        }
        // Size only feeds the progress log, so a missing Content-Length is not a reason to skip.
        return OptionalLong.of(response.headers().firstValueAsLong("Content-Length").orElse(0));
    }

    private Path downloadToTempFile(String url) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .timeout(Duration.ofMinutes(30))
                .GET()
                .build();
        Path temp = Files.createTempFile("iex-tops-", ".pcap.gz");
        HttpResponse<Path> response = httpClient.send(request, HttpResponse.BodyHandlers.ofFile(temp));
        if (response.statusCode() != 200) {
            Files.deleteIfExists(temp);
            throw new IOException("Download " + url + " returned HTTP " + response.statusCode());
        }
        return temp;
    }

    private List<LocalDate> tradingDates(int numDays) {
        List<LocalDate> result = new ArrayList<>();
        LocalDate date = LocalDate.now(MarketTime.MARKET).minusDays(1);
        int lookback = numDays * 3;

        for (int i = 0; i < lookback && result.size() < numDays; i++) {
            if (isTradingDay(date)) {
                result.add(date);
            }
            date = date.minusDays(1);
        }
        return result;
    }

    private boolean isTradingDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) return false;
        if (NYSE_HOLIDAYS.contains(MonthDay.from(date))) return false;
        if (date.getMonthValue() == 1 && dow == DayOfWeek.MONDAY && nthWeekday(date) == 3) return false;
        if (date.getMonthValue() == 2 && dow == DayOfWeek.MONDAY && nthWeekday(date) == 3) return false;
        if (date.getMonthValue() == 5 && dow == DayOfWeek.MONDAY && date.getDayOfMonth() > 24) return false;
        if (date.getMonthValue() == 9 && dow == DayOfWeek.MONDAY && nthWeekday(date) == 1) return false;
        if (date.getMonthValue() == 11 && dow == DayOfWeek.THURSDAY && nthWeekday(date) == 4) return false;
        return true;
    }

    private int nthWeekday(LocalDate date) {
        return (date.getDayOfMonth() - 1) / 7 + 1;
    }

    private record DayTask(LocalDate date, String link, long sizeMb) {}

    private static final class OhlcvAccumulator {
        long openTimestamp = Long.MAX_VALUE;
        double openPrice;
        double highPrice = Double.MIN_VALUE;
        double lowPrice = Double.MAX_VALUE;
        long closeTimestamp = Long.MIN_VALUE;
        double closePrice;
        long volume;

        void add(TradeReport tr) {
            if (tr.timestamp() < openTimestamp) {
                openTimestamp = tr.timestamp();
                openPrice = tr.price();
            }
            if (tr.timestamp() > closeTimestamp) {
                closeTimestamp = tr.timestamp();
                closePrice = tr.price();
            }
            if (tr.price() > highPrice) highPrice = tr.price();
            if (tr.price() < lowPrice) lowPrice = tr.price();
            volume += tr.size();
        }
    }
}
