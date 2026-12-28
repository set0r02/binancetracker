package com.binancetracker.repository;


import com.binancetracker.model.Price;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface PriceRepository extends JpaRepository<Price,Long> {
    boolean existsBySymbolAndCloseTime(String symbol, Long closeTime);

    Optional<Price> findFirstBySymbolOrderByFetchedAtDesc(String symbol);
}
