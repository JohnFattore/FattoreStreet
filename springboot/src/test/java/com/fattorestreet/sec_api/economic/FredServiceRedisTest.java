package com.fattorestreet.sec_api.economic;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.fattorestreet.sec_api.config.CacheConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Runs the FRED cache against real Redis through Boot's auto-configured {@code RedisCacheManager},
 * covering what the in-memory {@link FredServiceCachingTest} can't: the JSON value serializer, the
 * key prefix and the TTL as stored. Skipped when no Docker daemon is available; CI runners have one.
 */
@SpringBootTest(
        classes = FredServiceRedisTest.Config.class,
        properties = {"spring.cache.type=redis", "spring.cache.redis.key-prefix=springboot::"})
@Testcontainers(disabledWithoutDocker = true)
class FredServiceRedisTest {

    // Read from the production compose file rather than pinned here, so a Dependabot bump of
    // prod Redis moves this test too. Resolved from surefire's basedir (the springboot/ module),
    // not the working directory, which the pom sets to target/.
    private static final Path PROD_COMPOSE = Path.of(System.getProperty("basedir", ""))
            .resolve("../deploy/docker-compose.infra.yml")
            .normalize();

    @Container
    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>(prodRedisImage()).withExposedPorts(6379);

    static String prodRedisImage() {
        try {
            Matcher m = Pattern.compile("(?m)^\\s*image:\\s*(redis:\\S+)\\s*$").matcher(Files.readString(PROD_COMPOSE));
            if (!m.find()) {
                throw new IllegalStateException("no redis image line in " + PROD_COMPOSE.toAbsolutePath());
            }
            return m.group(1);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + PROD_COMPOSE.toAbsolutePath(), e);
        }
    }

    private static final String PAYLOAD = """
            {"observations": [{"date": "2024-01-01", "value": "3.7"}, {"date": "2024-02-01", "value": "3.9"}]}
            """;

    @Configuration
    @ImportAutoConfiguration({DataRedisAutoConfiguration.class, CacheAutoConfiguration.class})
    @Import(CacheConfig.class)
    static class Config {
        @Bean
        RestClient.Builder fredRestClientBuilder() {
            return RestClient.builder();
        }

        @Bean
        MockRestServiceServer fredServer(RestClient.Builder fredRestClientBuilder) {
            return MockRestServiceServer.bindTo(fredRestClientBuilder).build();
        }

        // Depends on the server so it is bound to the builder before the client is built
        @Bean
        FredService fredService(RestClient.Builder fredRestClientBuilder, MockRestServiceServer fredServer) {
            return new FredService(fredRestClientBuilder, "test-key");
        }
    }

    @Autowired
    private FredService fredService;

    @Autowired
    private MockRestServiceServer server;

    @Autowired
    private StringRedisTemplate redis;

    @BeforeEach
    void reset() {
        redis.getRequiredConnectionFactory().getConnection().serverCommands().flushAll();
        server.reset();
    }

    @Test
    void getSeries_secondCallIsServedFromRedis() {
        // One expectation: a second request would mean Redis didn't serve the repeat call
        server.expect(once(), queryParam("series_id", "UNRATE"))
                .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));

        List<FredService.FredObservation> first = fredService.getSeries("UNRATE", false);
        List<FredService.FredObservation> second = fredService.getSeries("UNRATE", false);

        server.verify();
        assertEquals(first, second);
        assertEquals(new FredService.FredObservation(LocalDate.of(2024, 1, 1), 3.7), second.getFirst());
    }

    @Test
    void getSeries_storesPrefixedJsonWithTheFredTtl() {
        server.expect(once(), queryParam("series_id", "UNRATE"))
                .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));

        fredService.getSeries("UNRATE", true);

        String key = "springboot::fred::UNRATE|true";
        String stored = redis.opsForValue().get(key);
        assertNotNull(stored, "expected the series under " + key);
        assertTrue(stored.contains("\"2024-01-01\""), stored);

        Long ttlSeconds = redis.getExpire(key);
        assertNotNull(ttlSeconds);
        assertTrue(ttlSeconds > 23 * 3600 && ttlSeconds <= 24 * 3600, "ttl " + ttlSeconds);
    }
}
