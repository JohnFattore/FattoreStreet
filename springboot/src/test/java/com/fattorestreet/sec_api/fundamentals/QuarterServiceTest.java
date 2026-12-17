package com.fattorestreet.sec_api.fundamentals;

import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import com.fattorestreet.sec_api.model.Asset;
import com.fattorestreet.sec_api.model.FieldSource;
import com.fattorestreet.sec_api.model.Quarter;
import com.fattorestreet.sec_api.repository.QuarterRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class QuarterServiceTest {

    @Mock
    private QuarterRepository quarterRepository;

    @InjectMocks
    private QuarterService quarterService;

    private Asset buildAsset(Long cik) {
        Asset a = new Asset();
        a.setId(1L);
        a.setCik(cik);
        return a;
    }

    private Quarter buildQuarter(Asset asset, Integer year, Integer qtr,
                                  LocalDate start, LocalDate end, Long revenue) {
        Quarter q = new Quarter();
        q.setAsset(asset);
        q.setYear(year);
        q.setQuarter(qtr);
        q.setPeriodStart(start);
        q.setPeriodEnd(end);
        q.setRevenues(revenue);
        return q;
    }

    @Test
    void batchUpsertQuarters_skipsNullAsset() {
        Quarter withNullAsset = new Quarter();
        withNullAsset.setYear(2024);
        withNullAsset.setQuarter(4);

        Asset asset = buildAsset(320193L);
        Quarter valid = buildQuarter(asset, 2024, 4,
                LocalDate.of(2024, 10, 1), LocalDate.of(2024, 12, 31), 100L);

        when(quarterRepository.findByYearAndQuarter(2024, 4)).thenReturn(Collections.emptyList());

        quarterService.batchUpsertQuarters(2024, 4, List.of(withNullAsset, valid));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Quarter>> captor = ArgumentCaptor.forClass(List.class);
        verify(quarterRepository).saveAll(captor.capture());

        List<Quarter> saved = captor.getValue();
        assertEquals(1, saved.size());
        assertEquals(100L, saved.get(0).getRevenues());
    }

    @Test
    void batchUpsertQuarters_carriesEachFigureSourceWithItsValue() {
        Asset asset = buildAsset(320193L);
        LocalDate start = LocalDate.of(2024, 10, 1);
        LocalDate end = LocalDate.of(2024, 12, 31);

        // Existing row: revenue under the pre-ASC 606 tag, assets reported.
        Quarter existing = buildQuarter(asset, 2024, 4, start, end, 80L);
        existing.setId(7L);
        existing.setAssets(500L);
        existing.putFieldSource("revenues", FieldSource.reported("SalesRevenueNet", "accn-old"));
        existing.putFieldSource("assets", FieldSource.reported("Assets", "accn-old"));

        // Incoming restates revenue under a different tag and says nothing about assets.
        Quarter incoming = buildQuarter(asset, 2024, 4, start, end, 90L);
        incoming.putFieldSource("revenues",
                FieldSource.reported("RevenueFromContractWithCustomerExcludingAssessedTax", "accn-new"));

        when(quarterRepository.findByYearAndQuarter(2024, 4)).thenReturn(List.of(existing));

        quarterService.batchUpsertQuarters(2024, 4, List.of(incoming));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Quarter>> captor = ArgumentCaptor.forClass(List.class);
        verify(quarterRepository).saveAll(captor.capture());
        Quarter saved = captor.getValue().get(0);

        assertEquals(90L, saved.getRevenues());
        assertEquals("RevenueFromContractWithCustomerExcludingAssessedTax",
                saved.getFieldSource("revenues").tag());
        assertEquals("accn-new", saved.getFieldSource("revenues").accn());
        // Untouched figure keeps its own source.
        assertEquals(500L, saved.getAssets());
        assertEquals("accn-old", saved.getFieldSource("assets").accn());
    }

    @Test
    void batchUpsertQuarters_addsSourcesToARowLoadedWithoutThem() {
        Asset asset = buildAsset(320193L);
        LocalDate start = LocalDate.of(2024, 10, 1);
        LocalDate end = LocalDate.of(2024, 12, 31);

        // A row written before provenance was recorded loads with a null column.
        Quarter existing = buildQuarter(asset, 2024, 4, start, end, 80L);
        existing.setId(7L);
        existing.setFieldSources(null);

        Quarter incoming = buildQuarter(asset, 2024, 4, start, end, 90L);
        incoming.putFieldSource("revenues", FieldSource.reported("Revenues", "accn-new"));

        when(quarterRepository.findByYearAndQuarter(2024, 4)).thenReturn(List.of(existing));

        quarterService.batchUpsertQuarters(2024, 4, List.of(incoming));

        assertEquals("Revenues", existing.getFieldSource("revenues").tag());
    }
}
