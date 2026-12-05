package com.fattorestreet.sec_api.economic;

import java.util.List;
import java.util.concurrent.Callable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.support.AbstractValueAdaptingCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.convert.ConversionService;
import org.springframework.http.MediaType;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.fattorestreet.sec_api.config.CacheConfig;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Exercises {@code @Cacheable} on {@link FredService#getSeries} through the real {@link CacheConfig}
 * proxy, with an in-memory cache standing in for Redis.
 */
class FredServiceCachingTest {

    private static final String PAYLOAD = """
            {"observations": [{"date": "2024-01-01", "value": "3.7"}]}
            """;

    /**
     * FRED HTTP beans shared by both contexts. The server is bound to the builder before
     * {@link FredService} builds its client from it, which the parameter dependency guarantees.
     */
    @Configuration
    static class HttpConfig {
        @Bean
        RestClient.Builder fredRestClientBuilder() {
            return RestClient.builder();
        }

        @Bean
        MockRestServiceServer fredServer(RestClient.Builder fredRestClientBuilder) {
            return MockRestServiceServer.bindTo(fredRestClientBuilder).build();
        }

        @Bean
        FredService fredService(RestClient.Builder fredRestClientBuilder, MockRestServiceServer fredServer) {
            return new FredService(fredRestClientBuilder, "test-key");
        }
    }

    /** Boot's converters, so {@link CacheConfig} can bind {@code fred.cache-ttl} to a Duration. */
    @Configuration
    @Import({CacheConfig.class, HttpConfig.class})
    static class BaseConfig {
        @Bean
        static ConversionService conversionService() {
            return ApplicationConversionService.getSharedInstance();
        }
    }

    @Nested
    @SpringJUnitConfig(WorkingCache.Config.class)
    class WorkingCache {

        @Configuration
        @Import(BaseConfig.class)
        static class Config {
            @Bean
            CacheManager cacheManager() {
                return new ConcurrentMapCacheManager(CacheConfig.FRED_CACHE);
            }
        }

        @Autowired
        private FredService fredService;

        @Autowired
        private MockRestServiceServer server;

        @Autowired
        private CacheManager cacheManager;

        @BeforeEach
        void reset() {
            cacheManager.getCache(CacheConfig.FRED_CACHE).clear();
            server.reset();
        }

        @Test
        void getSeries_cachesResultsPerSeriesAndUnits() {
            // Expectations are ordered and each allows one request, so a cache miss on the
            // repeated UNRATE call would hit the pc1 expectation and fail
            server.expect(once(), requestTo(not(containsString("units="))))
                    .andExpect(queryParam("series_id", "UNRATE"))
                    .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));
            server.expect(once(), queryParam("units", "pc1"))
                    .andExpect(queryParam("series_id", "UNRATE"))
                    .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));
            server.expect(once(), queryParam("series_id", "CPIAUCSL"))
                    .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));

            fredService.getSeries("UNRATE", false);
            fredService.getSeries("UNRATE", false);
            fredService.getSeries("UNRATE", true);
            fredService.getSeries("CPIAUCSL", false);

            server.verify();
        }

        @Test
        void getSeries_doesNotCacheAnEmptySeries() {
            server.expect(times(2), queryParam("series_id", "EMPTY"))
                    .andRespond(withSuccess("{\"observations\": []}", MediaType.APPLICATION_JSON));

            fredService.getSeries("EMPTY", false);
            fredService.getSeries("EMPTY", false);

            // Nothing stored, so the second call retries FRED rather than serving [] for a full TTL
            server.verify();
            assertNull(cacheManager.getCache(CacheConfig.FRED_CACHE).get("EMPTY|false"));
        }

        @Test
        void getSeries_storesUnderSeriesAndUnitsKey() {
            server.expect(once(), queryParam("series_id", "UNRATE"))
                    .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));

            List<FredService.FredObservation> result = fredService.getSeries("UNRATE", true);

            assertEquals(result, cacheManager.getCache(CacheConfig.FRED_CACHE).get("UNRATE|true").get());
        }
    }

    @Nested
    @SpringJUnitConfig(UnreachableCache.Config.class)
    class UnreachableCache {

        @Configuration
        @Import(BaseConfig.class)
        static class Config {
            @Bean
            CacheManager cacheManager() {
                SimpleCacheManager manager = new SimpleCacheManager();
                manager.setCaches(List.of(new FailingCache(CacheConfig.FRED_CACHE)));
                return manager;
            }
        }

        @Autowired
        private FredService fredService;

        @Autowired
        private MockRestServiceServer server;

        @Test
        void getSeries_fallsThroughToFredWhenTheCacheThrows() {
            server.expect(times(2), queryParam("series_id", "UNRATE"))
                    .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));

            List<FredService.FredObservation> first = fredService.getSeries("UNRATE", false);
            fredService.getSeries("UNRATE", false);

            assertEquals(1, first.size());
            // Nothing could be cached, so each call reaches FRED instead of failing
            server.verify();
        }
    }

    /** A cache whose every operation fails the way a down Redis connection does. */
    static final class FailingCache extends AbstractValueAdaptingCache {

        private final String name;

        FailingCache(String name) {
            super(false);
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Object getNativeCache() {
            return this;
        }

        @Override
        protected Object lookup(Object key) {
            throw new IllegalStateException("redis down");
        }

        @Override
        public <T> T get(Object key, Callable<T> valueLoader) {
            throw new IllegalStateException("redis down");
        }

        @Override
        public void put(Object key, Object value) {
            throw new IllegalStateException("redis down");
        }

        @Override
        public void evict(Object key) {
            throw new IllegalStateException("redis down");
        }

        @Override
        public void clear() {
            throw new IllegalStateException("redis down");
        }
    }
}
