package com.fattorestreet.sec_api.listing;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fattorestreet.sec_api.client.WebService;
import com.fattorestreet.sec_api.model.Asset;
import com.fattorestreet.sec_api.model.Listing;
import com.fattorestreet.sec_api.repository.ListingRepository;

import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EtfIdentityServiceTest {

    @Mock
    private ListingRepository listingRepository;
    @Mock
    private WebService webService;

    @Test
    void enrichFundListingIdentities_resolvesAndMarksUnresolved() {
        Asset fundAsset = new Asset();
        fundAsset.setIsFund(true);

        Listing spy = new Listing();
        spy.setTicker("SPY");
        spy.setAsset(fundAsset);

        Listing unknown = new Listing();
        unknown.setTicker("ZZZZ");
        unknown.setAsset(fundAsset);

        when(listingRepository.findByAsset_IsFundTrue()).thenReturn(List.of(spy, unknown));
        when(webService.fetchSecMutualFundTickers()).thenReturn("""
                {
                  "0": {
                    "ticker": "SPY",
                    "seriesId": "S000001",
                    "classId": "C000001",
                    "seriesName": "SPDR Series Trust",
                    "className": "SPY Class"
                  }
                }
                """);
        when(listingRepository.save(org.mockito.ArgumentMatchers.any(Listing.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EtfIdentityService service = new EtfIdentityService(listingRepository, webService, new ObjectMapper());
        Map<String, Object> result = service.enrichFundListingIdentities();

        assertEquals(2, result.get("fundListingsTotal"));
        assertEquals(1, result.get("resolved"));
        assertEquals(1, result.get("unresolved"));

        ArgumentCaptor<Listing> listingCaptor = ArgumentCaptor.forClass(Listing.class);
        verify(listingRepository, times(2)).save(listingCaptor.capture());
        List<Listing> savedListings = listingCaptor.getAllValues();

        Listing savedSpy = savedListings.stream().filter(l -> "SPY".equals(l.getTicker())).findFirst().orElseThrow();
        assertEquals("S000001", savedSpy.getSecSeriesId());
        assertEquals("C000001", savedSpy.getSecClassContractId());
        assertEquals("RESOLVED", savedSpy.getSecIdentityStatus());

        Listing savedUnknown = savedListings.stream().filter(l -> "ZZZZ".equals(l.getTicker())).findFirst().orElseThrow();
        assertEquals("UNRESOLVED", savedUnknown.getSecIdentityStatus());
        assertTrue(((List<?>) result.get("unresolvedTickersSample")).contains("ZZZZ"));
    }

    private static final String SPY_INDEX = """
            {
              "0": {
                "ticker": "SPY",
                "seriesId": "S000001",
                "classId": "C000001",
                "seriesName": "SPDR Series Trust",
                "className": "SPY Class"
              }
            }
            """;

    private static Listing fundListing(String ticker) {
        Asset fundAsset = new Asset();
        fundAsset.setIsFund(true);
        Listing listing = new Listing();
        listing.setTicker(ticker);
        listing.setAsset(fundAsset);
        return listing;
    }

    @Test
    void enrichFundListingIdentities_unchangedIdentity_isNotSavedAgain() {
        Listing spy = fundListing("SPY");
        when(listingRepository.findByAsset_IsFundTrue()).thenReturn(List.of(spy));
        when(webService.fetchSecMutualFundTickers()).thenReturn(SPY_INDEX);

        EtfIdentityService service = new EtfIdentityService(listingRepository, webService, new ObjectMapper());
        Map<String, Object> first = service.enrichFundListingIdentities();
        Map<String, Object> second = service.enrichFundListingIdentities();

        assertEquals(1, first.get("updated"));
        assertEquals(0, second.get("updated"));
        assertEquals(1, second.get("unchanged"));
        assertEquals(1, second.get("resolved"));
        assertEquals("RESOLVED", spy.getSecIdentityStatus());
        // Saved once, by the first run only: an unchanged identity writes no row (and no audit row).
        verify(listingRepository, times(1)).save(spy);
    }

    @Test
    void enrichFundListingIdentities_changedIdentity_isUpdatedEvenWhenResolved() {
        Listing spy = fundListing("SPY");
        spy.setSecSeriesId("S999999");
        spy.setSecClassContractId("C999999");
        spy.setSecIdentityStatus("RESOLVED");
        when(listingRepository.findByAsset_IsFundTrue()).thenReturn(List.of(spy));
        when(webService.fetchSecMutualFundTickers()).thenReturn(SPY_INDEX);

        EtfIdentityService service = new EtfIdentityService(listingRepository, webService, new ObjectMapper());
        Map<String, Object> result = service.enrichFundListingIdentities();

        assertEquals(1, result.get("updated"));
        assertEquals("S000001", spy.getSecSeriesId());
        assertEquals("C000001", spy.getSecClassContractId());
        assertEquals("SPDR Series Trust", spy.getSecSeriesName());
        assertEquals("RESOLVED", spy.getSecIdentityStatus());
        verify(listingRepository).save(spy);
    }

    @Test
    void enrichFundListingIdentities_tickerDroppedFromIndex_keepsIdsAndMarksUnresolved() {
        Listing gone = fundListing("GONE");
        gone.setSecSeriesId("S000777");
        gone.setSecClassContractId("C000777");
        gone.setSecClassTicker("GONE");
        gone.setSecSeriesName("Liquidated Fund");
        gone.setSecClassName("ETF Shares");
        gone.setSecIdentityStatus("RESOLVED");
        when(listingRepository.findByAsset_IsFundTrue()).thenReturn(List.of(gone));
        when(webService.fetchSecMutualFundTickers()).thenReturn(SPY_INDEX);

        EtfIdentityService service = new EtfIdentityService(listingRepository, webService, new ObjectMapper());
        Map<String, Object> first = service.enrichFundListingIdentities();
        Map<String, Object> second = service.enrichFundListingIdentities();

        assertEquals(1, first.get("unresolved"));
        assertEquals(1, first.get("updated"));
        assertEquals("UNRESOLVED", gone.getSecIdentityStatus());
        // One missing fetch is not evidence the identity is gone: the stored IDs survive.
        assertEquals("S000777", gone.getSecSeriesId());
        assertEquals("C000777", gone.getSecClassContractId());
        assertEquals("GONE", gone.getSecClassTicker());
        assertEquals("Liquidated Fund", gone.getSecSeriesName());
        assertEquals("ETF Shares", gone.getSecClassName());
        // Already UNRESOLVED on the second run, so nothing is written again.
        assertEquals(0, second.get("updated"));
        assertEquals(1, second.get("unchanged"));
        verify(listingRepository, times(1)).save(gone);
    }

    @Test
    void enrichFundListingIdentities_emptyIndex_throwsAndLeavesListingsAlone() {
        Listing spy = fundListing("SPY");
        spy.setSecSeriesId("S000001");
        spy.setSecIdentityStatus("RESOLVED");
        when(listingRepository.findByAsset_IsFundTrue()).thenReturn(List.of(spy));
        when(webService.fetchSecMutualFundTickers()).thenReturn("{}");

        EtfIdentityService service = new EtfIdentityService(listingRepository, webService, new ObjectMapper());

        assertThrows(IllegalStateException.class, service::enrichFundListingIdentities);
        assertEquals("S000001", spy.getSecSeriesId());
        assertEquals("RESOLVED", spy.getSecIdentityStatus());
        verify(listingRepository, never()).save(any(Listing.class));
    }

    @Test
    void enrichFundListingIdentities_supportsTabularSecMfShape() {
        Asset fundAsset = new Asset();
        fundAsset.setIsFund(true);

        Listing voo = new Listing();
        voo.setTicker("VOO");
        voo.setAsset(fundAsset);

        when(listingRepository.findByAsset_IsFundTrue()).thenReturn(List.of(voo));
        when(webService.fetchSecMutualFundTickers()).thenReturn("""
                {
                  "fields": ["cik", "seriesId", "classId", "symbol", "series_name", "class_name"],
                  "data": [
                    ["0000102909", "S000001", "C000001", "VOO", "Vanguard 500 Index Fund", "ETF Shares"]
                  ]
                }
                """);
        when(listingRepository.save(org.mockito.ArgumentMatchers.any(Listing.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EtfIdentityService service = new EtfIdentityService(listingRepository, webService, new ObjectMapper());
        Map<String, Object> result = service.enrichFundListingIdentities();

        assertEquals(1, result.get("fundListingsTotal"));
        assertEquals(1, result.get("resolved"));
        assertEquals(0, result.get("unresolved"));

        ArgumentCaptor<Listing> listingCaptor = ArgumentCaptor.forClass(Listing.class);
        verify(listingRepository, times(1)).save(listingCaptor.capture());
        Listing saved = listingCaptor.getValue();
        assertEquals("S000001", saved.getSecSeriesId());
        assertEquals("C000001", saved.getSecClassContractId());
        assertEquals("RESOLVED", saved.getSecIdentityStatus());
    }

    @Test
    void enrichFundListingIdentities_supportsFieldsDataObjectRows() {
        Asset fundAsset = new Asset();
        fundAsset.setIsFund(true);

        Listing voo = new Listing();
        voo.setTicker("VOO");
        voo.setAsset(fundAsset);

        when(listingRepository.findByAsset_IsFundTrue()).thenReturn(List.of(voo));
        when(webService.fetchSecMutualFundTickers()).thenReturn("""
                {
                  "fields": ["cik", "class_ticker", "series_name", "class_name"],
                  "data": [
                    {
                      "cik": "0000102909",
                      "class_ticker": "VOO",
                      "series_name": "Vanguard 500 Index Fund",
                      "class_name": "ETF Shares"
                    }
                  ]
                }
                """);
        when(listingRepository.save(org.mockito.ArgumentMatchers.any(Listing.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        EtfIdentityService service = new EtfIdentityService(listingRepository, webService, new ObjectMapper());
        Map<String, Object> result = service.enrichFundListingIdentities();

        assertEquals(1, result.get("fundListingsTotal"));
        assertEquals(1, result.get("resolved"));
        assertEquals(0, result.get("unresolved"));

        ArgumentCaptor<Listing> listingCaptor = ArgumentCaptor.forClass(Listing.class);
        verify(listingRepository, times(1)).save(listingCaptor.capture());
        Listing saved = listingCaptor.getValue();
        assertEquals("RESOLVED", saved.getSecIdentityStatus());
    }
}
