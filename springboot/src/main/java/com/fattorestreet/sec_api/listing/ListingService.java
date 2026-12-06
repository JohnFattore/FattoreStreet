package com.fattorestreet.sec_api.listing;

import java.util.function.Consumer;

import org.springframework.stereotype.Service;

import com.fattorestreet.sec_api.model.Listing;
import com.fattorestreet.sec_api.repository.ListingRepository;

@Service
public class ListingService {

    private final ListingRepository listingRepository;

    // constructor
    public ListingService(ListingRepository listingRepository) {
        this.listingRepository = listingRepository;
    }

    public Listing saveListing(Listing listing) {
        return listingRepository.save(listing);
    }

    public Listing createOrUpdateListing(Listing listing) {
        return listingRepository.findByTicker(listing.getTicker())
                .map(existing -> {
                    existing.setTitle(listing.getTitle());
                    existing.setAsset(listing.getAsset());
                    // The SEC ticker load sends no fund identity; EtfIdentityService fills it in later.
                    // Copy only the identity fields the caller actually set, so an identity-less update
                    // keeps what enrichment already resolved instead of nulling it. A null here means
                    // "leave it alone", never "clear it": this method cannot remove a stored identity.
                    copyIfPresent(listing.getSecSeriesId(), existing::setSecSeriesId);
                    copyIfPresent(listing.getSecClassContractId(), existing::setSecClassContractId);
                    copyIfPresent(listing.getSecClassTicker(), existing::setSecClassTicker);
                    copyIfPresent(listing.getSecSeriesName(), existing::setSecSeriesName);
                    copyIfPresent(listing.getSecClassName(), existing::setSecClassName);
                    copyIfPresent(listing.getSecIdentityStatus(), existing::setSecIdentityStatus);
                    return listingRepository.save(existing);
                })
                .orElseGet(() -> listingRepository.save(listing));
    }

    private static void copyIfPresent(String value, Consumer<String> setter) {
        if (value != null) {
            setter.accept(value);
        }
    }
}
