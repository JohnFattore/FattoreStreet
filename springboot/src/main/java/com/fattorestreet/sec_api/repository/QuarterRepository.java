package com.fattorestreet.sec_api.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import com.fattorestreet.sec_api.model.Asset;
import com.fattorestreet.sec_api.model.Quarter;

public interface QuarterRepository extends JpaRepository<Quarter, Long> {
    List<Quarter> findByAsset(Asset asset);

    List<Quarter> findByYearAndQuarter(Integer year, Integer quarter);
}
