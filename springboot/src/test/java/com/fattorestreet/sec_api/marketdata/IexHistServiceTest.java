package com.fattorestreet.sec_api.marketdata;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Flow;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntSupplier;
import java.util.zip.GZIPOutputStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fattorestreet.sec_api.model.DailyPrice;
import com.fattorestreet.sec_api.repository.DailyPriceRepository;
import com.fattorestreet.sec_api.testsupport.PcapTestData;
import com.fattorestreet.sec_api.util.MarketTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IexHistServiceTest {

    private static final DateTimeFormatter KEY_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    @Mock
    private DailyPriceRepository dailyPriceRepository;
    @Mock
    private HttpClient httpClient;

    private IexHistService service;

    @BeforeEach
    void setUp() {
        service = new IexHistService(dailyPriceRepository, httpClient);
    }

    /** Most recent date before today that the service considers a trading day. */
    private static LocalDate latestTradingDay() {
        LocalDate date = LocalDate.now(MarketTime.MARKET).minusDays(1);
        while (!isTradingDay(date)) {
            date = date.minusDays(1);
        }
        return date;
    }

    // Mirrors IexHistService.isTradingDay so the test stays date-independent.
    private static boolean isTradingDay(LocalDate date) {
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) return false;
        if (Set.of(MonthDay.of(1, 1), MonthDay.of(6, 19), MonthDay.of(7, 4), MonthDay.of(12, 25))
                .contains(MonthDay.from(date))) return false;
        int nth = (date.getDayOfMonth() - 1) / 7 + 1;
        if (date.getMonthValue() == 1 && dow == DayOfWeek.MONDAY && nth == 3) return false;
        if (date.getMonthValue() == 2 && dow == DayOfWeek.MONDAY && nth == 3) return false;
        if (date.getMonthValue() == 5 && dow == DayOfWeek.MONDAY && date.getDayOfMonth() > 24) return false;
        if (date.getMonthValue() == 9 && dow == DayOfWeek.MONDAY && nth == 1) return false;
        if (date.getMonthValue() == 11 && dow == DayOfWeek.THURSDAY && nth == 4) return false;
        return true;
    }

    private static byte[] gzip(byte[] bytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gz = new GZIPOutputStream(out)) {
            gz.write(bytes);
        }
        return out.toByteArray();
    }

    /**
     * Stubs the HttpClient: a HEAD probe answers {@code headStatus} with a Content-Length, and a GET
     * answers {@code getStatus}, streaming the given bytes through the service's real ofFile
     * BodyHandler so its temp file gets written.
     */
    private void stubHttp(IntSupplier headStatus, int getStatus, byte[] downloadBytes) throws Exception {
        when(httpClient.send(any(HttpRequest.class), any()))
                .thenAnswer(invocation -> {
                    HttpRequest request = invocation.getArgument(0);
                    if ("HEAD".equals(request.method())) {
                        HttpResponse<Void> response = mock(HttpResponse.class);
                        when(response.statusCode()).thenReturn(headStatus.getAsInt());
                        lenient().when(response.headers()).thenReturn(HttpHeaders.of(
                                Map.of("Content-Length", List.of("2097152")), (a, b) -> true));
                        return response;
                    }
                    HttpResponse.BodyHandler<Object> handler = invocation.getArgument(1);
                    Object body = feedBodyHandler(handler, downloadBytes);
                    HttpResponse<Object> response = mock(HttpResponse.class);
                    lenient().when(response.statusCode()).thenReturn(getStatus);
                    lenient().when(response.body()).thenReturn(body);
                    return response;
                });
    }

    private void stubHttp(byte[] downloadBytes) throws Exception {
        stubHttp(() -> 200, 200, downloadBytes);
    }

    private static <T> T feedBodyHandler(HttpResponse.BodyHandler<T> handler, byte[] bytes) {
        HttpResponse.BodySubscriber<T> subscriber = handler.apply(new HttpResponse.ResponseInfo() {
            @Override public int statusCode() { return 200; }
            @Override public HttpHeaders headers() { return HttpHeaders.of(Map.of(), (a, b) -> true); }
            @Override public HttpClient.Version version() { return HttpClient.Version.HTTP_1_1; }
        });
        subscriber.onSubscribe(new Flow.Subscription() {
            @Override public void request(long n) { }
            @Override public void cancel() { }
        });
        subscriber.onNext(List.of(ByteBuffer.wrap(bytes)));
        subscriber.onComplete();
        return subscriber.getBody().toCompletableFuture().join();
    }

    @Test
    void loadHistData_aggregatesTradesIntoOhlcvAndSaves() throws Exception {
        LocalDate day = latestTradingDay();
        byte[] capture = PcapTestData.pcap(
                PcapTestData.udpPacket(
                        PcapTestData.tradeReport(100L, "AAPL", 10, 172.50),
                        PcapTestData.tradeReport(200L, "AAPL", 20, 174.00),
                        PcapTestData.tradeReport(300L, "AAPL", 30, 171.00),
                        PcapTestData.tradeReport(400L, "AAPL", 40, 173.25),
                        PcapTestData.tradeReport(250L, "MSFT", 5, 410.00)));
        stubHttp(gzip(capture));
        when(dailyPriceRepository.existsByTradeDate(day)).thenReturn(false);

        Map<String, Object> result = service.loadHistData(1);

        assertEquals(1, result.get("processed"));
        assertEquals(0, result.get("errors"));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<DailyPrice>> captor = ArgumentCaptor.forClass(List.class);
        verify(dailyPriceRepository).saveAll(captor.capture());
        List<DailyPrice> saved = captor.getValue();
        assertEquals(2, saved.size());

        DailyPrice aapl = saved.stream().filter(p -> p.getTicker().equals("AAPL")).findFirst().orElseThrow();
        assertEquals(day, aapl.getTradeDate());
        assertEquals(172.50, aapl.getOpenPrice());   // earliest timestamp
        assertEquals(174.00, aapl.getHighPrice());   // max price
        assertEquals(171.00, aapl.getLowPrice());    // min price
        assertEquals(173.25, aapl.getClosePrice());  // latest timestamp
        assertEquals(100L, aapl.getVolume());        // 10+20+30+40

        DailyPrice msft = saved.stream().filter(p -> p.getTicker().equals("MSFT")).findFirst().orElseThrow();
        assertEquals(410.00, msft.getOpenPrice());
        assertEquals(410.00, msft.getClosePrice());
        assertEquals(5L, msft.getVolume());
    }

    @Test
    void loadHistData_skipsDatesAlreadyInDatabase() throws Exception {
        LocalDate day = latestTradingDay();
        when(dailyPriceRepository.existsByTradeDate(day)).thenReturn(true);

        Map<String, Object> result = service.loadHistData(1);

        assertEquals(0, result.get("processed"));
        assertEquals(1, result.get("skipped"));
        verify(dailyPriceRepository, never()).saveAll(any());
        // Already loaded: neither probed nor downloaded.
        verify(httpClient, never()).send(any(), any());
    }

    @Test
    void topsUrl_buildsPublicBucketPathFromDate() {
        assertEquals("https://iex.storage.googleapis.com/data/feeds/20261211/20261211_IEXTP1_TOPS1.6.pcap.gz",
                IexHistService.topsUrl(LocalDate.of(2026, 12, 11)));
    }

    @Test
    void loadHistData_unpublishedDayCountsAsNotAvailable() throws Exception {
        LocalDate day = latestTradingDay();
        // The bucket denies listing, so a missing object answers 403 rather than 404.
        stubHttp(() -> 403, 200, new byte[0]);
        when(dailyPriceRepository.existsByTradeDate(day)).thenReturn(false);

        Map<String, Object> result = service.loadHistData(1);

        assertEquals(0, result.get("processed"));
        assertEquals(1, result.get("notAvailable"));
        assertEquals(0, result.get("errors"));
        // Probed once, never downloaded.
        verify(httpClient, times(1)).send(any(), any());
    }

    @Test
    void loadHistData_onlyProbesTradingDays() throws Exception {
        stubHttp(() -> 403, 200, new byte[0]);
        when(dailyPriceRepository.existsByTradeDate(any())).thenReturn(false);

        Map<String, Object> result = service.loadHistData(5);

        assertEquals(5, result.get("notAvailable"));
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(httpClient, times(5)).send(captor.capture(), any());
        for (HttpRequest request : captor.getAllValues()) {
            String path = request.uri().getPath();
            String key = path.substring(path.lastIndexOf('/') + 1, path.lastIndexOf('/') + 9);
            assertTrue(isTradingDay(LocalDate.parse(key, KEY_FMT)), "probed non-trading day " + key);
        }
    }

    @Test
    void loadHistData_failedProbeCountsAsErrorAndOtherDaysStillLoad() throws Exception {
        // The first day probed (the newest) gets a transient 503; the next one is published.
        AtomicInteger probes = new AtomicInteger();
        stubHttp(() -> probes.incrementAndGet() == 1 ? 503 : 200, 200,
                gzip(PcapTestData.pcap(PcapTestData.udpPacket(PcapTestData.tradeReport(100L, "AAPL", 10, 172.50)))));
        when(dailyPriceRepository.existsByTradeDate(any())).thenReturn(false);

        Map<String, Object> result = service.loadHistData(2);

        assertEquals(1, result.get("errors"));
        assertEquals(1, result.get("processed"));
        verify(dailyPriceRepository, times(1)).saveAll(any());
    }

    @Test
    void loadHistData_failedDownloadCountsAsError() throws Exception {
        LocalDate day = latestTradingDay();
        // Published at probe time but the GET is refused: an error, not a parse of the error body.
        stubHttp(() -> 200, 403, new byte[0]);
        when(dailyPriceRepository.existsByTradeDate(day)).thenReturn(false);

        Map<String, Object> result = service.loadHistData(1);

        assertEquals(0, result.get("processed"));
        assertEquals(1, result.get("errors"));
        verify(dailyPriceRepository, never()).saveAll(any());
    }

    @Test
    void loadHistData_corruptDownloadCountsAsErrorAndContinues() throws Exception {
        LocalDate day = latestTradingDay();
        // Not gzip data: parseGzip fails, the day is recorded as an error, no save happens.
        stubHttp(new byte[]{1, 2, 3, 4});
        when(dailyPriceRepository.existsByTradeDate(day)).thenReturn(false);

        Map<String, Object> result = service.loadHistData(1);

        assertEquals(0, result.get("processed"));
        assertEquals(1, result.get("errors"));
        verify(dailyPriceRepository, never()).saveAll(any());
    }
}
