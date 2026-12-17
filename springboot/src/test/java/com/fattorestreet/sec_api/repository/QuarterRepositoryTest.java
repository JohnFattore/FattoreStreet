package com.fattorestreet.sec_api.repository;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.test.context.ActiveProfiles;

import com.fattorestreet.sec_api.model.Asset;
import com.fattorestreet.sec_api.model.FieldSource;
import com.fattorestreet.sec_api.model.Quarter;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@ActiveProfiles("test")
class QuarterRepositoryTest {

    @Autowired
    private QuarterRepository repository;
    @Autowired
    private TestEntityManager em;

    @Test
    void fieldSourcesRoundTripThroughTheJsonColumn() {
        Asset asset = new Asset();
        asset.setCik(320193L);
        em.persist(asset);

        Quarter q = new Quarter();
        q.setAsset(asset);
        q.setYear(2024);
        q.setQuarter(4);
        q.setPeriodStart(LocalDate.of(2024, 10, 1));
        q.setPeriodEnd(LocalDate.of(2024, 12, 31));
        q.setRevenues(90L);
        q.putFieldSource("revenues", new FieldSource("Revenues", FieldSource.Method.ANNUAL_MINUS_QUARTERS,
                "0000320193-25-000008"));
        q.setLiabilities(600L);
        q.putFieldSource("liabilities", new FieldSource(null, FieldSource.Method.BALANCE_SHEET_IDENTITY, null));
        em.persist(q);
        em.flush();
        em.clear();

        Quarter loaded = repository.findByAssetAndYearAndQuarter(asset, 2024, 4).orElseThrow();

        assertEquals(new FieldSource("Revenues", FieldSource.Method.ANNUAL_MINUS_QUARTERS, "0000320193-25-000008"),
                loaded.getFieldSource("revenues"));
        assertEquals(new FieldSource(null, FieldSource.Method.BALANCE_SHEET_IDENTITY, null),
                loaded.getFieldSource("liabilities"));
        assertNull(loaded.getFieldSource("assets"));
    }
}
