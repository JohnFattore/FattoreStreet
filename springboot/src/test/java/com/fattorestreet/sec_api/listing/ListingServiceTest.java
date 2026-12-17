package com.fattorestreet.sec_api.listing;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fattorestreet.sec_api.model.Asset;
import com.fattorestreet.sec_api.model.Listing;
import com.fattorestreet.sec_api.repository.ListingRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ListingServiceTest {

    @Mock
    private ListingRepository listingRepository;

    @InjectMocks
    private ListingService listingService;

    @Test
    void createOrUpdateListing_existingTicker_updatesExisting() {
        Listing existing = new Listing();
        existing.setId(1L);
        existing.setTicker("AAPL");
        existing.setTitle("Apple Inc");

        Listing incoming = new Listing();
        incoming.setTicker("AAPL");
        incoming.setTitle("Apple Inc.");
        incoming.setAsset(new Asset());

        when(listingRepository.findByTicker("AAPL")).thenReturn(Optional.of(existing));
        when(listingRepository.save(any(Listing.class))).thenAnswer(inv -> inv.getArgument(0));

        Listing result = listingService.createOrUpdateListing(incoming);

        assertEquals(1L, result.getId());
        verify(listingRepository).save(existing);
    }

    @Test
    void createOrUpdateListing_identityLessUpdate_keepsExistingSecIdentity() {
        Listing existing = new Listing();
        existing.setId(2L);
        existing.setTicker("SPY");
        existing.setTitle("SPDR S&P 500 ETF Trust");
        existing.setSecSeriesId("S000004310");
        existing.setSecClassContractId("C000012021");
        existing.setSecClassTicker("SPY");
        existing.setSecSeriesName("SPDR S&P 500 ETF TRUST");
        existing.setSecClassName("SPDR S&P 500 ETF TRUST");
        existing.setSecIdentityStatus("resolved");

        Listing incoming = new Listing();
        incoming.setTicker("SPY");
        incoming.setTitle("SPDR S&P 500 ETF TRUST");
        Asset asset = new Asset();
        incoming.setAsset(asset);

        when(listingRepository.findByTicker("SPY")).thenReturn(Optional.of(existing));
        when(listingRepository.save(any(Listing.class))).thenAnswer(inv -> inv.getArgument(0));

        Listing result = listingService.createOrUpdateListing(incoming);

        assertEquals("SPDR S&P 500 ETF TRUST", result.getTitle());
        assertSame(asset, result.getAsset());
        assertEquals("S000004310", result.getSecSeriesId());
        assertEquals("C000012021", result.getSecClassContractId());
        assertEquals("SPY", result.getSecClassTicker());
        assertEquals("SPDR S&P 500 ETF TRUST", result.getSecSeriesName());
        assertEquals("SPDR S&P 500 ETF TRUST", result.getSecClassName());
        assertEquals("resolved", result.getSecIdentityStatus());
    }

    @Test
    void createOrUpdateListing_incomingSecIdentity_overwritesExisting() {
        Listing existing = new Listing();
        existing.setTicker("QQQ");
        existing.setSecSeriesId("S000000001");
        existing.setSecIdentityStatus("unresolved");

        Listing incoming = new Listing();
        incoming.setTicker("QQQ");
        incoming.setTitle("Invesco QQQ Trust");
        incoming.setSecSeriesId("S000002222");
        incoming.setSecIdentityStatus("resolved");

        when(listingRepository.findByTicker("QQQ")).thenReturn(Optional.of(existing));
        when(listingRepository.save(any(Listing.class))).thenAnswer(inv -> inv.getArgument(0));

        Listing result = listingService.createOrUpdateListing(incoming);

        assertEquals("S000002222", result.getSecSeriesId());
        assertEquals("resolved", result.getSecIdentityStatus());
    }

    @Test
    void createOrUpdateListing_newTicker_creates() {
        Listing incoming = new Listing();
        incoming.setTicker("MSFT");
        incoming.setTitle("Microsoft Corporation");
        incoming.setAsset(new Asset());

        when(listingRepository.findByTicker("MSFT")).thenReturn(Optional.empty());
        when(listingRepository.save(any(Listing.class))).thenAnswer(inv -> inv.getArgument(0));

        Listing result = listingService.createOrUpdateListing(incoming);

        assertEquals("MSFT", result.getTicker());
        verify(listingRepository).save(incoming);
    }
}
