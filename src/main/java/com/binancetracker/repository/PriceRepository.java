package com.binancetracker.repository;


import com.binancetracker.dto.PriceResponsePaged;
import com.binancetracker.model.Price;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

@Repository
public interface PriceRepository extends JpaRepository<Price,Long> {
    boolean existsBySymbolAndCloseTime(String symbol, Long closeTime);

    Optional<Price> findFirstBySymbolOrderByFetchedAtDesc(String symbol);

    @Query("SELECT AVG(p.price) FROM Price p WHERE p.symbol = :symbol AND p.fetchedAt BETWEEN :from AND :to")
    Optional<BigDecimal> findAveragePrice(
            @Param("symbol") String symbol,
            @Param("from") Instant from,
            @Param("to") Instant to);

    Page<Price> findBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(String symbol, Instant from, Instant to, Pageable pageable);

    Optional<Price> findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtAsc(String symbol, Instant from, Instant to);

    Optional<Price> findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(String symbol, Instant from, Instant to);
}
