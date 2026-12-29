package com.binancetracker.service;

import com.binancetracker.dto.AveragePriceResponse;
import com.binancetracker.dto.PriceResponse;
import com.binancetracker.dto.PriceResponsePaged;
import com.binancetracker.dto.TrendResponse;

import java.time.Instant;

public interface PriceService {

    public void save(String symbol);

    public PriceResponse getLatestPrice(String symbol);

    public AveragePriceResponse getAveragePrice(String symbol, Instant from, Instant to);

    public PriceResponsePaged getAll(String symbol, Instant from, Instant to, int page, int size);

    public TrendResponse getTrend(String symbol, Instant from, Instant to);
}
