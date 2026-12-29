package com.binancetracker.controller;

import com.binancetracker.config.properties.BinanceProperties;
import com.binancetracker.dto.AveragePriceResponse;
import com.binancetracker.dto.PriceResponse;
import com.binancetracker.dto.PriceResponsePaged;
import com.binancetracker.dto.TrendResponse;
import com.binancetracker.service.PriceService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.Locale;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/prices")
public class PriceController {

    private final PriceService priceService;
    private final BinanceProperties binanceProperties;

    @GetMapping("/latest")
    public ResponseEntity<PriceResponse> getLatestPrice(
            @RequestParam(required = false) String symbol
    ) {
        return ResponseEntity.status(HttpStatus.OK).body(priceService.getLatestPrice(resolveSymbol(symbol)));
    }

    @GetMapping("/average")
    public ResponseEntity<AveragePriceResponse> getAveragePrice(
            @RequestParam(required = false) String symbol,
            @RequestParam Instant from,
            @RequestParam Instant to
    ) {
        return ResponseEntity.status(HttpStatus.OK).body(priceService.getAveragePrice(resolveSymbol(symbol), from, to));
    }

    @GetMapping
    public ResponseEntity<PriceResponsePaged> getAll(
            @RequestParam(required = false) String symbol,
            @RequestParam Instant from,
            @RequestParam Instant to,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ResponseEntity.status(HttpStatus.OK).body(priceService.getAll(resolveSymbol(symbol), from, to, page, size));
    }

    @GetMapping("/trend")
    public ResponseEntity<TrendResponse> getTrend(
            @RequestParam(required = false) String symbol,
            @RequestParam Instant from,
            @RequestParam Instant to
    ){
        return ResponseEntity.status(HttpStatus.OK).body(priceService.getTrend(resolveSymbol(symbol), from, to));
    }

    private String resolveSymbol(String symbol) {
        return (symbol == null || symbol.isBlank()) ? binanceProperties.symbol() : symbol.trim().toUpperCase(Locale.ROOT);
    }

}
