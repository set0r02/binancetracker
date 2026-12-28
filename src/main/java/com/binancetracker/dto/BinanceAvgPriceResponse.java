package com.binancetracker.dto;

import java.math.BigDecimal;

public record BinanceAvgPriceResponse(
        long mins,
        BigDecimal price,
        Long closeTime
) {
}
