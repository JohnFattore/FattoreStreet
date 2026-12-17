package com.fattorestreet.sec_api.fundamentals;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import com.fattorestreet.sec_api.client.WebService;
import com.fattorestreet.sec_api.model.Asset;
import com.fattorestreet.sec_api.model.FieldSource;
import com.fattorestreet.sec_api.model.Quarter;
import com.fattorestreet.sec_api.repository.AssetRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EdgarServiceTest {

    @Mock
    private WebService webService;

    @Mock
    private QuarterService quarterService;

    @Mock
    private AssetRepository assetRepository;

    @InjectMocks
    private EdgarService edgarService;

    private void callDeriveBalanceSheetFields(Quarter q) throws Exception {
        Method method = EdgarService.class.getDeclaredMethod("deriveBalanceSheetFields", Quarter.class);
        method.setAccessible(true);
        method.invoke(edgarService, q);
    }

    @Test
    void derivesEquity_whenAssetsAndLiabilitiesPresent() throws Exception {
        Quarter q = new Quarter();
        q.setAssets(1000L);
        q.setLiabilities(600L);

        callDeriveBalanceSheetFields(q);

        assertEquals(400L, q.getStockholdersEquity());
        assertEquals(1000L, q.getAssets());
        assertEquals(600L, q.getLiabilities());
    }

    @Test
    void derivesAssets_whenLiabilitiesAndEquityPresent() throws Exception {
        Quarter q = new Quarter();
        q.setLiabilities(600L);
        q.setStockholdersEquity(400L);

        callDeriveBalanceSheetFields(q);

        assertEquals(1000L, q.getAssets());
        assertEquals(600L, q.getLiabilities());
        assertEquals(400L, q.getStockholdersEquity());
    }

    @Test
    void derivesLiabilities_whenAssetsAndEquityPresent() throws Exception {
        Quarter q = new Quarter();
        q.setAssets(1000L);
        q.setStockholdersEquity(400L);

        callDeriveBalanceSheetFields(q);

        assertEquals(1000L, q.getAssets());
        assertEquals(600L, q.getLiabilities());
        assertEquals(400L, q.getStockholdersEquity());
    }

    @Test
    void noOp_whenAllThreePresent() throws Exception {
        Quarter q = new Quarter();
        q.setAssets(1000L);
        q.setLiabilities(600L);
        q.setStockholdersEquity(400L);

        callDeriveBalanceSheetFields(q);

        assertEquals(1000L, q.getAssets());
        assertEquals(600L, q.getLiabilities());
        assertEquals(400L, q.getStockholdersEquity());
    }

    @Test
    void noOp_whenOnlyOnePresent() throws Exception {
        Quarter q = new Quarter();
        q.setAssets(1000L);

        callDeriveBalanceSheetFields(q);

        assertEquals(1000L, q.getAssets());
        assertNull(q.getLiabilities());
        assertNull(q.getStockholdersEquity());
    }

    @Test
    void noOp_whenNonePresent() throws Exception {
        Quarter q = new Quarter();

        callDeriveBalanceSheetFields(q);

        assertNull(q.getAssets());
        assertNull(q.getLiabilities());
        assertNull(q.getStockholdersEquity());
    }

    @Test
    void handlesNegativeEquity() throws Exception {
        Quarter q = new Quarter();
        q.setAssets(500L);
        q.setLiabilities(800L);

        callDeriveBalanceSheetFields(q);

        assertEquals(-300L, q.getStockholdersEquity());
    }

    private static Asset asset(long cik) {
        Asset a = new Asset();
        a.setId(1L);
        a.setCik(cik);
        return a;
    }

    // --- syncFramesFull (XBRL frames sync) ---

    @Test
    void syncFramesFull_collectsFramesAndDerivesMissingQuarterFromAnnual() throws Exception {
        Asset apple = asset(320193L);
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(apple));
        when(assetRepository.countByIsFund(true)).thenReturn(7L);
        // Default: every frame request returns an empty payload.
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");

        // Q1-Q3 2024 net income frames; Q4 comes only from the annual total.
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q1"))
                .thenReturn(frame("2024-01-01", "2024-03-31", 100, 2024, "Q1"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q2"))
                .thenReturn(frame("2024-04-01", "2024-06-30", 200, 2024, "Q2"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q3"))
                .thenReturn(frame("2024-07-01", "2024-09-30", 300, 2024, "Q3"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024"))
                .thenReturn(frame("2024-01-01", "2024-12-31", 1000, 2024, "FY"));

        var result = edgarService.syncFramesFull();

        assertEquals(1, result.get("equitiesProcessed"));
        assertEquals(7L, result.get("fundsSkipped"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<Quarter>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(quarterService).batchUpsertQuarters(eq(2024), eq(1), captor.capture());
        assertEquals(100L, captor.getValue().iterator().next().getNetIncomeLoss());

        verify(quarterService).batchUpsertQuarters(eq(2024), eq(4), captor.capture());
        Quarter q4 = captor.getValue().iterator().next();
        assertEquals(400L, q4.getNetIncomeLoss(), "Q4 must be derived as annual - (Q1+Q2+Q3)");
        assertEquals("2024-12-31", q4.getPeriodEnd().toString());
    }

    @Test
    void syncFrames_firstListedTagWinsForBalanceSheetFields() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");

        // The company reports total inventory and its finished-goods subset. The fallback is fetched
        // after the primary tag and must not overwrite it, as it did when getQuarterField had no
        // balance-sheet cases and so always reported the field as unset.
        when(webService.fetchXbrlFrames("us-gaap", "InventoryNet", "USD", "CY2026Q1I"))
                .thenReturn(instantFrame("2026-03-31", 500));
        when(webService.fetchXbrlFrames("us-gaap", "InventoryFinishedGoods", "USD", "CY2026Q1I"))
                .thenReturn(instantFrame("2026-03-31", 120));
        when(webService.fetchXbrlFrames("us-gaap", "StockholdersEquity", "USD", "CY2026Q1I"))
                .thenReturn(instantFrame("2026-03-31", 900));
        when(webService.fetchXbrlFrames("us-gaap", "CommonStockholdersEquity", "USD", "CY2026Q1I"))
                .thenReturn(instantFrame("2026-03-31", 850));

        edgarService.syncFrames(2026, LocalDate.of(2026, 4, 15));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<Quarter>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(quarterService).batchUpsertQuarters(eq(2026), eq(1), captor.capture());
        Quarter q1 = captor.getValue().iterator().next();
        assertEquals(500L, q1.getInventoryNet());
        assertEquals(900L, q1.getStockholdersEquity());
    }

    @Test
    void syncFramesFull_ignoresFramesForUnknownCiksAndNonQuarterPeriods() throws Exception {
        Asset apple = asset(320193L);
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(apple));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");

        // Unknown CIK plus a 6-month "quarter": both must be dropped.
        when(webService.fetchXbrlFrames("us-gaap", "Revenues", "USD", "CY2024Q1"))
                .thenReturn("""
                        {"data": [
                          {"cik": 999999, "start": "2024-01-01", "end": "2024-03-31", "val": 5,
                           "fy": 2024, "fp": "Q1"},
                          {"cik": 320193, "start": "2024-01-01", "end": "2024-06-30", "val": 5,
                           "fy": 2024, "fp": "Q1"}
                        ]}
                        """);

        edgarService.syncFramesFull();

        verify(quarterService, org.mockito.Mockito.never())
                .batchUpsertQuarters(any(), any(), any());
    }

    // --- provenance (field sources) ---

    @Test
    void syncFrames_recordsWhereEachFigureCameFrom() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q1"))
                .thenReturn(frame("2024-01-01", "2024-03-31", 100, 2024, "Q1"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q2"))
                .thenReturn(frame("2024-04-01", "2024-06-30", 200, 2024, "Q2"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q3"))
                .thenReturn(frame("2024-07-01", "2024-09-30", 300, 2024, "Q3"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024"))
                .thenReturn(frame("2024-01-01", "2024-12-31", 1000, 2024, "FY"));

        edgarService.syncFrames(2024, LocalDate.of(2025, 1, 15));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Collection<Quarter>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(quarterService).batchUpsertQuarters(eq(2024), eq(1), captor.capture());
        FieldSource q1 = captor.getValue().iterator().next().getFieldSource("netIncomeLoss");
        assertEquals(new FieldSource("NetIncomeLoss", FieldSource.Method.REPORTED, "accn-Q1"), q1);

        verify(quarterService).batchUpsertQuarters(eq(2024), eq(4), captor.capture());
        FieldSource q4 = captor.getValue().iterator().next().getFieldSource("netIncomeLoss");
        assertEquals(new FieldSource("NetIncomeLoss", FieldSource.Method.ANNUAL_MINUS_QUARTERS, "accn-FY"), q4,
                "a derived figure names the concept and filing of the annual total it came from");
    }

    @Test
    void syncFrames_doesNotDeriveAQuarterAcrossDifferentConcepts() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");
        // Quarters exclude minority interests (NetIncomeLoss); the only annual total includes them
        // (ProfitLoss). Subtracting one from the other measures nothing.
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q1"))
                .thenReturn(frame("2024-01-01", "2024-03-31", 100, 2024, "Q1"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q2"))
                .thenReturn(frame("2024-04-01", "2024-06-30", 200, 2024, "Q2"));
        when(webService.fetchXbrlFrames("us-gaap", "NetIncomeLoss", "USD", "CY2024Q3"))
                .thenReturn(frame("2024-07-01", "2024-09-30", 300, 2024, "Q3"));
        when(webService.fetchXbrlFrames("us-gaap", "ProfitLoss", "USD", "CY2024"))
                .thenReturn(frame("2024-01-01", "2024-12-31", 1100, 2024, "FY"));

        edgarService.syncFrames(2024, LocalDate.of(2025, 1, 15));

        verify(quarterService).batchUpsertQuarters(eq(2024), eq(3), any());
        verify(quarterService, org.mockito.Mockito.never()).batchUpsertQuarters(eq(2024), eq(4), any());
    }

    @Test
    void deriveBalanceSheetFields_marksTheDerivedFigure() throws Exception {
        Quarter q = new Quarter();
        q.setAssets(1000L);
        q.setLiabilities(600L);
        q.putFieldSource("assets", FieldSource.reported("Assets", "accn-1"));
        q.putFieldSource("liabilities", FieldSource.reported("Liabilities", "accn-1"));

        callDeriveBalanceSheetFields(q);

        assertEquals(400L, q.getStockholdersEquity());
        assertEquals(FieldSource.Method.BALANCE_SHEET_IDENTITY, q.getFieldSource("stockholdersEquity").method());
        assertEquals(FieldSource.Method.REPORTED, q.getFieldSource("assets").method());
    }

    // --- syncFrames (bounded year window) ---

    @Test
    void syncFrames_requestsOnlyPeriodsInsideTheWindow() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");

        var result = edgarService.syncFrames(2026, LocalDate.of(2026, 11, 24));

        assertEquals(2026, result.startYear());
        assertEquals(2026, result.endYear());
        // The window is what bounds the SEC request count; anything outside it must not be fetched.
        verify(webService, org.mockito.Mockito.never())
                .fetchXbrlFrames(anyString(), anyString(), anyString(), eq("CY2025Q1"));
        verify(webService).fetchXbrlFrames("us-gaap", "Revenues", "USD", "CY2026Q1");
        verify(webService).fetchXbrlFrames("us-gaap", "Revenues", "USD", "CY2026");
    }

    @Test
    void syncFrames_skipsQuartersThatHaveNotEnded() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");

        edgarService.syncFrames(2026, LocalDate.of(2026, 11, 24));

        // Q3 ended Sep 30; Q4 is still in progress, so SEC has no frame for it (duration or instant).
        verify(webService).fetchXbrlFrames("us-gaap", "Revenues", "USD", "CY2026Q3");
        verify(webService).fetchXbrlFrames("us-gaap", "Assets", "USD", "CY2026Q3I");
        verify(webService, org.mockito.Mockito.never())
                .fetchXbrlFrames(anyString(), anyString(), anyString(), eq("CY2026Q4"));
        verify(webService, org.mockito.Mockito.never())
                .fetchXbrlFrames(anyString(), anyString(), anyString(), eq("CY2026Q4I"));
        // Annual frames for the current year are still fetched: fiscal years ending mid-year land there.
        verify(webService).fetchXbrlFrames("us-gaap", "Revenues", "USD", "CY2026");
    }

    @Test
    void quarterEnded_isFalseOnTheQuarterEndDateAndTrueTheDayAfter() {
        assertFalse(EdgarService.quarterEnded(2026, 3, LocalDate.of(2026, 9, 30)));
        assertTrue(EdgarService.quarterEnded(2026, 3, LocalDate.of(2026, 10, 1)));
        assertTrue(EdgarService.quarterEnded(2025, 4, LocalDate.of(2026, 1, 1)));
        assertFalse(EdgarService.quarterEnded(2026, 1, LocalDate.of(2026, 3, 31)));
    }

    @Test
    void syncFrames_counts404AsMissingRatherThanFailed() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");
        // A retired tag SEC publishes no frame for, as with SalesRevenueNet after 2018.
        when(webService.fetchXbrlFrames("us-gaap", "SalesRevenueNet", "USD", "CY2026Q1"))
                .thenThrow(HttpClientErrorException.create(HttpStatus.NOT_FOUND, "Not Found",
                        HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8));

        var result = edgarService.syncFrames(2026, LocalDate.of(2026, 4, 15));

        assertEquals(1, result.framesMissing());
        assertEquals(0, result.frameFailures());
    }

    @Test
    void syncFrames_countsFrameFailuresWithoutAborting() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        // Every request fails, as it would with a 403 "Undeclared Automated Tool" from an empty
        // User-Agent. The sync still completes; the runner is what turns this into a failed task.
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("403 Forbidden"));

        var result = edgarService.syncFrames(2026, LocalDate.of(2026, 11, 24));

        assertTrue(result.frameRequests() > 0);
        assertEquals(result.frameRequests(), result.frameFailures());
        assertEquals(0, result.quartersPersisted());
    }

    @Test
    void syncFramesFull_startsAtTheFramesEpoch() throws Exception {
        when(assetRepository.findByIsFund(false)).thenReturn(List.of(asset(320193L)));
        when(assetRepository.countByIsFund(true)).thenReturn(0L);
        lenient().when(webService.fetchXbrlFrames(anyString(), anyString(), anyString(), anyString()))
                .thenReturn("{}");

        edgarService.syncFramesFull();

        verify(webService).fetchXbrlFrames("us-gaap", "Revenues", "USD",
                "CY" + EdgarService.FRAMES_START_YEAR + "Q1");
    }

    private static String frame(String start, String end, long val, int fy, String fp) {
        return """
                {"data": [
                  {"cik": 320193, "start": "%s", "end": "%s", "val": %d, "fy": %d, "fp": "%s",
                   "accn": "accn-%s"}
                ]}
                """.formatted(start, end, val, fy, fp, fp);
    }

    /** A balance-sheet (instant) frame: SEC sends no start date and no fiscal period for these. */
    private static String instantFrame(String end, long val) {
        return """
                {"data": [
                  {"cik": 320193, "end": "%s", "val": %d}
                ]}
                """.formatted(end, val);
    }
}
