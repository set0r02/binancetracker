package com.binancetracker.service;

import com.binancetracker.dto.AveragePriceResponse;
import com.binancetracker.dto.PriceResponse;

import java.time.Instant;

public interface PriceService {
    public PriceResponse getLatestPrice(String symbol);

    public AveragePriceResponse getAveragePrice(String symbol, Instant from, Instant to);
}
