package com.fattorestreet.sec_api.economic;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

import com.fattorestreet.sec_api.config.CacheConfig;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Service
public class FredService {

    private static final String OBSERVATIONS_URL = "https://api.stlouisfed.org/fred/series/observations";

    private final RestClient restClient;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final String apiKey;

    public record FredObservation(LocalDate date, double value) {
    }

    /**
     * Timeouts bound each FRED call, so a hung upstream fails the public {@code /fred-data} request
     * instead of holding its servlet thread indefinitely.
     */
    @Autowired
    public FredService(
            @Value("${fred.api-key}") String apiKey,
            @Value("${fred.http.connect-timeout:5s}") Duration connectTimeout,
            @Value("${fred.http.read-timeout:15s}") Duration readTimeout) {
        this(RestClient.builder().requestFactory(fredRequestFactory(connectTimeout, readTimeout)), apiKey);
    }

    static SimpleClientHttpRequestFactory fredRequestFactory(Duration connectTimeout, Duration readTimeout) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(connectTimeout);
        requestFactory.setReadTimeout(readTimeout);
        return requestFactory;
    }

    /** Takes the builder so tests can bind a {@code MockRestServiceServer} to it before it is built. */
    FredService(RestClient.Builder restClientBuilder, String apiKey) {
        this.restClient = restClientBuilder.build();
        this.apiKey = apiKey;
    }

    /**
     * Fetches a series from FRED, cached in Redis per series and units (TTL {@code fred.cache-ttl},
     * default 24h; see {@link CacheConfig}). An empty series isn't cached, so a transient bad payload
     * doesn't hide the series for a full TTL.
     */
    @Cacheable(
            cacheNames = CacheConfig.FRED_CACHE,
            key = "#seriesId + '|' + #computeYoy",
            unless = "#result.isEmpty()")
    public List<FredObservation> getSeries(String seriesId, boolean computeYoy) {
        UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(OBSERVATIONS_URL)
                .queryParam("series_id", seriesId)
                .queryParam("api_key", apiKey)
                .queryParam("file_type", "json");
        if (computeYoy) {
            builder.queryParam("units", "pc1");
        }
        String body = restClient.get().uri(builder.toUriString()).retrieve().body(String.class);

        return parseObservations(body);
    }

    private List<FredObservation> parseObservations(String body) {
        JsonNode root = objectMapper.readTree(body);
        List<FredObservation> result = new ArrayList<>();
        for (JsonNode observation : root.path("observations")) {
            double value;
            try {
                value = Double.parseDouble(observation.path("value").asString());
            } catch (NumberFormatException e) {
                continue; // FRED marks missing values with "."
            }
            result.add(new FredObservation(LocalDate.parse(observation.path("date").asString()), value));
        }
        result.sort(Comparator.comparing(FredObservation::date));
        return result;
    }
}
