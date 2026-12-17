package com.fattorestreet.sec_api.corporateaction.support;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fattorestreet.sec_api.corporateaction.CorporateActionFilingDateService;
import com.fattorestreet.sec_api.corporateaction.CorporateActionFilingDateService.SplitDateCandidate;
import com.fattorestreet.sec_api.corporateaction.EquityCorporateActionService.SplitDetectionStats;
import com.fattorestreet.sec_api.model.CorporateAction;
import com.fattorestreet.sec_api.model.CorporateAction.ActionType;
import com.fattorestreet.sec_api.repository.CorporateActionRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EquitySplitDetectorTest {

    private static final String TICKER = "AAPL";
    private static final long CIK = 320193L;
    private static final SplitPriceCorroborator.PriceSeries EMPTY_SERIES =
            new SplitPriceCorroborator.PriceSeries(List.of(), new double[0]);

    @Mock
    private CorporateActionFilingDateService corporateActionFilingDateService;
    @Mock
    private CorporateActionRepository corporateActionRepository;
    @Mock
    private SplitPriceCorroborator splitPriceCorroborator;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private EquitySplitDetector detector;

    @BeforeEach
    void setUp() {
        detector = new EquitySplitDetector(
                corporateActionFilingDateService, corporateActionRepository, splitPriceCorroborator);
        lenient().when(splitPriceCorroborator.load(anyString())).thenReturn(EMPTY_SERIES);
    }

    private JsonNode facts(String sharesEntries) {
        return objectMapper.readTree("""
                {
                  "facts": {
                    "dei": {
                      "EntityCommonStockSharesOutstanding": {
                        "units": {
                          "shares": %s
                        }
                      }
                    }
                  }
                }
                """.formatted(sharesEntries));
    }

    private static String sharesEntry(String end, long val, String form) {
        return "{\"end\": \"%s\", \"val\": %d, \"form\": \"%s\"}".formatted(end, val, form);
    }

    private static CorporateAction existingSplit(LocalDate effectiveDate, double ratio, Double confidence, String exDateSource) {
        CorporateAction action = new CorporateAction();
        action.setTicker(TICKER);
        action.setActionType(ActionType.SPLIT);
        action.setEffectiveDate(effectiveDate);
        action.setRatio(ratio);
        action.setConfidenceScore(confidence);
        action.setExDateSource(exDateSource);
        action.setSourceType(CorporateAction.SourceType.SEC_EQUITY_XBRL);
        return action;
    }

    private static SplitPriceCorroborator.Corroboration corroboration(LocalDate breakDate, double multiplier) {
        return new SplitPriceCorroborator.Corroboration(breakDate, multiplier, multiplier, 0.0);
    }

    @Test
    void detectsForwardSplitWithFallbackDate() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 200_000_000L, "10-Q")));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        CorporateAction saved = captor.getValue();
        assertEquals(TICKER, saved.getTicker());
        assertEquals(ActionType.SPLIT, saved.getActionType());
        assertEquals(0.5, saved.getRatio());
        // No SEC candidate and no price coverage: falls back to the shares-entry date.
        assertEquals(LocalDate.of(2020, 6, 30), saved.getEffectiveDate());
        assertEquals(CorporateAction.SourceType.SEC_EQUITY_XBRL, saved.getSourceType());
        assertEquals(CorporateAction.EX_DATE_SOURCE_SHARE_FACT, saved.getExDateSource());
        assertEquals(1, stats.created());
    }

    @Test
    void prefersSecSplitDateCandidateInsideWindow() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-09-30", 400_000_000L, "10-Q")));
        SplitDateCandidate candidate = new SplitDateCandidate(
                LocalDate.of(2020, 8, 31), LocalDate.of(2020, 7, 31), "acc-1", 90);
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of(candidate));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(LocalDate.of(2020, 8, 31), captor.getValue().getEffectiveDate());
        assertEquals(0.25, captor.getValue().getRatio());
        assertEquals(CorporateAction.EX_DATE_SOURCE_FILING_TEXT, captor.getValue().getExDateSource());
        assertEquals(1, stats.created());
    }

    @Test
    void priceBreakOverridesFilingCandidateDate() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-09-30", 400_000_000L, "10-Q")));
        SplitDateCandidate candidate = new SplitDateCandidate(
                LocalDate.of(2020, 8, 31), LocalDate.of(2020, 7, 31), "acc-1", 90);
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of(candidate));
        when(splitPriceCorroborator.corroborate(any(), anyDouble(), any(), any()))
                .thenReturn(Optional.of(corroboration(LocalDate.of(2020, 8, 28), 4.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(LocalDate.of(2020, 8, 28), captor.getValue().getEffectiveDate());
        assertEquals(CorporateAction.EX_DATE_SOURCE_PRICE_BREAK, captor.getValue().getExDateSource());
        assertEquals(100.0, captor.getValue().getConfidenceScore());
        assertEquals(1, stats.priceCorroborated());
        assertEquals(1, stats.priceSnapped());
    }

    @Test
    void coveredWindowWithoutBreakRejectsSplit() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 200_000_000L, "10-Q")));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.windowFullyCovered(any(), any(), any())).thenReturn(true);

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(0, stats.created());
        assertEquals(1, stats.priceRejected());
    }

    @Test
    void reDatingUpdatesExistingRowInsteadOfInserting() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 200_000_000L, "10-Q")));
        CorporateAction existing = existingSplit(
                LocalDate.of(2020, 6, 30), 0.5, 40.0, CorporateAction.EX_DATE_SOURCE_SHARE_FACT);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(existing));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.corroborate(any(), anyDouble(), any(), any()))
                .thenReturn(Optional.of(corroboration(LocalDate.of(2020, 6, 15), 2.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        // Same entity re-dated in place; nothing new inserted.
        verify(corporateActionRepository).save(same(existing));
        assertEquals(LocalDate.of(2020, 6, 15), existing.getEffectiveDate());
        assertEquals(CorporateAction.EX_DATE_SOURCE_PRICE_BREAK, existing.getExDateSource());
        assertEquals(100.0, existing.getConfidenceScore());
        assertEquals(0, stats.created());
        assertEquals(1, stats.priceSnapped());
    }

    @Test
    void weakerResolutionDoesNotMoveWellGroundedDate() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 200_000_000L, "10-Q")));
        CorporateAction existing = existingSplit(
                LocalDate.of(2020, 6, 15), 0.5, 100.0, CorporateAction.EX_DATE_SOURCE_PRICE_BREAK);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(existing));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        // Share-fact fallback (confidence 40) must not overwrite the price-break date.
        verify(corporateActionRepository, never()).save(any());
        assertEquals(LocalDate.of(2020, 6, 15), existing.getEffectiveDate());
        assertEquals(0, stats.created());
    }

    @Test
    void skipsWhenSplitAlreadyPersistedWithSameGrounding() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 200_000_000L, "10-Q")));
        CorporateAction existing = existingSplit(
                LocalDate.of(2020, 6, 30), 0.5, 40.0, CorporateAction.EX_DATE_SOURCE_SHARE_FACT);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(existing));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(0, stats.created());
    }

    @Test
    void noSplitWhenSharesStayFlat() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 101_000_000L, "10-Q")));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        // No ratio jump and no price break: the filing scan is skipped entirely.
        verify(corporateActionFilingDateService, never()).fetchSplitEffectiveDates(anyLong());
        assertEquals(0, stats.created());
        assertEquals(2, stats.sharesFactsParsed());
    }

    @Test
    void missingSharesFactsWithNoPriceBreaksCreatesNothing() {
        JsonNode root = objectMapper.readTree("{\"facts\": {}}");

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        assertEquals(0, stats.sharesFactsParsed());
        assertEquals(0, stats.created());
        verifyNoInteractions(corporateActionFilingDateService);
    }

    /** companyfacts holding only split-ratio facts; each entry is "val|filed|accn". */
    private JsonNode ratioFacts(String... entries) {
        List<String> rows = new java.util.ArrayList<>();
        for (String entry : entries) {
            String[] p = entry.split("\\|", -1);
            rows.add("{\"val\": %s, \"filed\": \"%s\", \"accn\": \"%s\", \"form\": \"10-Q\"}"
                    .formatted(p[0], p[1], p[2]));
        }
        return objectMapper.readTree("""
                {"facts": {"us-gaap": {"StockholdersEquityNoteStockSplitConversionRatio1":
                  {"units": {"pure": [%s]}}}}}
                """.formatted(String.join(", ", rows)));
    }

    private static SplitPriceCorroborator.Corroboration observedBreak(
            LocalDate breakDate, double observed, double snapped) {
        return new SplitPriceCorroborator.Corroboration(
                breakDate, observed, snapped, Math.abs(Math.log(observed / snapped)));
    }

    @Test
    void multiClassFilerWithoutShareFactsStillGetsPriceScanSplit() {
        // Alphabet reports cover-page shares only per class, so companyfacts has no dei share
        // series. Its 20:1 split (2022-07-18) must still be found from the price break.
        JsonNode root = ratioFacts("20|2022-04-27|acc-goog");
        LocalDate breakDate = LocalDate.of(2022, 7, 18);
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(observedBreak(breakDate, 2235.34 / 109.06, 20.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        CorporateAction saved = captor.getValue();
        assertEquals(breakDate, saved.getEffectiveDate());
        assertEquals(0.05, saved.getRatio(), 1e-9);
        assertEquals(CorporateAction.SourceType.SEC_EQUITY_XBRL, saved.getSourceType());
        assertEquals(CorporateAction.EX_DATE_SOURCE_PRICE_BREAK, saved.getExDateSource());
        assertEquals("acc-goog", saved.getAccessionNumber());
        assertEquals(0, stats.sharesFactsParsed());
        assertEquals(1, stats.created());
    }

    @Test
    void filingRatioOverridesNearestStandardRatio() {
        // Tesla's 5:1 split (2020-08-31) closed up ~16% on the day, so the raw move (4.31x)
        // snaps to 4. The filing's stated ratio of 5 has to win.
        JsonNode root = ratioFacts("5|2020-10-26|acc-tsla");
        LocalDate breakDate = LocalDate.of(2020, 8, 31);
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(observedBreak(breakDate, 2215.57 / 514.45, 4.0)));

        detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(0.2, captor.getValue().getRatio(), 1e-9);
    }

    @Test
    void correctsStoredPriceSnappedRatioFromFiling() {
        JsonNode root = ratioFacts("5|2020-10-26|acc-tsla");
        LocalDate breakDate = LocalDate.of(2020, 8, 31);
        CorporateAction existing = existingSplit(breakDate, 0.25, 90.0, CorporateAction.EX_DATE_SOURCE_PRICE_BREAK);
        existing.setSourceType(CorporateAction.SourceType.SEC_PRICE_CORROBORATED);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(existing));
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(observedBreak(breakDate, 2215.57 / 514.45, 4.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository).save(existing);
        assertEquals(0.2, existing.getRatio(), 1e-9);
        assertEquals(breakDate, existing.getEffectiveDate());
        assertEquals(CorporateAction.SourceType.SEC_EQUITY_XBRL, existing.getSourceType());
        assertEquals("acc-tsla", existing.getAccessionNumber());
        assertEquals(0, stats.created());
    }

    @Test
    void neverCorrectsManualSplitRatio() {
        JsonNode root = ratioFacts("5|2020-10-26|acc-tsla");
        LocalDate breakDate = LocalDate.of(2020, 8, 31);
        CorporateAction existing = existingSplit(breakDate, 0.25, 100.0, CorporateAction.EX_DATE_SOURCE_PRICE_BREAK);
        existing.setSourceType(CorporateAction.SourceType.MANUAL);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(existing));
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(observedBreak(breakDate, 2215.57 / 514.45, 4.0)));

        detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(0.25, existing.getRatio());
    }

    @Test
    void reverseSplitMatchesWhicheverWayTheFilingTagsIt() {
        // GE tagged its 1:8 reverse split as 0.125; other filers tag the same thing as 8.
        // Either way 0.125 is scanned, and with no break at 8x the "8" fact is read reversed.
        LocalDate breakDate = LocalDate.of(2021, 8, 2);
        for (String tagged : List.of("0.125", "8")) {
            reset(corporateActionRepository, splitPriceCorroborator, corporateActionFilingDateService);
            when(splitPriceCorroborator.load(anyString())).thenReturn(EMPTY_SERIES);
            when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
            when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                    .thenReturn(List.of(observedBreak(breakDate, 12.955 / 100.575, 0.125)));

            detector.detectSplits(TICKER, CIK, ratioFacts(tagged + "|2021-10-29|acc-ge"));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<java.util.Collection<Double>> multipliers =
                    ArgumentCaptor.forClass(java.util.Collection.class);
            verify(splitPriceCorroborator).scanForSplitLikeBreaks(any(), any(), multipliers.capture());
            assertTrue(multipliers.getValue().contains(0.125));
            ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
            verify(corporateActionRepository).save(captor.capture());
            assertEquals(8.0, captor.getValue().getRatio(), 1e-9, "tagged as " + tagged);
        }
    }

    @Test
    void crashAfterStoredForwardSplitIsNotASecondSplit() {
        // A 2:1 split is stored; eight months later a persistent ~52% drop reads as ~2.1x.
        // The filing's 2:1 is already explained, so the crash stays an unconfirmed break.
        LocalDate splitDate = LocalDate.of(2022, 7, 18);
        JsonNode root = ratioFacts("2|2022-10-27|acc-split");
        CorporateAction stored = existingSplit(splitDate, 0.5, 100.0, CorporateAction.EX_DATE_SOURCE_PRICE_BREAK);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(stored));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any())).thenReturn(List.of(
                observedBreak(splitDate, 2.01, 2.0),
                observedBreak(LocalDate.of(2023, 3, 15), 2.1, 2.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(0.5, stored.getRatio());
        assertEquals(1, stats.priceOnlyUnconfirmed());
        assertEquals(0, stats.created());
    }

    @Test
    void filingExplainsOnlyTheClosestOfSeveralBreaks() {
        // Neither the split nor a later crash is stored yet: the filing explains only the break
        // nearest its ratio, and the crash gets no filing support.
        LocalDate splitDate = LocalDate.of(2022, 7, 18);
        JsonNode root = ratioFacts("2|2022-10-27|acc-split");
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any())).thenReturn(List.of(
                observedBreak(splitDate, 2.01, 2.0),
                observedBreak(LocalDate.of(2023, 3, 15), 2.3, 2.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(splitDate, captor.getValue().getEffectiveDate());
        assertEquals(0.5, captor.getValue().getRatio(), 1e-9);
        assertEquals(1, stats.priceOnlyUnconfirmed());
    }

    @Test
    void doublingNearForwardSplitFilingIsNotAReverseSplit() {
        // The 2:1 filing matches its own break as stated, so it is never read as 1:2, and a
        // later persistent doubling of the price stays unconfirmed.
        LocalDate splitDate = LocalDate.of(2022, 7, 18);
        JsonNode root = ratioFacts("2|2022-10-27|acc-split");
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any())).thenReturn(List.of(
                observedBreak(splitDate, 2.01, 2.0),
                observedBreak(LocalDate.of(2022, 12, 5), 0.49, 0.5)));

        detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(splitDate, captor.getValue().getEffectiveDate());
        assertEquals(0.5, captor.getValue().getRatio(), 1e-9);
    }

    @Test
    void storedForwardSplitWithoutItsBreakStillBlocksReverseReading() {
        // The 2:1 split is stored (dated from share counts, say) but the scan doesn't return its
        // break. The stored split alone must keep the filing from being read as 1:2, so a later
        // persistent doubling of the price stays unconfirmed.
        JsonNode root = ratioFacts("2|2022-10-27|acc-split");
        CorporateAction stored = existingSplit(
                LocalDate.of(2022, 7, 18), 0.5, 40.0, CorporateAction.EX_DATE_SOURCE_SHARE_FACT);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(stored));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(observedBreak(LocalDate.of(2022, 12, 5), 0.49, 0.5)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(1, stats.priceOnlyUnconfirmed());
        assertEquals(0, stats.created());
    }

    @Test
    void filingRatioFiledFarFromBreakIsIgnored() {
        // A 2:1 fact filed years earlier says nothing about this break; a 2.0x mid-size move
        // without a nearby filing candidate stays unconfirmed, as before.
        JsonNode root = ratioFacts("2|2016-02-11|acc-old");
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(observedBreak(LocalDate.of(2022, 7, 18), 2.02, 2.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(1, stats.priceOnlyUnconfirmed());
    }

    @Test
    void ignoresIrrelevantForms() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "S-1"),
                sharesEntry("2020-06-30", 200_000_000L, "S-1")));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        assertEquals(0, stats.sharesFactsParsed());
        verify(corporateActionRepository, never()).save(any());
        verify(corporateActionFilingDateService, never()).fetchSplitEffectiveDates(anyLong());
    }

    @Test
    void extendedRatioRequiresSecDateConfirmation() {
        // 3:2 split (x1.5) is an "extended" ratio: skipped without a matching SEC candidate
        // or a corroborating price break.
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 150_000_000L, "10-Q")));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(0, stats.created());
    }

    @Test
    void extendedRatioPersistedWhenSecCandidateMatches() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 150_000_000L, "10-Q")));
        SplitDateCandidate candidate = new SplitDateCandidate(
                LocalDate.of(2020, 6, 15), LocalDate.of(2020, 5, 20), "acc-2", 80);
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of(candidate));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(1.0 / 1.5, captor.getValue().getRatio(), 1e-9);
        assertEquals(1, stats.created());
    }

    @Test
    void extendedRatioPersistedWhenPriceBreakConfirms() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 150_000_000L, "10-Q")));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.corroborate(any(), anyDouble(), any(), any()))
                .thenReturn(Optional.of(corroboration(LocalDate.of(2020, 6, 12), 1.5)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(LocalDate.of(2020, 6, 12), captor.getValue().getEffectiveDate());
        assertEquals(1.0 / 1.5, captor.getValue().getRatio(), 1e-9);
        assertEquals(1, stats.created());
    }

    @Test
    void skipsSharesPairsWithHugeGaps() {
        // > 400 days between observations: a doubling is not credible split evidence.
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2018-03-31", 100_000_000L, "10-K"),
                sharesEntry("2020-06-30", 200_000_000L, "10-K")));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        verify(corporateActionFilingDateService, never()).fetchSplitEffectiveDates(anyLong());
        assertEquals(0, stats.created());
    }

    @Test
    void detectsReverseSplit() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 25_000_000L, "10-Q")));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());

        detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(4.0, captor.getValue().getRatio(), 1e-9);
    }

    @Test
    void duplicateDatesKeepLargestSharesValue() {
        // Two rows for the same end date (original + amendment): the larger value wins,
        // so no bogus 2:1 "split" between them is detected.
        JsonNode root = facts("[%s, %s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-03-31", 200_000_000L, "10-Q/A"),
                sharesEntry("2020-06-30", 200_000_000L, "10-Q")));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        verify(corporateActionFilingDateService, never()).fetchSplitEffectiveDates(anyLong());
        assertEquals(0, stats.created());
    }

    @Test
    void priceOnlyBreakWithFilingCandidatePersists() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 100_000_000L, "10-Q")));
        SplitDateCandidate candidate = new SplitDateCandidate(
                LocalDate.of(2020, 5, 4), LocalDate.of(2020, 4, 20), "acc-3", 85);
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of(candidate));
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(corroboration(LocalDate.of(2020, 5, 4), 2.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        CorporateAction saved = captor.getValue();
        assertEquals(CorporateAction.SourceType.SEC_PRICE_CORROBORATED, saved.getSourceType());
        assertEquals(LocalDate.of(2020, 5, 4), saved.getEffectiveDate());
        assertEquals(0.5, saved.getRatio());
        assertEquals(90.0, saved.getConfidenceScore());
        assertEquals("acc-3", saved.getAccessionNumber());
        assertEquals(1, stats.priceOnlyDetected());
        assertEquals(1, stats.created());
    }

    @Test
    void priceOnlyMidSizeBreakWithoutFilingCandidateStaysUnconfirmed() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 100_000_000L, "10-Q")));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(corroboration(LocalDate.of(2020, 5, 4), 2.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        assertEquals(1, stats.priceOnlyUnconfirmed());
        assertEquals(0, stats.created());
    }

    @Test
    void priceOnlyLargeBreakPersistsWithoutFilingCandidate() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 100_000_000L, "10-Q")));
        when(corporateActionFilingDateService.fetchSplitEffectiveDates(CIK)).thenReturn(List.of());
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(corroboration(LocalDate.of(2020, 5, 4), 10.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        ArgumentCaptor<CorporateAction> captor = ArgumentCaptor.forClass(CorporateAction.class);
        verify(corporateActionRepository).save(captor.capture());
        assertEquals(0.1, captor.getValue().getRatio(), 1e-9);
        assertEquals(60.0, captor.getValue().getConfidenceScore());
        assertEquals(1, stats.priceOnlyDetected());
    }

    @Test
    void priceOnlyBreakNearExistingSplitIsExplained() {
        JsonNode root = facts("[%s, %s]".formatted(
                sharesEntry("2020-03-31", 100_000_000L, "10-Q"),
                sharesEntry("2020-06-30", 100_000_000L, "10-Q")));
        CorporateAction existing = existingSplit(
                LocalDate.of(2020, 5, 1), 0.5, 100.0, CorporateAction.EX_DATE_SOURCE_PRICE_BREAK);
        when(corporateActionRepository.findByTicker(TICKER)).thenReturn(List.of(existing));
        when(splitPriceCorroborator.scanForSplitLikeBreaks(any(), any(), any()))
                .thenReturn(List.of(corroboration(LocalDate.of(2020, 5, 4), 2.0)));

        SplitDetectionStats stats = detector.detectSplits(TICKER, CIK, root);

        verify(corporateActionRepository, never()).save(any());
        // The break is already explained by the persisted split, so no filing scan either.
        verify(corporateActionFilingDateService, never()).fetchSplitEffectiveDates(anyLong());
        assertEquals(0, stats.priceOnlyDetected());
        assertEquals(0, stats.priceOnlyUnconfirmed());
    }
}
