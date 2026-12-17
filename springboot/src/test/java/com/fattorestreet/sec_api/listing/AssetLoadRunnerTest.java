package com.fattorestreet.sec_api.listing;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ConfigurableApplicationContext;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssetLoadRunnerTest {

    private static final Map<String, Object> ENRICHMENT = Map.of(
            "fundListingsTotal", 3,
            "resolved", 3,
            "unresolved", 0,
            "updated", 2,
            "unchanged", 1,
            "blankTicker", 0,
            "secMfTickerRows", 3,
            "unresolvedTickersSample", List.of());

    @Mock
    private SecTickerLoadService secTickerLoadService;

    @Mock
    private EtfIdentityService etfIdentityService;

    @Mock
    private ConfigurableApplicationContext context;

    private AssetLoadRunner runner;

    @BeforeEach
    void setUp() {
        runner = new AssetLoadRunner(secTickerLoadService, etfIdentityService, context);
    }

    @Test
    void returnsZeroWhenTickersLoadAndEnrichmentSucceeds() {
        when(secTickerLoadService.load())
                .thenReturn(new SecTickerLoadService.SecTickerLoadResult(9000, 3000));
        when(etfIdentityService.enrichFundListingIdentities()).thenReturn(ENRICHMENT);

        assertEquals(0, runner.runLoad());
        verify(etfIdentityService).enrichFundListingIdentities();
    }

    @Test
    void returnsOneAndSkipsEnrichmentWhenZeroTickersLoaded() {
        // The missing-SEC_CONTACT_EMAIL failure mode: every SEC request 403s, nothing persists, and
        // without this guard the task would exit 0 and look healthy.
        when(secTickerLoadService.load())
                .thenReturn(new SecTickerLoadService.SecTickerLoadResult(0, 0));

        assertEquals(1, runner.runLoad());
        verify(etfIdentityService, never()).enrichFundListingIdentities();
    }

    @Test
    void returnsOneWhenSecLoadThrows() {
        when(secTickerLoadService.load()).thenThrow(new IllegalStateException("SEC 403"));

        assertEquals(1, runner.runLoad());
        verify(etfIdentityService, never()).enrichFundListingIdentities();
    }

    @Test
    void returnsOneWhenEnrichmentThrows() {
        when(secTickerLoadService.load())
                .thenReturn(new SecTickerLoadService.SecTickerLoadResult(9000, 3000));
        when(etfIdentityService.enrichFundListingIdentities())
                .thenThrow(new RuntimeException("boom"));

        assertEquals(1, runner.runLoad());
    }

    @Test
    void countsFundOnlyLoadAsWorkDone() {
        when(secTickerLoadService.load())
                .thenReturn(new SecTickerLoadService.SecTickerLoadResult(0, 12));
        when(etfIdentityService.enrichFundListingIdentities()).thenReturn(ENRICHMENT);

        assertEquals(0, runner.runLoad());
    }
}
