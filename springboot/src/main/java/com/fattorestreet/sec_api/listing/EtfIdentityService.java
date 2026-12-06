package com.fattorestreet.sec_api.listing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.fattorestreet.sec_api.client.WebService;
import com.fattorestreet.sec_api.model.Listing;
import com.fattorestreet.sec_api.repository.ListingRepository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class EtfIdentityService {

    private static final String STATUS_RESOLVED = "RESOLVED";
    private static final String STATUS_UNRESOLVED = "UNRESOLVED";

    private final ListingRepository listingRepository;
    private final WebService webService;
    private final ObjectMapper objectMapper;

    public EtfIdentityService(ListingRepository listingRepository,
                              WebService webService,
                              ObjectMapper objectMapper) {
        this.listingRepository = listingRepository;
        this.webService = webService;
        this.objectMapper = objectMapper;
    }

    /**
     * Reconciles every fund listing's SEC series/class identity with SEC's current mutual fund
     * ticker index ({@code company_tickers_mf.json}). Each run compares and writes only listings
     * whose identity changed: a ticker found in the index gets that index's identity and status
     * {@code RESOLVED}; a ticker missing from it is marked {@code UNRESOLVED} but keeps its stored
     * IDs, so a partial or flaky fetch never wipes an identity the ETF corporate-action matchers
     * depend on. No code path clears a stored ID once set (nor does
     * {@link ListingService#createOrUpdateListing}); a liquidated fund keeps its last IDs with status
     * {@code UNRESOLVED}.
     *
     * @throws IllegalStateException if the index parses to no rows while fund listings exist, so
     *     an SEC outage or a changed payload fails the run instead of marking every fund unresolved
     */
    public Map<String, Object> enrichFundListingIdentities() {
        List<Listing> fundListings = listingRepository.findByAsset_IsFundTrue();
        String rawJson = webService.fetchSecMutualFundTickers();
        Map<String, EtfIdentity> identityByTicker = parseIdentityMap(rawJson);
        if (identityByTicker.isEmpty() && !fundListings.isEmpty()) {
            throw new IllegalStateException("SEC mutual fund ticker index returned no rows; leaving all "
                    + fundListings.size() + " fund identities unchanged");
        }

        int updated = 0;
        int unchanged = 0;
        int resolved = 0;
        int unresolved = 0;
        int blankTicker = 0;
        List<String> unresolvedTickers = new ArrayList<>();

        for (Listing listing : fundListings) {
            String ticker = listing.getTicker();
            if (ticker == null || ticker.isBlank()) {
                blankTicker++;
                continue;
            }

            EtfIdentity identity = identityByTicker.get(ticker.toUpperCase(Locale.US));
            if (identity == null) {
                unresolved++;
                if (unresolvedTickers.size() < 100) {
                    unresolvedTickers.add(ticker);
                }
            } else {
                resolved++;
            }

            if (applyIdentity(listing, identity)) {
                listingRepository.save(listing);
                updated++;
            } else {
                unchanged++;
            }
        }

        return Map.of(
                "fundListingsTotal", fundListings.size(),
                "secMfTickerRows", identityByTicker.size(),
                "updated", updated,
                "unchanged", unchanged,
                "resolved", resolved,
                "unresolved", unresolved,
                "blankTicker", blankTicker,
                "unresolvedTickersSample", unresolvedTickers
        );
    }

    /**
     * Sets the listing's identity to {@code identity}. When {@code identity} is null the ticker was
     * missing from this fetch, so only the status flips to {@code UNRESOLVED} and the stored IDs
     * are kept: one missing row is not evidence the fund's identity is gone.
     *
     * @return whether any field changed, i.e. whether the listing needs saving
     */
    private static boolean applyIdentity(Listing listing, EtfIdentity identity) {
        if (identity == null) {
            if (STATUS_UNRESOLVED.equals(listing.getSecIdentityStatus())) {
                return false;
            }
            listing.setSecIdentityStatus(STATUS_UNRESOLVED);
            return true;
        }

        boolean changed = !Objects.equals(listing.getSecSeriesId(), identity.seriesId())
                || !Objects.equals(listing.getSecClassContractId(), identity.classContractId())
                || !Objects.equals(listing.getSecClassTicker(), identity.classTicker())
                || !Objects.equals(listing.getSecSeriesName(), identity.seriesName())
                || !Objects.equals(listing.getSecClassName(), identity.className())
                || !STATUS_RESOLVED.equals(listing.getSecIdentityStatus());
        if (changed) {
            listing.setSecSeriesId(identity.seriesId());
            listing.setSecClassContractId(identity.classContractId());
            listing.setSecClassTicker(identity.classTicker());
            listing.setSecSeriesName(identity.seriesName());
            listing.setSecClassName(identity.className());
            listing.setSecIdentityStatus(STATUS_RESOLVED);
        }
        return changed;
    }

    private Map<String, EtfIdentity> parseIdentityMap(String rawJson) {
        Map<String, EtfIdentity> identityByTicker = new HashMap<>();
        if (rawJson == null || rawJson.isBlank()) {
            return identityByTicker;
        }
        try {
            JsonNode root = objectMapper.readTree(rawJson);
            for (JsonNode row : extractSecMutualFundRows(root)) {
                String ticker = firstText(row, "ticker", "symbol", "class_ticker", "classTicker");
                if (ticker == null || ticker.isBlank()) {
                    continue;
                }
                String normalizedTicker = ticker.toUpperCase(Locale.US);
                EtfIdentity identity = new EtfIdentity(
                        firstText(row, "seriesId", "series_id", "series"),
                        firstText(row, "classId", "class_id", "classContractId", "class_contract_id"),
                        firstText(row, "class_ticker", "classTicker", "ticker", "symbol"),
                        firstText(row, "seriesName", "series_name", "series_title"),
                        firstText(row, "className", "class_name", "class_title")
                );
                identityByTicker.put(normalizedTicker, identity);
            }
        } catch (Exception ignored) {
            // Return empty map and let unresolved status handle downstream behavior safely.
        }
        return identityByTicker;
    }

    private List<JsonNode> extractSecMutualFundRows(JsonNode root) {
        List<JsonNode> rows = new ArrayList<>();
        if (root == null) {
            return rows;
        }
        if (root.isArray()) {
            root.forEach(rows::add);
            return rows;
        }
        if (!root.isObject()) {
            return rows;
        }

        JsonNode fieldsNode = root.get("fields");
        JsonNode dataNode = root.get("data");
        if (fieldsNode != null && fieldsNode.isArray() && dataNode != null && dataNode.isArray()) {
            List<String> fields = new ArrayList<>();
            for (JsonNode fieldNode : fieldsNode) {
                String field = fieldNode.asString(null);
                fields.add(field == null ? "" : field);
            }
            for (JsonNode dataRow : dataNode) {
                if (dataRow.isObject()) {
                    rows.add(dataRow);
                    continue;
                }
                if (!dataRow.isArray()) {
                    continue;
                }
                tools.jackson.databind.node.ObjectNode mappedRow = objectMapper.createObjectNode();
                int max = Math.min(fields.size(), dataRow.size());
                for (int i = 0; i < max; i++) {
                    String fieldName = fields.get(i);
                    if (fieldName == null || fieldName.isBlank()) {
                        continue;
                    }
                    mappedRow.set(fieldName, dataRow.get(i));
                }
                rows.add(mappedRow);
            }
            return rows;
        }

        root.properties().forEach(entry -> rows.add(entry.getValue()));
        return rows;
    }

    private String firstText(JsonNode node, String... keys) {
        for (String key : keys) {
            JsonNode value = node.get(key);
            if (value == null || value.isNull()) {
                continue;
            }
            String text = value.asString();
            if (text != null && !text.isBlank()) {
                return text.trim();
            }
        }
        return null;
    }

    private record EtfIdentity(
            String seriesId,
            String classContractId,
            String classTicker,
            String seriesName,
            String className) {
    }
}
