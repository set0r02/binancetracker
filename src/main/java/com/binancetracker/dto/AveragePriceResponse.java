package com.binancetracker.dto;

import java.math.BigDecimal;

public record AveragePriceResponse(
        BigDecimal averagePrice
) {
}
