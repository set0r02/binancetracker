package com.binancetracker.client;

import com.binancetracker.dto.BinanceAvgPriceResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

@Slf4j
@Component
@RequiredArgsConstructor
public class BinanceClient {
    private static final String WEIGHT_HEADER = "X-MBX-USED-WEIGHT-1M";
    private static final Duration DEFAULT_BACKOFF = Duration.ofMinutes(1);

    private final RestClient binanceRestClient;
    private final AtomicReference<Instant> blockedUntil = new AtomicReference<>(Instant.EPOCH);

    public Optional<BinanceAvgPriceResponse> fetchAvgPrice(String symbol) {
        Instant now = Instant.now();
        Instant blockExpiry = blockedUntil.get();
        if (now.isBefore(blockExpiry)) {
            log.warn("Skipping Binance poll for {} due to active rate-limit backoff until {}", symbol, blockExpiry);
            return Optional.empty();
        }

        try {
            ResponseEntity<BinanceAvgPriceResponse> response = binanceRestClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/api/v3/avgPrice")
                            .queryParam("symbol", symbol)
                            .build())
                    .retrieve()
                    .toEntity(BinanceAvgPriceResponse.class);

            String usedWeight = response.getHeaders().getFirst(WEIGHT_HEADER);
            if (usedWeight != null) {
                log.debug("Binance response received for {}. {}={}", symbol, WEIGHT_HEADER, usedWeight);
            }

            return Optional.ofNullable(response.getBody());
        } catch (RestClientResponseException ex) {
            handleHttpError(symbol, ex);
            return Optional.empty();
        } catch (Exception ex) {
            log.error("Failed to fetch avgPrice for {} from Binance: {}", symbol, ex.getMessage());
            return Optional.empty();
        }
    }

    private void handleHttpError(String symbol, RestClientResponseException ex) {
        int status = ex.getStatusCode().value();
        if (status == HttpStatus.TOO_MANY_REQUESTS.value() || status == 418) {
            Duration retryAfter = parseRetryAfter(ex.getResponseHeaders() != null
                    ? ex.getResponseHeaders().getFirst("Retry-After")
                    : null);
            Instant until = Instant.now().plus(retryAfter);
            blockedUntil.set(until);
            log.error("Binance rate limit/ban (HTTP {}) for {}. Backing off until {} ({}s). Body: {}",
                    status, symbol, until, retryAfter.toSeconds(), ex.getResponseBodyAsString());
        } else {
            log.error("Binance returned HTTP {} for {}: {}", status, symbol, ex.getResponseBodyAsString());
        }
    }

    private Duration parseRetryAfter(String header) {
        if (header == null || header.isBlank()) {
            return DEFAULT_BACKOFF;
        }
        try {
            long seconds = Long.parseLong(header.trim());
            return seconds > 0 ? Duration.ofSeconds(seconds) : DEFAULT_BACKOFF;
        } catch (NumberFormatException e) {
            return DEFAULT_BACKOFF;
        }
    }
}
