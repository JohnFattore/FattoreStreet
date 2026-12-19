package com.fattorestreet.sec_api.fundamentals;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;

import com.fattorestreet.sec_api.client.WebService;
import com.fattorestreet.sec_api.model.Asset;
import com.fattorestreet.sec_api.model.FieldSource;
import com.fattorestreet.sec_api.model.Quarter;
import com.fattorestreet.sec_api.util.MarketTime;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class EdgarService {

    private static final Logger log = LoggerFactory.getLogger(EdgarService.class);
    /** Splits the "year|quarter" grouping key built in {@link #persistCollected}. */
    private static final Pattern GROUP_KEY_SPLIT = Pattern.compile("\\|");

    private final WebService webService;
    private final QuarterService quarterService;
    private final com.fattorestreet.sec_api.repository.AssetRepository assetRepository;
    private final ObjectMapper mapper = new ObjectMapper();

    private static class FrameConcept {
        String taxonomy;
        List<String> tags;
        String unit;
        String fieldName;
        boolean isInstant;

        FrameConcept(String taxonomy, List<String> tags, String unit, String fieldName, boolean isInstant) {
            this.taxonomy = taxonomy;
            this.tags = tags;
            this.unit = unit;
            this.fieldName = fieldName;
            this.isInstant = isInstant;
        }
    }

    /**
     * The headline figures loaded from XBRL frames, one entry per {@link Quarter} field. Within an
     * entry, {@code tags} are tried in order and the first concept a company reported wins, which is
     * how retired or alternative concepts (e.g. {@code SalesRevenueNet}) still fill older periods.
     * {@code isInstant} marks balance-sheet figures, which are point-in-time values: they are fetched
     * from instant frames ({@code CY2024Q1I}) and never derived from annual totals.
     *
     * <p>Adding a figure takes an entry here, a case in both {@link #setQuarterField} and
     * {@link #getQuarterField} (a name missing from either is dropped without error), a {@link Quarter}
     * column with its Flyway migration, and the headline-figures requirement in
     * {@code intent/fundamentals/quarterly-financials.md}, which lists them.
     */
    private static final List<FrameConcept> FRAME_CONCEPTS = List.of(
            new FrameConcept("us-gaap",
                    List.of("Revenues", "RevenueFromContractWithCustomerExcludingAssessedTax",
                            "SalesRevenueNet", "SalesRevenueGoodsNet", "SalesRevenueServicesNet"),
                    "USD", "revenues", false),
            new FrameConcept("us-gaap",
                    List.of("NetIncomeLoss", "NetIncomeLossAvailableToCommonStockholdersBasic",
                            "NetIncomeLossNet", "ProfitLoss"),
                    "USD", "netIncomeLoss", false),
            new FrameConcept("us-gaap", List.of("OperatingIncomeLoss"), "USD", "operatingIncomeLoss", false),
            new FrameConcept("us-gaap", List.of("GrossProfit"), "USD", "grossProfit", false),
            new FrameConcept("us-gaap", List.of("EarningsPerShareBasic"), "USD-per-shares", "earningsPerShareBasic",
                    false),
            new FrameConcept("us-gaap", List.of("EarningsPerShareDiluted"), "USD-per-shares",
                    "earningsPerShareDiluted", false),
            new FrameConcept("us-gaap", List.of("Assets"), "USD", "assets", true),
            new FrameConcept("us-gaap", List.of("Liabilities"), "USD", "liabilities", true),
            new FrameConcept("us-gaap", List.of("StockholdersEquity", "CommonStockholdersEquity"), "USD",
                    "stockholdersEquity", true),
            new FrameConcept("us-gaap",
                    List.of("CashAndCashEquivalentsAtCarryingValue", "CashAndCashEquivalents"),
                    "USD", "cashAndCashEquivalentsAtCarryingValue", true),
            new FrameConcept("us-gaap", List.of("AccountsReceivableNetCurrent"), "USD",
                    "accountsReceivableNetCurrent", true),
            new FrameConcept("us-gaap", List.of("InventoryNet", "InventoryFinishedGoods"), "USD", "inventoryNet",
                    true),
            new FrameConcept("us-gaap",
                    List.of("NetCashProvidedByUsedInOperatingActivities",
                            "NetCashProvidedByUsedInOperatingActivitiesContinuingOperations"),
                    "USD", "netCashProvidedByUsedInOperatingActivities", false),
            new FrameConcept("us-gaap",
                    List.of("PaymentsOfDividends", "PaymentsOfDividendsCommonStock",
                            "PaymentsOfDividendsMinorityInterest"),
                    "USD", "paymentsOfDividends", false),
            new FrameConcept("us-gaap", List.of("PaymentsForRepurchaseOfCommonStock"), "USD",
                    "paymentsForRepurchaseOfCommonStock", false));

    private static final class AnnualData {
        LocalDate periodStart;
        LocalDate periodEnd;
        Map<String, Number> fields = new HashMap<>();
        Map<String, FieldSource> sources = new HashMap<>();
    }

    /**
     * First year SEC XBRL frames data is usable. Full-history syncs start here.
     */
    public static final int FRAMES_START_YEAR = 2009;

    /**
     * Counts frame fetches by outcome. A 404 is {@code missing}, not a failure: SEC publishes no frame
     * for a concept/period nobody tagged, which is routine for fallback tags that only appear in older
     * filings (e.g. {@code SalesRevenueNet}, retired from us-gaap in 2018 but still needed for
     * backfills). {@code failures} is everything else (403, 5xx after retries, unparseable payloads).
     * {@link FundamentalsLoadRunner} uses these to decide the task's exit code.
     */
    private static final class FrameStats {
        int requests;
        int missing;
        int failures;
    }

    /**
     * Outcome of a frames sync. {@code quartersPersisted} counts distinct (cik, year, quarter) rows
     * upserted, which is the only figure that reflects how much data actually landed —
     * {@code equitiesProcessed} is just the size of the non-fund asset universe that was eligible.
     */
    public record SyncResult(
            int startYear,
            int endYear,
            int equitiesProcessed,
            long fundsSkipped,
            int quartersPersisted,
            int frameRequests,
            int framesMissing,
            int frameFailures) {
    }

    public EdgarService(WebService webService, QuarterService quarterService,
            com.fattorestreet.sec_api.repository.AssetRepository assetRepository) {
        this.webService = webService;
        this.quarterService = quarterService;
        this.assetRepository = assetRepository;
    }

    // --- Public entry point ---

    /**
     * Syncs XBRL frames for {@code startYear} through the current year.
     *
     * <p>The window exists because frames are fetched per (concept, period): a full
     * {@link #FRAMES_START_YEAR}-to-present sync is thousands of multi-megabyte requests against the
     * SEC rate limit, and everything before the last couple of years is settled data that re-fetching
     * cannot change. The nightly task therefore passes a recent {@code startYear}; pass
     * {@link #FRAMES_START_YEAR} for a backfill.
     *
     * <p>Restating a year is safe and is why the nightly window is wider than one year: quarters
     * upsert by (asset, year, quarter), so amended filings and late filers overwrite in place rather
     * than duplicating.
     */
    public SyncResult syncFrames(int startYear) throws Exception {
        return syncFrames(startYear, LocalDate.now(MarketTime.MARKET));
    }

    /**
     * {@link #syncFrames(int)} as of {@code today}, so tests can pin the date. Quarterly frames are
     * only requested for calendar quarters that ended before {@code today}: SEC has no frame for a
     * quarter still in progress, so asking for one is a guaranteed 404 per concept. Annual frames are
     * still requested for the current year, because SEC aligns fiscal years that end mid-year to it.
     */
    SyncResult syncFrames(int startYear, LocalDate today) throws Exception {
        Map<Long, Asset> assetMap = loadAssetMap();
        long fundsSkipped = assetRepository.countByIsFund(true);
        int currentYear = today.getYear();
        FrameStats stats = new FrameStats();

        // Phase 1: Collect all quarterly frames in the window
        Map<String, Quarter> collected = new HashMap<>();
        for (int y = startYear; y <= currentYear; y++) {
            for (int q = 1; q <= 4; q++) {
                if (!quarterEnded(y, q, today))
                    break;
                collectFrames("CY" + y + "Q" + q, assetMap, collected, stats);
            }
        }

        // Phase 2: Fetch annual frames and derive missing quarters
        int mixedConceptSkips = 0;
        for (int y = startYear; y <= currentYear; y++) {
            Map<Long, AnnualData> annualTotals = collectAnnualTotals(y, assetMap, stats);
            mixedConceptSkips += deriveFromAnnualTotals(collected, annualTotals, assetMap);
        }
        if (mixedConceptSkips > 0) {
            log.info("Left {} quarterly figures underived: the annual total and the other quarters were "
                    + "reported under different XBRL concepts", mixedConceptSkips);
        }

        // Phase 2.5: Derive missing balance sheet fields
        for (Quarter q : collected.values()) {
            deriveBalanceSheetFields(q);
        }

        // Phase 3: Persist everything
        persistCollected(collected);

        return new SyncResult(startYear, currentYear, assetMap.size(), fundsSkipped, collected.size(),
                stats.requests, stats.missing, stats.failures);
    }

    /** Whether calendar quarter {@code quarter} of {@code year} ended before {@code today}. */
    static boolean quarterEnded(int year, int quarter, LocalDate today) {
        return YearMonth.of(year, quarter * 3).atEndOfMonth().isBefore(today);
    }

    // --- Private implementation ---

    private Map<Long, Asset> loadAssetMap() {
        List<Asset> allAssets = assetRepository.findByIsFund(false);
        return allAssets.stream().collect(Collectors.toMap(Asset::getCik, a -> a));
    }

    /**
     * Collects quarterly frame data for a single period (e.g. "CY2024Q3") into
     * the provided map. Does not persist -- caller is responsible for that.
     */
    private void collectFrames(String period, Map<Long, Asset> assetMap, Map<String, Quarter> collected,
            FrameStats stats) {
        for (FrameConcept fc : FRAME_CONCEPTS) {
            for (String tag : fc.tags) {
                stats.requests++;
                try {
                    String framePeriod = fc.isInstant ? period + "I" : period;
                    String json = webService.fetchXbrlFrames(fc.taxonomy, tag, fc.unit, framePeriod);
                    JsonNode root = mapper.readTree(json);
                    JsonNode dataNode = root.get("data");
                    if (dataNode == null || !dataNode.isArray())
                        continue;

                    for (JsonNode node : dataNode) {
                        Long cik = node.get("cik").asLong();
                        Asset asset = assetMap.get(cik);
                        if (asset == null)
                            continue;

                        String startStr = node.has("start") ? node.get("start").asString() : null;
                        String endStr = node.get("end").asString();
                        LocalDate start = startStr != null ? LocalDate.parse(startStr) : LocalDate.parse(endStr);
                        LocalDate end = LocalDate.parse(endStr);

                        // Strict filtering for ~3 month quarters (80 to 100 days) for flow concepts
                        if (!fc.isInstant) {
                            long daysDiff = java.time.temporal.ChronoUnit.DAYS.between(start, end);
                            if (daysDiff < 80 || daysDiff > 100)
                                continue;
                        }

                        int year = 0;
                        int qtr = 0;
                        if (node.has("fy")) {
                            year = node.get("fy").asInt();
                        } else if (period.startsWith("CY")) {
                            year = Integer.parseInt(period.substring(2, 6));
                        }
                        if (node.has("fp")) {
                            String fp = node.get("fp").asString();
                            if (fp.equalsIgnoreCase("Q1"))
                                qtr = 1;
                            else if (fp.equalsIgnoreCase("Q2"))
                                qtr = 2;
                            else if (fp.equalsIgnoreCase("Q3"))
                                qtr = 3;
                            else if (fp.equalsIgnoreCase("FY") || fp.equalsIgnoreCase("Q4"))
                                qtr = 4;
                        } else if (period.length() >= 8) {
                            try {
                                qtr = Integer.parseInt(period.substring(7, 8));
                            } catch (Exception e) {
                                // ignore
                            }
                        }

                        JsonNode valNode = node.get("val");
                        Object value = valNode.isNumber()
                                ? (valNode.isFloatingPointNumber() ? valNode.asDouble() : valNode.asLong())
                                : null;
                        String accn = accession(node);

                        // Skip if year/quarter unknown
                        if (year == 0 || qtr == 0)
                            continue;

                        // Merge into collected map keyed by cik|year|quarter
                        String key = cik + "|" + year + "|" + qtr;
                        Quarter quarter = collected.get(key);
                        if (quarter == null) {
                            quarter = new Quarter();
                            quarter.setAsset(asset);
                            quarter.setYear(year);
                            quarter.setQuarter(qtr);
                            quarter.setPeriodStart(start);
                            quarter.setPeriodEnd(end);
                            collected.put(key, quarter);
                        } else {
                            // Widen the period range
                            if (start.isBefore(quarter.getPeriodStart()))
                                quarter.setPeriodStart(start);
                            if (end.isAfter(quarter.getPeriodEnd()))
                                quarter.setPeriodEnd(end);
                        }
                        // First listed tag wins: only set if no earlier tag already filled this field.
                        // A field has a source exactly when it has a value, so the source is the test.
                        if (quarter.getFieldSource(fc.fieldName) == null
                                && setQuarterField(quarter, fc.fieldName, value)) {
                            quarter.putFieldSource(fc.fieldName, FieldSource.reported(tag, accn));
                        }
                    }
                } catch (HttpClientErrorException.NotFound e) {
                    stats.missing++;
                    log.debug("No frame for concept {} ({}) for {}", fc.fieldName, tag, period);
                } catch (Exception e) {
                    stats.failures++;
                    log.warn("Error collecting concept {} ({}) for {}: {}", fc.fieldName, tag, period,
                            e.getMessage());
                }
            }
        }
    }

    /**
     * Fetches annual frame data (CY{year}) for all flow concepts and returns
     * per-CIK annual totals including fiscal year period dates.
     */
    private Map<Long, AnnualData> collectAnnualTotals(int year, Map<Long, Asset> assetMap, FrameStats stats) {
        Map<Long, AnnualData> annualMap = new HashMap<>();
        for (FrameConcept fc : FRAME_CONCEPTS) {
            if (fc.isInstant)
                continue; // Only flow concepts need annual derivation
            for (String tag : fc.tags) {
                stats.requests++;
                try {
                    String framePeriod = "CY" + year;
                    String json = webService.fetchXbrlFrames(fc.taxonomy, tag, fc.unit, framePeriod);
                    JsonNode root = mapper.readTree(json);
                    JsonNode dataNode = root.get("data");
                    if (dataNode == null || !dataNode.isArray())
                        continue;

                    for (JsonNode node : dataNode) {
                        Long cik = node.get("cik").asLong();
                        if (!assetMap.containsKey(cik))
                            continue;

                        String startStr = node.has("start") ? node.get("start").asString() : null;
                        String endStr = node.get("end").asString();
                        if (startStr == null)
                            continue; // Flow concepts must have a start date

                        LocalDate start = LocalDate.parse(startStr);
                        LocalDate end = LocalDate.parse(endStr);
                        long daysDiff = java.time.temporal.ChronoUnit.DAYS.between(start, end);
                        if (daysDiff < 350 || daysDiff > 380)
                            continue; // Only accept ~12-month annual periods

                        JsonNode valNode = node.get("val");
                        if (valNode == null || !valNode.isNumber())
                            continue;

                        Number value = valNode.isFloatingPointNumber() ? valNode.asDouble() : valNode.asLong();

                        AnnualData data = annualMap.get(cik);
                        if (data == null) {
                            data = new AnnualData();
                            data.periodStart = start;
                            data.periodEnd = end;
                            annualMap.put(cik, data);
                        } else {
                            if (start.isBefore(data.periodStart))
                                data.periodStart = start;
                            if (end.isAfter(data.periodEnd))
                                data.periodEnd = end;
                        }
                        // Only set if this CIK doesn't already have a value for this field
                        if (!data.fields.containsKey(fc.fieldName)) {
                            data.fields.put(fc.fieldName, value);
                            data.sources.put(fc.fieldName, FieldSource.reported(tag, accession(node)));
                        }
                    }
                } catch (HttpClientErrorException.NotFound e) {
                    stats.missing++;
                    log.debug("No annual frame for {} ({}) for CY{}", fc.fieldName, tag, year);
                } catch (Exception e) {
                    stats.failures++;
                    log.warn("Error collecting annual {} ({}) for CY{}: {}", fc.fieldName, tag, year,
                            e.getMessage());
                }
            }
        }
        return annualMap;
    }

    private static final Set<String> NON_ADDITIVE_FIELDS = Set.of(
            "earningsPerShareBasic", "earningsPerShareDiluted");

    /**
     * Derives missing quarterly values from annual totals using date-range-based
     * quarter matching. The annual period (e.g. 2024-07-01 to 2025-06-30) is split
     * into 4 calendar-quarter slots, and each slot is looked up in the collected map
     * by its calendar year and quarter. This correctly handles companies with
     * non-calendar fiscal years (e.g. MSFT ending June, AAPL ending September).
     *
     * EPS fields are skipped because they are not additive across quarters.
     *
     * A quarter is derived only when the annual total and all three known quarters were reported
     * under the same XBRL concept. Tags are chosen per period, so a company that switched concepts
     * mid-year (e.g. {@code SalesRevenueNet} to {@code RevenueFromContractWithCustomer...} under ASC
     * 606), or whose fallback tags measure different things ({@code ProfitLoss} includes minority
     * interests, {@code NetIncomeLoss} does not), would otherwise get a quarter that measures nothing.
     *
     * @return how many figures were left underived because the concepts didn't match
     */
    private int deriveFromAnnualTotals(Map<String, Quarter> collected, Map<Long, AnnualData> annualTotals,
            Map<Long, Asset> assetMap) {
        int mixedConceptSkips = 0;
        for (Map.Entry<Long, AnnualData> entry : annualTotals.entrySet()) {
            Long cik = entry.getKey();
            AnnualData annual = entry.getValue();
            Asset asset = assetMap.get(cik);
            if (asset == null)
                continue;

            // Split the annual period into 4 calendar-quarter slots
            LocalDate annualStart = annual.periodStart;
            LocalDate[] slotStarts = new LocalDate[4];
            LocalDate[] slotEnds = new LocalDate[4];
            for (int i = 0; i < 4; i++) {
                slotStarts[i] = annualStart.plusMonths(i * 3L);
                slotEnds[i] = annualStart.plusMonths((i + 1) * 3L).minusDays(1);
            }
            slotEnds[3] = annual.periodEnd;

            // Look up collected quarters by calendar year/quarter of each slot
            String[] keys = new String[4];
            Quarter[] quarters = new Quarter[4];
            for (int i = 0; i < 4; i++) {
                int calYear = slotEnds[i].getYear();
                int calQtr = (slotEnds[i].getMonthValue() - 1) / 3 + 1;
                keys[i] = cik + "|" + calYear + "|" + calQtr;
                quarters[i] = collected.get(keys[i]);
            }

            for (FrameConcept fc : FRAME_CONCEPTS) {
                if (fc.isInstant)
                    continue;
                if (NON_ADDITIVE_FIELDS.contains(fc.fieldName))
                    continue;

                Number annualVal = annual.fields.get(fc.fieldName);
                if (annualVal == null)
                    continue;

                int missingIndex = -1;
                int missingCount = 0;
                double sum = 0;
                for (int i = 0; i < 4; i++) {
                    Number qVal = quarters[i] != null ? getQuarterField(quarters[i], fc.fieldName) : null;
                    if (qVal == null) {
                        missingCount++;
                        missingIndex = i;
                    } else {
                        sum += qVal.doubleValue();
                    }
                }

                if (missingCount != 1)
                    continue;

                FieldSource annualSource = annual.sources.get(fc.fieldName);
                if (!sameConcept(annualSource, quarters, missingIndex, fc.fieldName)) {
                    mixedConceptSkips++;
                    log.debug("Not deriving {} for CIK {}: annual {} and quarters use different concepts",
                            fc.fieldName, cik, annualSource.tag());
                    continue;
                }

                double derivedVal = annualVal.doubleValue() - sum;

                if (quarters[missingIndex] == null) {
                    int calYear = slotEnds[missingIndex].getYear();
                    int calQtr = (slotEnds[missingIndex].getMonthValue() - 1) / 3 + 1;
                    Quarter derived = new Quarter();
                    derived.setAsset(asset);
                    derived.setYear(calYear);
                    derived.setQuarter(calQtr);
                    derived.setPeriodStart(slotStarts[missingIndex]);
                    derived.setPeriodEnd(slotEnds[missingIndex]);
                    collected.put(keys[missingIndex], derived);
                    quarters[missingIndex] = derived;
                }

                if (setQuarterField(quarters[missingIndex], fc.fieldName, derivedVal)) {
                    quarters[missingIndex].putFieldSource(fc.fieldName, new FieldSource(annualSource.tag(),
                            FieldSource.Method.ANNUAL_MINUS_QUARTERS, annualSource.accn()));
                }
            }
        }
        return mixedConceptSkips;
    }

    /**
     * Whether every quarter other than {@code missingIndex} reported {@code field} under the same
     * concept as the annual total.
     */
    private static boolean sameConcept(FieldSource annualSource, Quarter[] quarters, int missingIndex,
            String field) {
        for (int i = 0; i < quarters.length; i++) {
            if (i == missingIndex)
                continue;
            FieldSource quarterSource = quarters[i].getFieldSource(field);
            if (quarterSource == null || !annualSource.tag().equals(quarterSource.tag()))
                return false;
        }
        return true;
    }

    /** The filing's accession number, or null when the frame doesn't carry one. */
    private static String accession(JsonNode node) {
        JsonNode accn = node.get("accn");
        return accn == null || accn.isNull() ? null : accn.asString();
    }

    /**
     * Persists all collected quarters to the database, grouped by (year, quarter).
     */
    private void persistCollected(Map<String, Quarter> collected) {
        Map<String, List<Quarter>> groups = collected.values().stream()
                .collect(Collectors.groupingBy(q -> q.getYear() + "|" + q.getQuarter()));
        for (Map.Entry<String, List<Quarter>> entry : groups.entrySet()) {
            String[] parts = GROUP_KEY_SPLIT.split(entry.getKey(), -1);
            int year = Integer.parseInt(parts[0]);
            int qtr = Integer.parseInt(parts[1]);
            quarterService.batchUpsertQuarters(year, qtr, entry.getValue());
        }
    }

    /** Sets {@code field} on {@code q}; returns whether {@code field} is one it maps and was set. */
    private boolean setQuarterField(Quarter q, String field, Object val) {
        if (val == null || !(val instanceof Number num))
            return false;
        switch (field) {
            case "revenues" -> q.setRevenues(num.longValue());
            case "netIncomeLoss" -> q.setNetIncomeLoss(num.longValue());
            case "operatingIncomeLoss" -> q.setOperatingIncomeLoss(num.longValue());
            case "grossProfit" -> q.setGrossProfit(num.longValue());
            case "earningsPerShareBasic" -> q.setEarningsPerShareBasic(num.doubleValue());
            case "earningsPerShareDiluted" -> q.setEarningsPerShareDiluted(num.doubleValue());
            case "assets" -> q.setAssets(num.longValue());
            case "liabilities" -> q.setLiabilities(num.longValue());
            case "stockholdersEquity" -> q.setStockholdersEquity(num.longValue());
            case "cashAndCashEquivalentsAtCarryingValue" ->
                q.setCashAndCashEquivalentsAtCarryingValue(num.longValue());
            case "accountsReceivableNetCurrent" -> q.setAccountsReceivableNetCurrent(num.longValue());
            case "inventoryNet" -> q.setInventoryNet(num.longValue());
            case "netCashProvidedByUsedInOperatingActivities" ->
                q.setNetCashProvidedByUsedInOperatingActivities(num.longValue());
            case "paymentsOfDividends" -> q.setPaymentsOfDividends(num.longValue());
            case "paymentsForRepurchaseOfCommonStock" -> q.setPaymentsForRepurchaseOfCommonStock(num.longValue());
            // field is not one this method maps onto Quarter; ignore it
            default -> {
                return false;
            }
        }
        return true;
    }

    private Number getQuarterField(Quarter q, String field) {
        return switch (field) {
            case "revenues" -> q.getRevenues();
            case "netIncomeLoss" -> q.getNetIncomeLoss();
            case "operatingIncomeLoss" -> q.getOperatingIncomeLoss();
            case "grossProfit" -> q.getGrossProfit();
            case "earningsPerShareBasic" -> q.getEarningsPerShareBasic();
            case "earningsPerShareDiluted" -> q.getEarningsPerShareDiluted();
            case "assets" -> q.getAssets();
            case "liabilities" -> q.getLiabilities();
            case "stockholdersEquity" -> q.getStockholdersEquity();
            case "cashAndCashEquivalentsAtCarryingValue" -> q.getCashAndCashEquivalentsAtCarryingValue();
            case "accountsReceivableNetCurrent" -> q.getAccountsReceivableNetCurrent();
            case "inventoryNet" -> q.getInventoryNet();
            case "netCashProvidedByUsedInOperatingActivities" ->
                    q.getNetCashProvidedByUsedInOperatingActivities();
            case "paymentsOfDividends" -> q.getPaymentsOfDividends();
            case "paymentsForRepurchaseOfCommonStock" -> q.getPaymentsForRepurchaseOfCommonStock();
            default -> null;
        };
    }

    private void deriveBalanceSheetFields(Quarter q) {
        Long a = q.getAssets();
        Long l = q.getLiabilities();
        Long e = q.getStockholdersEquity();

        // Exactly one of the three may be missing; derive it from assets = liabilities + equity.
        // Spelling out each operand's null check (rather than counting non-nulls) is what lets
        // the compiler see that the arithmetic below can never unbox a null.
        FieldSource identity = new FieldSource(null, FieldSource.Method.BALANCE_SHEET_IDENTITY, null);
        if (a == null && l != null && e != null) {
            q.setAssets(l + e);
            q.putFieldSource("assets", identity);
        } else if (l == null && a != null && e != null) {
            q.setLiabilities(a - e);
            q.putFieldSource("liabilities", identity);
        } else if (e == null && a != null && l != null) {
            q.setStockholdersEquity(a - l);
            q.putFieldSource("stockholdersEquity", identity);
        }
    }
}
