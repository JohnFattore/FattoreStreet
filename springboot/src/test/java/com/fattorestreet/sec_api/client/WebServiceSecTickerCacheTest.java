package com.fattorestreet.sec_api.client;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class WebServiceSecTickerCacheTest {

    @Test
    void fetchFilingDocument_withTickerScopedCache_dedupesHttpCalls() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(once(), requestTo(
                        "https://www.sec.gov/Archives/edgar/data/320193/000032019320000062/d8k.htm"))
                .andRespond(withSuccess("ok", MediaType.TEXT_HTML));

        WebService webService = new WebService(builder, "test@example.com", 1, 0, 0);

        Long cik = 320193L;
        String accession = "0000320193-20-000062";
        String doc = "d8k.htm";

        webService.beginSecTickerScopedCache();
        try {
            webService.fetchFilingDocument(cik, accession, doc);
            // Served from the ticker cache; a second HTTP call would find no expectation and fail
            webService.fetchFilingDocument(cik, accession, doc);
        } finally {
            webService.endSecTickerScopedCache();
        }

        server.verify();
    }
}
