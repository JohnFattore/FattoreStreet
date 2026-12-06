package com.fattorestreet.sec_api.corporateaction.support;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.fattorestreet.sec_api.corporateaction.CorporateActionFilingDateService;
import com.fattorestreet.sec_api.corporateaction.EquityCorporateActionService;
import com.fattorestreet.sec_api.model.CorporateAction;
import com.fattorestreet.sec_api.model.CorporateAction.ActionType;
import com.fattorestreet.sec_api.repository.CorporateActionRepository;

import tools.jackson.databind.JsonNode;

@Component
public class EquitySplitDetector {

    private static final Logger log = LoggerFactory.getLogger(EquitySplitDetector.class);
    /** Forward split multipliers (new shares / old shares) considered "standard" without extra filing proof. */
    private static final Set<Double> PRIMARY_SPLIT_RATIOS = Set.of(
            2.0, 3.0, 4.0, 5.0, 7.0, 10.0, 20.0, 50.0,
            0.5, 1.0 / 3, 0.25, 0.2, 1.0 / 7, 0.1, 0.05
    );
    /** e.g. 3:2 (1.5), 4:3 — require SEC filing split-date match before persisting. */
    private static final Set<Double> EXTENDED_SPLIT_RATIOS = Set.of(1.5, 4.0 / 3.0);
    private static final double RATIO_TOLERANCE = 0.02;
    private static final int MAX_SPLIT_CANDIDATE_LEAD_DAYS = 260;
    private static final int MAX_SPLIT_CANDIDATE_LAG_DAYS = 60;
    private static final int MAX_SHARES_ENTRY_GAP_DAYS = 400;
    /** Padding around the share-fact bracket when searching the price series for the split break. */
    private static final int PRICE_SEARCH_PAD_DAYS = 10;
    /** Warn when the price break and the SEC filing split date disagree by more than this. */
    private static final int BREAK_FILING_DISAGREEMENT_WARN_DAYS = 7;
    /** A same-ratio split within this window of the new date is re-dated, not duplicated. */
    private static final int RECONCILE_WINDOW_DAYS = 90;
    private static final double RECONCILE_RATIO_TOLERANCE = 0.01;
    /** A scan break within this window of a persisted split is considered already explained. */
    private static final int EXPLAINED_BREAK_WINDOW_DAYS = 7;
    /** A filing split-date candidate within this window confirms a price-only break. */
    private static final int PRICE_ONLY_FILING_WINDOW_DAYS = 14;
    /** Price-only breaks at least this large (or the reverse equivalent) persist without filing proof. */
    private static final double SOLE_SOURCE_MIN_MULTIPLIER = 5.0;
    private static final double CONFIDENCE_PRICE_BREAK = 100;
    private static final double CONFIDENCE_FILING_TEXT = 70;
    private static final double CONFIDENCE_SHARE_FACT = 40;
    private static final double CONFIDENCE_PRICE_ONLY_CONFIRMED = 90;
    private static final double CONFIDENCE_PRICE_ONLY_SOLE = 60;
    /** us-gaap tags a company uses to state its own split ratio, as new shares per old share. */
    private static final List<String> SPLIT_RATIO_TAGS = List.of(
            "StockholdersEquityNoteStockSplitConversionRatio1",
            "StockholdersEquityNoteStockSplitConversionRatio");
    /**
     * How far a price break may sit from a filing-reported ratio and still be that split. Wider
     * than the scan band because the stated ratio is known, and the split day's own market move
     * (Tesla closed up 16% on its 2020 split day) is all that separates the two. The band is a
     * judgement call, not a spec: a move landing exactly on its edge may match either way.
     */
    private static final double FILING_RATIO_TOLERANCE_LOG = Math.log(1.25);
    /** A ratio fact can be filed before the split (the 10-Q after it is announced) or after it. */
    private static final int FILING_RATIO_FILED_BEFORE_DAYS = 270;
    private static final int FILING_RATIO_FILED_AFTER_DAYS = 400;
    /** Ratios detection set on its own and may correct from filings; MANUAL and OTHER rows are left alone. */
    private static final Set<CorporateAction.SourceType> RATIO_CORRECTABLE_SOURCES = Set.of(
            CorporateAction.SourceType.SEC_EQUITY_XBRL, CorporateAction.SourceType.SEC_PRICE_CORROBORATED);

    private final CorporateActionFilingDateService corporateActionFilingDateService;
    private final CorporateActionRepository corporateActionRepository;
    private final SplitPriceCorroborator splitPriceCorroborator;

    public EquitySplitDetector(
            CorporateActionFilingDateService corporateActionFilingDateService,
            CorporateActionRepository corporateActionRepository,
            SplitPriceCorroborator splitPriceCorroborator) {
        this.corporateActionFilingDateService = corporateActionFilingDateService;
        this.corporateActionRepository = corporateActionRepository;
        this.splitPriceCorroborator = splitPriceCorroborator;
    }

    public EquityCorporateActionService.SplitDetectionStats detectSplits(String ticker, Long cik, JsonNode root) {
        // A filer with several share classes (Alphabet) reports cover-page shares only per class,
        // and companyfacts drops dimensioned facts, so it has no share-count series at all. That
        // disables the share-jump path, not the price scan below, which still finds its splits.
        List<SharesEntry> entries = parseSharesEntries(root);
        List<FilingSplitRatio> filingRatios = parseFilingSplitRatios(root);
        Set<String> usedSplitCandidateKeys = new HashSet<>();
        SplitPriceCorroborator.PriceSeries prices = splitPriceCorroborator.load(ticker);
        List<CorporateAction> existingSplits = new ArrayList<>();
        for (CorporateAction action : corporateActionRepository.findByTicker(ticker)) {
            if (action.getActionType() == ActionType.SPLIT) {
                existingSplits.add(action);
            }
        }

        List<SharesPair> ratioPairs = collectRatioJumpPairs(ticker, entries);
        List<SplitPriceCorroborator.Corroboration> priceBreaks = splitPriceCorroborator.scanForSplitLikeBreaks(
                prices, null, filingScanMultipliers(filingRatios));
        Map<LocalDate, FilingRatioMatch> filingMatches = assignFilingRatios(priceBreaks, filingRatios, existingSplits);
        correctRatiosFromFilings(ticker, filingMatches, existingSplits);
        boolean hasUnexplainedBreak = priceBreaks.stream()
                .anyMatch(breakCandidate -> !hasSplitNear(existingSplits, breakCandidate.breakDate()));
        // The filing scan is the single largest HTTP block for a typical ticker and most tickers
        // have never split: only fetch split-date candidates when there is XBRL or price evidence
        // that needs dating or confirmation.
        List<CorporateActionFilingDateService.SplitDateCandidate> splitCandidates =
                (ratioPairs.isEmpty() && !hasUnexplainedBreak)
                        ? List.of()
                        : corporateActionFilingDateService.fetchSplitEffectiveDates(cik);
        int secDateMatches = 0;
        int fallbackDetectedDate = 0;
        int priceCorroborated = 0;
        int priceSnapped = 0;
        int priceRejected = 0;
        log.info("[{}] Split detection inputs: {} shares rows, {} ratio-jump pairs, {} price breaks, {} SEC split-date candidates, {} price rows",
                ticker, entries.size(), ratioPairs.size(), priceBreaks.size(), splitCandidates.size(), prices.dates().size());

        int created = 0;
        for (SharesPair pair : ratioPairs) {
            SharesEntry prev = pair.prev();
            SharesEntry curr = pair.curr();
            double snappedRaw = pair.snappedRaw();
            double splitRatio = 1.0 / snappedRaw;
            SplitDateResolution splitDateResolution = resolveSplitEffectiveDate(prev.date(), curr.date(), splitCandidates, usedSplitCandidateKeys);
            if (splitDateResolution.matchedCandidate()) {
                secDateMatches++;
            } else {
                fallbackDetectedDate++;
            }

            LocalDate windowStart = prev.date().minusDays(PRICE_SEARCH_PAD_DAYS);
            LocalDate windowEnd = curr.date().plusDays(PRICE_SEARCH_PAD_DAYS);
            if (splitDateResolution.matchedCandidate()) {
                LocalDate candidateDate = splitDateResolution.effectiveDate();
                if (candidateDate.minusDays(PRICE_SEARCH_PAD_DAYS).isBefore(windowStart)) {
                    windowStart = candidateDate.minusDays(PRICE_SEARCH_PAD_DAYS);
                }
                if (candidateDate.plusDays(PRICE_SEARCH_PAD_DAYS).isAfter(windowEnd)) {
                    windowEnd = candidateDate.plusDays(PRICE_SEARCH_PAD_DAYS);
                }
            }
            java.util.Optional<SplitPriceCorroborator.Corroboration> corroboration =
                    splitPriceCorroborator.corroborate(prices, snappedRaw, windowStart, windowEnd);

            LocalDate effectiveDate;
            String exDateSource;
            double confidence;
            if (corroboration.isPresent()) {
                priceCorroborated++;
                effectiveDate = corroboration.get().breakDate();
                exDateSource = CorporateAction.EX_DATE_SOURCE_PRICE_BREAK;
                confidence = CONFIDENCE_PRICE_BREAK;
                if (!effectiveDate.equals(splitDateResolution.effectiveDate())) {
                    priceSnapped++;
                }
                if (splitDateResolution.matchedCandidate()
                        && Math.abs(ChronoUnit.DAYS.between(splitDateResolution.effectiveDate(), effectiveDate)) > BREAK_FILING_DISAGREEMENT_WARN_DAYS) {
                    log.warn("[{}] Price break {} disagrees with SEC filing split date {} by more than {} days; keeping the price break",
                            ticker, effectiveDate, splitDateResolution.effectiveDate(), BREAK_FILING_DISAGREEMENT_WARN_DAYS);
                }
            } else if (splitPriceCorroborator.windowFullyCovered(prices, windowStart, windowEnd)) {
                // Full price coverage with no matching break: the share-count jump is not a split.
                priceRejected++;
                log.warn("[{}] Rejecting split candidate ratio {} (shares {} -> {}): no {}x price break in fully covered window {}..{}",
                        ticker, String.format("%.4f", splitRatio), prev.shares(), curr.shares(),
                        String.format("%.2f", snappedRaw), windowStart, windowEnd);
                continue;
            } else {
                if (!isPrimarySplitRatio(snappedRaw) && !splitDateResolution.matchedCandidate()) {
                    log.info("[{}] Skipping extended split ratio {} (shares {} -> {}) without SEC filing split-date confirmation",
                            ticker, String.format("%.4f", snappedRaw), prev.shares(), curr.shares());
                    continue;
                }
                effectiveDate = splitDateResolution.effectiveDate();
                exDateSource = splitDateResolution.matchedCandidate()
                        ? CorporateAction.EX_DATE_SOURCE_FILING_TEXT
                        : CorporateAction.EX_DATE_SOURCE_SHARE_FACT;
                confidence = splitDateResolution.matchedCandidate() ? CONFIDENCE_FILING_TEXT : CONFIDENCE_SHARE_FACT;
            }

            if (persistOrReconcile(ticker, existingSplits, splitRatio, effectiveDate,
                    CorporateAction.SourceType.SEC_EQUITY_XBRL, exDateSource, confidence,
                    "shares " + prev.shares() + " -> " + curr.shares())) {
                created++;
            }
        }

        PriceOnlyScanResult priceOnly =
                detectPriceOnlySplits(ticker, priceBreaks, existingSplits, splitCandidates, filingMatches);
        created += priceOnly.created();
        return new EquityCorporateActionService.SplitDetectionStats(
                entries.size(), splitCandidates.size(), created, secDateMatches, fallbackDetectedDate,
                priceCorroborated, priceSnapped, priceRejected,
                priceOnly.created(), priceOnly.unconfirmed());
    }

    /** XBRL share-count jump pairs that snap to a plausible split ratio. */
    private List<SharesPair> collectRatioJumpPairs(String ticker, List<SharesEntry> entries) {
        List<SharesPair> pairs = new ArrayList<>();
        for (int i = 1; i < entries.size(); i++) {
            SharesEntry prev = entries.get(i - 1);
            SharesEntry curr = entries.get(i);
            long gapDays = ChronoUnit.DAYS.between(prev.date(), curr.date());
            if (gapDays > MAX_SHARES_ENTRY_GAP_DAYS) {
                log.debug("[{}] Skipping shares pair {} -> {}: gap {} days exceeds maximum {}",
                        ticker, prev.date(), curr.date(), gapDays, MAX_SHARES_ENTRY_GAP_DAYS);
                continue;
            }
            double rawRatio = (double) curr.shares() / prev.shares();
            if (!isCommonSplitRatio(rawRatio)) {
                continue;
            }
            pairs.add(new SharesPair(prev, curr, nearestCommonSplitRatio(rawRatio)));
        }
        return pairs;
    }

    /**
     * Persists a new split or reconciles it onto an existing same-ratio row within
     * {@link #RECONCILE_WINDOW_DAYS}. Re-dating updates in place — inserting at the new date would
     * leave both rows live (the unique constraint is per-date) and double-adjust the series. An
     * existing row's date only moves when the new resolution is at least as well grounded.
     *
     * @return true when a new row was inserted
     */
    private boolean persistOrReconcile(
            String ticker,
            List<CorporateAction> existingSplits,
            double splitRatio,
            LocalDate effectiveDate,
            CorporateAction.SourceType sourceType,
            String exDateSource,
            double confidence,
            String evidence) {
        CorporateAction existing = findReconcilableSplit(existingSplits, splitRatio, effectiveDate);
        if (existing != null) {
            double existingConfidence = existing.getConfidenceScore() != null ? existing.getConfidenceScore() : -1;
            boolean dateChanged = !effectiveDate.equals(existing.getEffectiveDate());
            // Double.compare, not ==: exact same semantics for these stored
            // confidence scores, but well-defined for NaN and not a float
            // equality test SpotBugs has to guess the intent of.
            if (confidence < existingConfidence
                    || (!dateChanged && Double.compare(confidence, existingConfidence) == 0)) {
                return false;
            }
            if (dateChanged) {
                log.info("[{}] Re-dating split ratio {} from {} to {} ({} -> {})",
                        ticker, String.format("%.4f", splitRatio),
                        existing.getEffectiveDate(), effectiveDate,
                        existing.getExDateSource(), exDateSource);
                existing.setEffectiveDate(effectiveDate);
            }
            existing.setExDateSource(exDateSource);
            existing.setConfidenceScore(confidence);
            corporateActionRepository.save(existing);
            return false;
        }
        CorporateAction action = new CorporateAction();
        action.setTicker(ticker);
        action.setActionType(ActionType.SPLIT);
        action.setEffectiveDate(effectiveDate);
        action.setRatio(splitRatio);
        action.setSourceType(sourceType);
        action.setExDateSource(exDateSource);
        action.setConfidenceScore(confidence);
        corporateActionRepository.save(action);
        existingSplits.add(action);
        log.info("[{}] Detected split on {}: ratio {} ({}, dateSource={})",
                ticker, effectiveDate, String.format("%.4f", splitRatio), evidence, exDateSource);
        return true;
    }

    private CorporateAction findReconcilableSplit(
            List<CorporateAction> existingSplits, double splitRatio, LocalDate effectiveDate) {
        CorporateAction best = null;
        long bestDistance = Long.MAX_VALUE;
        for (CorporateAction action : existingSplits) {
            if (action.getRatio() == null || action.getEffectiveDate() == null) {
                continue;
            }
            if (Math.abs(action.getRatio() - splitRatio) / splitRatio >= RECONCILE_RATIO_TOLERANCE) {
                continue;
            }
            long distance = Math.abs(ChronoUnit.DAYS.between(action.getEffectiveDate(), effectiveDate));
            if (distance <= RECONCILE_WINDOW_DAYS && distance < bestDistance) {
                best = action;
                bestDistance = distance;
            }
        }
        return best;
    }

    /**
     * Scans the raw price series for split-like overnight breaks the XBRL share counts missed.
     * A break that matches a split ratio the company's own filings report takes that ratio and
     * persists: the filing says how big the split was, the price says when it happened. Otherwise
     * mid-size multipliers need a SEC filing split-date candidate nearby, and only very large
     * persistent moves (≥{@link #SOLE_SOURCE_MIN_MULTIPLIER}x) persist on price evidence alone.
     */
    private PriceOnlyScanResult detectPriceOnlySplits(
            String ticker,
            List<SplitPriceCorroborator.Corroboration> priceBreaks,
            List<CorporateAction> existingSplits,
            List<CorporateActionFilingDateService.SplitDateCandidate> splitCandidates,
            Map<LocalDate, FilingRatioMatch> filingMatches) {
        int created = 0;
        int unconfirmed = 0;
        for (SplitPriceCorroborator.Corroboration breakCandidate : priceBreaks) {
            if (hasSplitNear(existingSplits, breakCandidate.breakDate())) {
                continue;
            }
            CorporateActionFilingDateService.SplitDateCandidate filingCandidate =
                    findFilingCandidateNear(splitCandidates, breakCandidate.breakDate());
            FilingRatioMatch filingRatio = filingMatches.get(breakCandidate.breakDate());
            if (filingRatio != null) {
                persistFilingRatioSplit(ticker, existingSplits, breakCandidate, filingRatio, filingCandidate);
                created++;
                continue;
            }
            double multiplier = breakCandidate.snappedMultiplier();
            double splitRatio = 1.0 / multiplier;
            boolean soleSourceEligible = multiplier >= SOLE_SOURCE_MIN_MULTIPLIER
                    || multiplier <= 1.0 / SOLE_SOURCE_MIN_MULTIPLIER;
            if (filingCandidate == null && !soleSourceEligible) {
                unconfirmed++;
                log.info("[{}] Unconfirmed price-only split break on {} (observed {}x, snapped {}x): no SEC filing candidate within {} days",
                        ticker, breakCandidate.breakDate(),
                        String.format("%.3f", breakCandidate.observedMultiplier()),
                        String.format("%.2f", multiplier), PRICE_ONLY_FILING_WINDOW_DAYS);
                continue;
            }
            double confidence = filingCandidate != null ? CONFIDENCE_PRICE_ONLY_CONFIRMED : CONFIDENCE_PRICE_ONLY_SOLE;
            CorporateAction action = new CorporateAction();
            action.setTicker(ticker);
            action.setActionType(ActionType.SPLIT);
            action.setEffectiveDate(breakCandidate.breakDate());
            action.setRatio(splitRatio);
            action.setSourceType(CorporateAction.SourceType.SEC_PRICE_CORROBORATED);
            action.setExDateSource(CorporateAction.EX_DATE_SOURCE_PRICE_BREAK);
            action.setConfidenceScore(confidence);
            if (filingCandidate != null) {
                action.setAccessionNumber(filingCandidate.accessionNumber());
            }
            corporateActionRepository.save(action);
            existingSplits.add(action);
            created++;
            log.info("[{}] Detected price-only split on {}: ratio {} (observed {}x, filingCandidate={})",
                    ticker, breakCandidate.breakDate(), String.format("%.4f", splitRatio),
                    String.format("%.3f", breakCandidate.observedMultiplier()),
                    filingCandidate != null ? filingCandidate.accessionNumber() : "none");
        }
        return new PriceOnlyScanResult(created, unconfirmed);
    }

    /**
     * Fixes the ratio of an already-stored split when the company's filings report a different
     * one for the same price break. Price-only detection snaps a break to the nearest standard
     * ratio, so a 5:1 split that closed up 16% on the day (Tesla, 2020) was stored as 4:1. Only
     * automatically detected rows are corrected, never MANUAL ones.
     */
    private void correctRatiosFromFilings(
            String ticker, Map<LocalDate, FilingRatioMatch> filingMatches, List<CorporateAction> existingSplits) {
        for (Map.Entry<LocalDate, FilingRatioMatch> match : filingMatches.entrySet()) {
            LocalDate breakDate = match.getKey();
            FilingRatioMatch filingRatio = match.getValue();
            double splitRatio = 1.0 / filingRatio.multiplier();
            for (CorporateAction action : existingSplits) {
                if (!RATIO_CORRECTABLE_SOURCES.contains(action.getSourceType())
                        || action.getRatio() == null
                        || action.getEffectiveDate() == null
                        || Math.abs(ChronoUnit.DAYS.between(action.getEffectiveDate(), breakDate))
                                > EXPLAINED_BREAK_WINDOW_DAYS
                        || Math.abs(action.getRatio() - splitRatio) / splitRatio < RECONCILE_RATIO_TOLERANCE) {
                    continue;
                }
                log.warn("[{}] Correcting split on {} from ratio {} to {}: filing {} reports a {}x split",
                        ticker, action.getEffectiveDate(), String.format("%.4f", action.getRatio()),
                        String.format("%.4f", splitRatio), filingRatio.accessionNumber(),
                        String.format("%.4f", filingRatio.multiplier()));
                action.setRatio(splitRatio);
                action.setSourceType(CorporateAction.SourceType.SEC_EQUITY_XBRL);
                if (action.getAccessionNumber() == null) {
                    action.setAccessionNumber(filingRatio.accessionNumber());
                }
                corporateActionRepository.save(action);
            }
        }
    }

    private void persistFilingRatioSplit(
            String ticker,
            List<CorporateAction> existingSplits,
            SplitPriceCorroborator.Corroboration breakCandidate,
            FilingRatioMatch filingRatio,
            CorporateActionFilingDateService.SplitDateCandidate filingCandidate) {
        CorporateAction action = new CorporateAction();
        action.setTicker(ticker);
        action.setActionType(ActionType.SPLIT);
        action.setEffectiveDate(breakCandidate.breakDate());
        action.setRatio(1.0 / filingRatio.multiplier());
        action.setSourceType(CorporateAction.SourceType.SEC_EQUITY_XBRL);
        action.setExDateSource(CorporateAction.EX_DATE_SOURCE_PRICE_BREAK);
        action.setConfidenceScore(CONFIDENCE_PRICE_BREAK);
        action.setAccessionNumber(filingCandidate != null
                ? filingCandidate.accessionNumber()
                : filingRatio.accessionNumber());
        corporateActionRepository.save(action);
        existingSplits.add(action);
        log.info("[{}] Detected split on {}: ratio {} (observed {}x, filing {} reports {}x)",
                ticker, breakCandidate.breakDate(), String.format("%.4f", action.getRatio()),
                String.format("%.3f", breakCandidate.observedMultiplier()), filingRatio.accessionNumber(),
                String.format("%.4f", filingRatio.multiplier()));
    }

    /**
     * Decides which price break, if any, each filing-stated ratio explains, keyed by break date.
     *
     * <p>A filing describes one split, so it may explain at most one break: the one closest to its
     * ratio inside its filing window. A fact whose split is already stored elsewhere in that window
     * explains nothing more. Without these two rules a real crash after a 2:1 split (a persistent
     * 40-60% drop also reads as roughly 2x) would match the same filing and be stored as a second
     * split.
     */
    private static Map<LocalDate, FilingRatioMatch> assignFilingRatios(
            List<SplitPriceCorroborator.Corroboration> priceBreaks,
            List<FilingSplitRatio> filingRatios,
            List<CorporateAction> existingSplits) {
        Map<LocalDate, FilingRatioMatch> assigned = new LinkedHashMap<>();
        for (FilingSplitRatio fact : filingRatios) {
            double multiplier = orientFilingRatio(fact, priceBreaks, existingSplits);
            SplitPriceCorroborator.Corroboration best = null;
            double bestDistance = FILING_RATIO_TOLERANCE_LOG;
            for (SplitPriceCorroborator.Corroboration breakCandidate : priceBreaks) {
                double distance = logDistance(breakCandidate, multiplier);
                if (inFilingWindow(fact, breakCandidate.breakDate()) && distance <= bestDistance) {
                    best = breakCandidate;
                    bestDistance = distance;
                }
            }
            if (best == null || explainedElsewhere(fact, multiplier, best.breakDate(), existingSplits)) {
                continue;
            }
            FilingRatioMatch current = assigned.get(best.breakDate());
            if (current == null || bestDistance < current.distance()) {
                assigned.put(best.breakDate(), new FilingRatioMatch(multiplier, fact.accessionNumber(), bestDistance));
            }
        }
        return assigned;
    }

    /**
     * Which way round to read a fact. Filers disagree on how to tag a reverse split (GE's 1:8 as
     * 0.125, others as 8), so a fact stated as a forward multiplier may be read as its reciprocal,
     * but only when nothing in its window confirms it as stated: neither a matching break nor an
     * already-stored split of that size. A real forward split shows its own break or is already
     * stored, which keeps a 2:1 filing from turning a later doubling of the price into a 1:2
     * reverse split even when the scan misses the split's own break (a gap in the price data, or a
     * date that came from share counts). A fact already stated as a reverse multiplier is never
     * flipped.
     */
    private static double orientFilingRatio(
            FilingSplitRatio fact,
            List<SplitPriceCorroborator.Corroboration> priceBreaks,
            List<CorporateAction> existingSplits) {
        double stated = fact.multiplier();
        if (stated < 1.0) {
            return stated;
        }
        for (CorporateAction action : existingSplits) {
            if (action.getRatio() != null
                    && action.getEffectiveDate() != null
                    && Math.abs(action.getRatio() * stated - 1.0) < RECONCILE_RATIO_TOLERANCE
                    && inFilingWindow(fact, action.getEffectiveDate())) {
                return stated;
            }
        }
        for (SplitPriceCorroborator.Corroboration breakCandidate : priceBreaks) {
            if (inFilingWindow(fact, breakCandidate.breakDate())
                    && logDistance(breakCandidate, stated) <= FILING_RATIO_TOLERANCE_LOG) {
                return stated;
            }
        }
        return 1.0 / stated;
    }

    /** Whether a split of this size is already stored in the fact's window, away from {@code breakDate}. */
    private static boolean explainedElsewhere(
            FilingSplitRatio fact, double multiplier, LocalDate breakDate, List<CorporateAction> existingSplits) {
        for (CorporateAction action : existingSplits) {
            if (action.getRatio() != null
                    && action.getEffectiveDate() != null
                    && Math.abs(action.getRatio() * multiplier - 1.0) < RECONCILE_RATIO_TOLERANCE
                    && inFilingWindow(fact, action.getEffectiveDate())
                    && Math.abs(ChronoUnit.DAYS.between(action.getEffectiveDate(), breakDate))
                            > EXPLAINED_BREAK_WINDOW_DAYS) {
                return true;
            }
        }
        return false;
    }

    /** Whether a split on {@code date} is close enough to when the fact was filed to be its subject. */
    private static boolean inFilingWindow(FilingSplitRatio fact, LocalDate date) {
        return !fact.filed().isBefore(date.minusDays(FILING_RATIO_FILED_BEFORE_DAYS))
                && !fact.filed().isAfter(date.plusDays(FILING_RATIO_FILED_AFTER_DAYS));
    }

    private static double logDistance(SplitPriceCorroborator.Corroboration breakCandidate, double multiplier) {
        return Math.abs(Math.log(breakCandidate.observedMultiplier()) - Math.log(multiplier));
    }

    /** Each stated multiplier, plus its reciprocal when that is a reverse split (see {@link #orientFilingRatio}). */
    private static List<Double> filingScanMultipliers(List<FilingSplitRatio> filingRatios) {
        Set<Double> multipliers = new LinkedHashSet<>();
        for (FilingSplitRatio fact : filingRatios) {
            multipliers.add(fact.multiplier());
            if (fact.multiplier() > 1.0) {
                multipliers.add(1.0 / fact.multiplier());
            }
        }
        return List.copyOf(multipliers);
    }

    private List<SharesEntry> parseSharesEntries(JsonNode root) {
        JsonNode sharesNode = navigatePath(root,
                "facts", "dei", "EntityCommonStockSharesOutstanding", "units", "shares");
        List<SharesEntry> entries = new ArrayList<>();
        if (sharesNode == null || !sharesNode.isArray()) {
            return entries;
        }
        for (JsonNode entry : sharesNode) {
            String form = entry.has("form") ? entry.get("form").asString() : "";
            if (!isRelevantSplitForm(form) || !entry.has("val") || !entry.has("end")) {
                continue;
            }
            long val = entry.get("val").asLong();
            if (val > 0) {
                entries.add(new SharesEntry(LocalDate.parse(entry.get("end").asString()), val));
            }
        }
        entries.sort(Comparator.comparing(SharesEntry::date));
        removeDuplicateDates(entries);
        return entries;
    }

    /** Split ratios the company tagged in its own filings (new shares per old share). */
    private List<FilingSplitRatio> parseFilingSplitRatios(JsonNode root) {
        List<FilingSplitRatio> ratios = new ArrayList<>();
        for (String tag : SPLIT_RATIO_TAGS) {
            JsonNode facts = navigatePath(root, "facts", "us-gaap", tag, "units", "pure");
            if (facts == null || !facts.isArray()) {
                continue;
            }
            for (JsonNode fact : facts) {
                String form = fact.has("form") ? fact.get("form").asString() : "";
                if (!isRelevantSplitForm(form) || !fact.has("val") || !fact.has("filed")) {
                    continue;
                }
                double multiplier = fact.get("val").asDouble();
                if (multiplier <= 0 || Math.abs(multiplier - 1.0) < RATIO_TOLERANCE) {
                    continue;
                }
                ratios.add(new FilingSplitRatio(multiplier, LocalDate.parse(fact.get("filed").asString()),
                        fact.has("accn") ? fact.get("accn").asString() : null));
            }
        }
        return ratios;
    }

    private boolean hasSplitNear(List<CorporateAction> existingSplits, LocalDate date) {
        for (CorporateAction action : existingSplits) {
            if (action.getEffectiveDate() != null
                    && Math.abs(ChronoUnit.DAYS.between(action.getEffectiveDate(), date)) <= EXPLAINED_BREAK_WINDOW_DAYS) {
                return true;
            }
        }
        return false;
    }

    private CorporateActionFilingDateService.SplitDateCandidate findFilingCandidateNear(
            List<CorporateActionFilingDateService.SplitDateCandidate> splitCandidates, LocalDate date) {
        CorporateActionFilingDateService.SplitDateCandidate best = null;
        long bestDistance = Long.MAX_VALUE;
        for (CorporateActionFilingDateService.SplitDateCandidate candidate : splitCandidates) {
            long distance = Math.abs(ChronoUnit.DAYS.between(candidate.effectiveDate(), date));
            if (distance <= PRICE_ONLY_FILING_WINDOW_DAYS && distance < bestDistance) {
                best = candidate;
                bestDistance = distance;
            }
        }
        return best;
    }

    private record PriceOnlyScanResult(int created, int unconfirmed) {
    }

    private SplitDateResolution resolveSplitEffectiveDate(
            LocalDate prevDate,
            LocalDate detectedDate,
            List<CorporateActionFilingDateService.SplitDateCandidate> splitCandidates,
            Set<String> usedSplitCandidateKeys) {
        CorporateActionFilingDateService.SplitDateCandidate bestCandidate = null;
        double bestScore = Double.MAX_VALUE;
        int eligibleCandidates = 0;
        List<String> rejected = new ArrayList<>();
        for (CorporateActionFilingDateService.SplitDateCandidate candidate : splitCandidates) {
            String candidateKey = candidate.accessionNumber() + "|" + candidate.effectiveDate();
            if (usedSplitCandidateKeys.contains(candidateKey)) {
                rejected.add(candidateKey + " rejected: already-used");
                continue;
            }
            long daysToDetected = ChronoUnit.DAYS.between(candidate.effectiveDate(), detectedDate);
            if (daysToDetected < -MAX_SPLIT_CANDIDATE_LAG_DAYS || daysToDetected > MAX_SPLIT_CANDIDATE_LEAD_DAYS) {
                rejected.add(candidateKey + " rejected: out-of-window daysToDetected=" + daysToDetected);
                continue;
            }
            if (candidate.filingDate() != null && prevDate != null && candidate.filingDate().isBefore(prevDate.minusDays(10))) {
                rejected.add(candidateKey + " rejected: filing-too-early filingDate=" + candidate.filingDate());
                continue;
            }
            eligibleCandidates++;
            double score = Math.abs(daysToDetected);
            score -= candidate.confidenceScore() / 20.0;
            if (bestCandidate == null || score < bestScore) {
                bestCandidate = candidate;
                bestScore = score;
            }
        }
        if (bestCandidate != null) {
            long selectedDaysToDetected = ChronoUnit.DAYS.between(bestCandidate.effectiveDate(), detectedDate);
            log.info("Selected split-date candidate {}|{} for detected date {} (eligible={}, score={}, daysToDetected={}, confidence={})",
                    bestCandidate.accessionNumber(),
                    bestCandidate.effectiveDate(),
                    detectedDate,
                    eligibleCandidates,
                    String.format("%.4f", bestScore),
                    selectedDaysToDetected,
                    bestCandidate.confidenceScore());
            if (!rejected.isEmpty()) {
                log.debug("Rejected split candidates for detected date {}: {}", detectedDate, String.join(" | ", rejected));
            }
            usedSplitCandidateKeys.add(bestCandidate.accessionNumber() + "|" + bestCandidate.effectiveDate());
            return new SplitDateResolution(bestCandidate.effectiveDate(), true);
        }
        log.info("No credible SEC split-date candidate found for detected date {}. Using fallback detected date. Rejections: {}",
                detectedDate,
                rejected.isEmpty() ? "none-candidates" : String.join(" | ", rejected));
        return new SplitDateResolution(detectedDate, false);
    }

    private boolean isCommonSplitRatio(double rawRatio) {
        return isNearAnyRatio(rawRatio, allSplitRatios());
    }

    private boolean isPrimarySplitRatio(double snappedRaw) {
        return isNearAnyRatio(snappedRaw, PRIMARY_SPLIT_RATIOS);
    }

    private Set<Double> allSplitRatios() {
        java.util.HashSet<Double> out = new java.util.HashSet<>(PRIMARY_SPLIT_RATIOS);
        out.addAll(EXTENDED_SPLIT_RATIOS);
        return out;
    }

    private boolean isNearAnyRatio(double rawRatio, Set<Double> ratios) {
        for (double common : ratios) {
            if (Math.abs(rawRatio - common) / common < RATIO_TOLERANCE) {
                return true;
            }
        }
        return false;
    }

    private double nearestCommonSplitRatio(double rawRatio) {
        double best = rawRatio;
        double bestRelErr = Double.MAX_VALUE;
        for (double common : allSplitRatios()) {
            double relErr = Math.abs(rawRatio - common) / common;
            if (relErr < bestRelErr) {
                bestRelErr = relErr;
                best = common;
            }
        }
        return bestRelErr < RATIO_TOLERANCE ? best : rawRatio;
    }

    private void removeDuplicateDates(List<SharesEntry> entries) {
        Map<LocalDate, SharesEntry> byDate = new LinkedHashMap<>();
        for (SharesEntry e : entries) {
            SharesEntry existing = byDate.get(e.date());
            if (existing == null || e.shares() > existing.shares()) {
                byDate.put(e.date(), e);
            }
        }
        entries.clear();
        entries.addAll(byDate.values());
    }

    private JsonNode navigatePath(JsonNode node, String... path) {
        for (String key : path) {
            if (node == null) {
                return null;
            }
            node = node.get(key);
        }
        return node;
    }

    private boolean isRelevantSplitForm(String form) {
        if (form == null || form.isBlank()) {
            return false;
        }
        String normalized = form.trim().toUpperCase(java.util.Locale.US);
        String base = normalized.endsWith("/A")
                ? normalized.substring(0, normalized.length() - 2)
                : normalized;
        return switch (base) {
            case "10-K", "10-Q", "8-K", "6-K", "20-F", "40-F" -> true;
            default -> false;
        };
    }

    private record SplitDateResolution(LocalDate effectiveDate, boolean matchedCandidate) {
    }

    private record SharesEntry(LocalDate date, long shares) {
    }

    /** One XBRL split-ratio fact: {@code multiplier} is new shares per old (20 for 20:1, 0.125 for 1:8). */
    private record FilingSplitRatio(double multiplier, LocalDate filed, String accessionNumber) {
    }

    /** @param distance log distance from the break's observed move, to pick between competing facts */
    private record FilingRatioMatch(double multiplier, String accessionNumber, double distance) {
    }

    private record SharesPair(SharesEntry prev, SharesEntry curr, double snappedRaw) {
    }
}
