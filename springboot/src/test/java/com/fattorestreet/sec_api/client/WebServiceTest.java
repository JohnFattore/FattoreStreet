package com.fattorestreet.sec_api.client;

import java.net.SocketTimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadRequest;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WebServiceTest {

    private static final String FACTS_URL = "https://data.sec.gov/api/xbrl/companyfacts/CIK0000320193.json";

    private MockRestServiceServer server;
    private WebService service;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        service = new WebService(builder, "test@test.com", 3, 0, 0);
    }

    @Test
    void fetchFinancials_sendsSecUserAgent() {
        server.expect(once(), requestTo(FACTS_URL))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("User-Agent", "test@test.com"))
                .andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

        assertEquals("{\"ok\":true}", service.fetchFinancials(320193L));
        server.verify();
    }

    @Test
    void fetchFinancials_retriesTransientTimeoutThenSucceeds() {
        server.expect(once(), requestTo(FACTS_URL))
                .andRespond(withException(new SocketTimeoutException("Read timed out")));
        server.expect(once(), requestTo(FACTS_URL))
                .andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

        String out = service.fetchFinancials(320193L);

        assertEquals("{\"ok\":true}", out);
        server.verify();
    }

    @Test
    void fetchFinancials_doesNotRetryOnBadRequest() {
        server.expect(once(), requestTo(FACTS_URL)).andRespond(withBadRequest());

        assertThrows(HttpClientErrorException.class, () -> service.fetchFinancials(320193L));
        // A second attempt would hit no expectation and fail the call with an AssertionError instead
        server.verify();
    }

    @Test
    void fetchSecTickers_deserializesTheTickerIndex() {
        server.expect(once(), requestTo("https://www.sec.gov/files/company_tickers.json"))
                .andRespond(withSuccess(
                        "{\"0\":{\"cik_str\":\"320193\",\"ticker\":\"AAPL\",\"title\":\"Apple Inc.\"}}",
                        MediaType.APPLICATION_JSON));

        assertEquals("AAPL", service.fetchSecTickers().get(0).get("ticker"));
        server.verify();
    }

    @Test
    void fetchFinancials_retriesOn429() {
        server.expect(once(), requestTo(FACTS_URL))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(once(), requestTo(FACTS_URL))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertEquals("{}", service.fetchFinancials(320193L));
        server.verify();
    }
}
