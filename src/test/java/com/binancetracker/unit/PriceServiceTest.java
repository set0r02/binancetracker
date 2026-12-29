package com.binancetracker.unit;

import com.binancetracker.client.BinanceClient;
import com.binancetracker.config.properties.BinanceProperties;
import com.binancetracker.dto.AveragePriceResponse;
import com.binancetracker.dto.BinanceAvgPriceResponse;
import com.binancetracker.dto.PriceResponse;
import com.binancetracker.dto.PriceResponsePaged;
import com.binancetracker.dto.TrendResponse;
import com.binancetracker.exception.InvalidRequestException;
import com.binancetracker.exception.ResourceNotFoundException;
import com.binancetracker.model.Price;
import com.binancetracker.repository.PriceRepository;
import com.binancetracker.service.impl.PriceServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PriceServiceTest {

    private static final String SYMBOL = "BNBUSDT";

    @Mock
    private BinanceClient binanceClient;

    @Mock
    private PriceRepository priceRepository;

    private PriceServiceImpl priceService;

    @BeforeEach
    void setUp() {
        BinanceProperties properties = new BinanceProperties(
                "https://api.binance.com",
                SYMBOL,
                Duration.ofSeconds(30),
                Duration.ofSeconds(5),
                Duration.ofSeconds(10),
                true,
                new BigDecimal("0.001")
        );
        priceService = new PriceServiceImpl(binanceClient, priceRepository, properties);
    }

    @Test
    void testSavePrice() {
        BinanceAvgPriceResponse response = new BinanceAvgPriceResponse(
                5L,
                new BigDecimal("612.345678"),
                1700000000000L
        );
        when(binanceClient.fetchAvgPrice(SYMBOL)).thenReturn(Optional.of(response));
        when(priceRepository.existsBySymbolAndCloseTime(SYMBOL, 1700000000000L)).thenReturn(false);

        priceService.save(SYMBOL);

        ArgumentCaptor<Price> captor = ArgumentCaptor.forClass(Price.class);
        verify(priceRepository).save(captor.capture());

        Price saved = captor.getValue();
        assertThat(saved.getSymbol()).isEqualTo(SYMBOL);
        assertThat(saved.getPrice()).isEqualByComparingTo(new BigDecimal("612.34568"));
        assertThat(saved.getPrice().scale()).isEqualTo(5);
        assertThat(saved.getCloseTime()).isEqualTo(1700000000000L);
        assertThat(saved.getFetchedAt()).isNotNull();
    }

    @Test
    void testSaveEmptyResponse() {
        when(binanceClient.fetchAvgPrice(SYMBOL)).thenReturn(Optional.empty());

        priceService.save(SYMBOL);

        verify(priceRepository, never()).save(any());
    }

    @Test
    void testSaveInvalidPrice() {
        List<BinanceAvgPriceResponse> invalidResponses = List.of(
                new BinanceAvgPriceResponse(5L, null, 1700000000000L),
                new BinanceAvgPriceResponse(5L, BigDecimal.ZERO, 1700000000000L),
                new BinanceAvgPriceResponse(5L, new BigDecimal("-10.5"), 1700000000000L),
                new BinanceAvgPriceResponse(5L, new BigDecimal("600.00"), null)
        );

        for (BinanceAvgPriceResponse invalid : invalidResponses) {
            when(binanceClient.fetchAvgPrice(SYMBOL)).thenReturn(Optional.of(invalid));
            priceService.save(SYMBOL);
        }

        verify(priceRepository, never()).save(any());
    }

    @Test
    void testSaveDuplicate() {
        BinanceAvgPriceResponse response = new BinanceAvgPriceResponse(
                5L,
                new BigDecimal("600.12345"),
                1700000000000L
        );
        when(binanceClient.fetchAvgPrice(SYMBOL)).thenReturn(Optional.of(response));
        when(priceRepository.existsBySymbolAndCloseTime(SYMBOL, 1700000000000L)).thenReturn(true);

        priceService.save(SYMBOL);

        verify(priceRepository, never()).save(any());
    }

    @Test
    void testSaveDuplicateDbError() {
        BinanceAvgPriceResponse response = new BinanceAvgPriceResponse(
                5L,
                new BigDecimal("600.12345"),
                1700000000000L
        );
        when(binanceClient.fetchAvgPrice(SYMBOL)).thenReturn(Optional.of(response));
        when(priceRepository.existsBySymbolAndCloseTime(SYMBOL, 1700000000000L)).thenReturn(false);
        when(priceRepository.save(any(Price.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThatCode(() -> priceService.save(SYMBOL)).doesNotThrowAnyException();
    }

    @Test
    void testGetLatestPrice() {
        Instant fetchedAt = Instant.parse("2026-09-15T12:30:00Z");
        Price price = new Price(1L, SYMBOL, new BigDecimal("610.50000"), 1700000000000L, fetchedAt);
        when(priceRepository.findFirstBySymbolOrderByFetchedAtDesc(SYMBOL)).thenReturn(Optional.of(price));

        PriceResponse result = priceService.getLatestPrice(SYMBOL);

        assertThat(result.symbol()).isEqualTo(SYMBOL);
        assertThat(result.price()).isEqualByComparingTo(new BigDecimal("610.50000"));
        assertThat(result.fetchedAt()).isEqualTo(fetchedAt);
    }

    @Test
    void testGetLatestPriceNotFound() {
        when(priceRepository.findFirstBySymbolOrderByFetchedAtDesc(SYMBOL)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> priceService.getLatestPrice(SYMBOL))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining(SYMBOL);
    }

    @Test
    void testGetAveragePrice() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T23:59:59Z");
        when(priceRepository.findAveragePrice(SYMBOL, from, to))
                .thenReturn(Optional.of(new BigDecimal("605.1234567")));

        AveragePriceResponse result = priceService.getAveragePrice(SYMBOL, from, to);

        assertThat(result.averagePrice()).isEqualByComparingTo(new BigDecimal("605.12346"));
        assertThat(result.averagePrice().scale()).isEqualTo(5);
    }

    @Test
    void testGetAveragePriceInvalidRange() {
        Instant from = Instant.parse("2026-09-30T00:00:00Z");
        Instant to = Instant.parse("2026-09-01T00:00:00Z");

        assertThatThrownBy(() -> priceService.getAveragePrice(SYMBOL, from, to))
                .isInstanceOf(InvalidRequestException.class);
        verify(priceRepository, never()).findAveragePrice(any(), any(), any());
    }

    @Test
    void testGetAveragePriceNotFound() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T00:00:00Z");
        when(priceRepository.findAveragePrice(SYMBOL, from, to)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> priceService.getAveragePrice(SYMBOL, from, to))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void testGetAllPrices() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T00:00:00Z");
        Instant t1 = Instant.parse("2026-09-10T10:00:00Z");
        Instant t2 = Instant.parse("2026-09-10T09:00:00Z");

        List<Price> prices = List.of(
                new Price(2L, SYMBOL, new BigDecimal("615.00000"), 2000L, t1),
                new Price(1L, SYMBOL, new BigDecimal("610.00000"), 1000L, t2)
        );
        Page<Price> page = new PageImpl<>(prices, PageRequest.of(0, 2), 5);

        when(priceRepository.findBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(
                SYMBOL, from, to, PageRequest.of(0, 2)))
                .thenReturn(page);

        PriceResponsePaged result = priceService.getAll(SYMBOL, from, to, 0, 2);

        assertThat(result.items()).hasSize(2);
        assertThat(result.items().get(0).price()).isEqualByComparingTo(new BigDecimal("615.00000"));
        assertThat(result.items().get(1).price()).isEqualByComparingTo(new BigDecimal("610.00000"));
        assertThat(result.page()).isEqualTo(0);
        assertThat(result.size()).isEqualTo(2);
        assertThat(result.totalElements()).isEqualTo(5);
        assertThat(result.hasNext()).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "-1, 20",
            "0, 0",
            "0, -5",
            "0, 101"
    })
    void testGetAllInvalidPagination(int page, int size) {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T00:00:00Z");

        assertThatThrownBy(() -> priceService.getAll(SYMBOL, from, to, page, size))
                .isInstanceOf(InvalidRequestException.class);
        verify(priceRepository, never()).findBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(any(), any(), any(), any());
    }

    @Test
    void testGetAllInvalidRange() {
        Instant from = Instant.parse("2026-09-30T00:00:00Z");
        Instant to = Instant.parse("2026-09-01T00:00:00Z");

        assertThatThrownBy(() -> priceService.getAll(SYMBOL, from, to, 0, 20))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void testGetTrendUpward() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T23:59:59Z");

        Price first = new Price(1L, SYMBOL, new BigDecimal("600.00000"), 1000L, from);
        Price last = new Price(2L, SYMBOL, new BigDecimal("610.00000"), 2000L, to);

        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtAsc(SYMBOL, from, to))
                .thenReturn(Optional.of(first));
        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(SYMBOL, from, to))
                .thenReturn(Optional.of(last));

        TrendResponse result = priceService.getTrend(SYMBOL, from, to);

        assertThat(result.symbol()).isEqualTo(SYMBOL);
        assertThat(result.startDate()).isEqualTo(LocalDate.of(2026, 9, 1));
        assertThat(result.endDate()).isEqualTo(LocalDate.of(2026, 9, 30));
        assertThat(result.trend()).isEqualTo("UPWARD");
    }

    @Test
    void testGetTrendDownward() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T23:59:59Z");

        Price first = new Price(1L, SYMBOL, new BigDecimal("600.00000"), 1000L, from);
        Price last = new Price(2L, SYMBOL, new BigDecimal("590.00000"), 2000L, to);

        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtAsc(SYMBOL, from, to))
                .thenReturn(Optional.of(first));
        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(SYMBOL, from, to))
                .thenReturn(Optional.of(last));

        TrendResponse result = priceService.getTrend(SYMBOL, from, to);

        assertThat(result.trend()).isEqualTo("DOWNWARD");
    }

    @Test
    void testGetTrendFlat() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T23:59:59Z");

        Price first = new Price(1L, SYMBOL, new BigDecimal("600.00000"), 1000L, from);
        Price last = new Price(2L, SYMBOL, new BigDecimal("600.30000"), 2000L, to);

        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtAsc(SYMBOL, from, to))
                .thenReturn(Optional.of(first));
        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(SYMBOL, from, to))
                .thenReturn(Optional.of(last));

        TrendResponse result = priceService.getTrend(SYMBOL, from, to);

        assertThat(result.trend()).isEqualTo("FLAT");
    }

    @Test
    void testGetTrendSingleRecord() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T23:59:59Z");

        Price only = new Price(1L, SYMBOL, new BigDecimal("600.00000"), 1000L, from);

        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtAsc(SYMBOL, from, to))
                .thenReturn(Optional.of(only));
        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtDesc(SYMBOL, from, to))
                .thenReturn(Optional.empty());

        TrendResponse result = priceService.getTrend(SYMBOL, from, to);

        assertThat(result.trend()).isEqualTo("FLAT");
    }

    @Test
    void testGetTrendInvalidRange() {
        Instant from = Instant.parse("2026-09-30T00:00:00Z");
        Instant to = Instant.parse("2026-09-01T00:00:00Z");

        assertThatThrownBy(() -> priceService.getTrend(SYMBOL, from, to))
                .isInstanceOf(InvalidRequestException.class);
    }

    @Test
    void testGetTrendNotFound() {
        Instant from = Instant.parse("2026-09-01T00:00:00Z");
        Instant to = Instant.parse("2026-09-30T00:00:00Z");

        when(priceRepository.findFirstBySymbolAndFetchedAtBetweenOrderByFetchedAtAsc(SYMBOL, from, to))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> priceService.getTrend(SYMBOL, from, to))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
