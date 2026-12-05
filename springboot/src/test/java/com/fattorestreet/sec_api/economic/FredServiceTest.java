package com.fattorestreet.sec_api.economic;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class FredServiceTest {

    private static final String OBSERVATIONS_URL = "https://api.stlouisfed.org/fred/series/observations";

    private static final String PAYLOAD = """
            {"observations": [
              {"realtime_start": "2026-01-01", "realtime_end": "2026-01-01", "date": "2024-02-01", "value": "3.9"},
              {"realtime_start": "2026-01-01", "realtime_end": "2026-01-01", "date": "2024-01-01", "value": "3.7"},
              {"realtime_start": "2026-01-01", "realtime_end": "2026-01-01", "date": "2024-03-01", "value": "."}
            ]}
            """;

    private MockRestServiceServer server;
    private FredService fredService;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        fredService = new FredService(builder, "test-key");
    }

    @Test
    void getSeries_parsesSortsAndDropsMissingValues() {
        server.expect(once(), requestTo(startsWith(OBSERVATIONS_URL)))
                .andExpect(queryParam("series_id", "UNRATE"))
                .andExpect(queryParam("api_key", "test-key"))
                .andExpect(queryParam("file_type", "json"))
                .andExpect(requestTo(not(containsString("units="))))
                .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));

        List<FredService.FredObservation> result = fredService.getSeries("UNRATE", false);

        // FRED's "." missing marker is dropped, remaining observations sorted ascending by date
        assertEquals(2, result.size());
        assertEquals(LocalDate.of(2024, 1, 1), result.get(0).date());
        assertEquals(3.7, result.get(0).value());
        assertEquals(LocalDate.of(2024, 2, 1), result.get(1).date());
        assertEquals(3.9, result.get(1).value());
        server.verify();
    }

    @Test
    void getSeries_computeYoyRequestsPc1Units() {
        server.expect(once(), requestTo(startsWith(OBSERVATIONS_URL)))
                .andExpect(queryParam("series_id", "CPIAUCSL"))
                .andExpect(queryParam("units", "pc1"))
                .andRespond(withSuccess(PAYLOAD, MediaType.APPLICATION_JSON));

        fredService.getSeries("CPIAUCSL", true);

        server.verify();
    }
}
