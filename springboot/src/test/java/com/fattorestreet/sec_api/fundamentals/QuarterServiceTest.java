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
}
