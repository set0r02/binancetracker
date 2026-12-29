package com.binancetracker.integration;

import com.binancetracker.model.Price;
import com.binancetracker.repository.PriceRepository;
import com.binancetracker.service.PriceService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(PriceIntegrationTest.PostgresTestConfig.class)
class PriceIntegrationTest {

    private static HttpServer mockBinanceServer;
    private static final AtomicInteger mockResponseStatus = new AtomicInteger(200);
    private static final AtomicReference<String> mockResponseBody = new AtomicReference<>("");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PriceService priceService;

    @Autowired
    private PriceRepository priceRepository;

    @TestConfiguration(proxyBeanMethods = false)
    static class PostgresTestConfig {

        @Bean
        @ServiceConnection
        PostgreSQLContainer<?> postgresContainer() {
            return new PostgreSQLContainer<>("postgres:16-alpine");
        }
    }

    @AfterAll
    static void stopMockBinanceServer() {
        if (mockBinanceServer != null) {
            mockBinanceServer.stop(0);
            mockBinanceServer = null;
        }
    }

    @DynamicPropertySource
    static void overrideBinanceBaseUrl(DynamicPropertyRegistry registry) throws IOException {
        if (mockBinanceServer == null) {
            mockBinanceServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            mockBinanceServer.createContext("/api/v3/avgPrice", exchange -> {
                byte[] body = mockResponseBody.get().getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(mockResponseStatus.get(), body.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(body);
                }
            });
            mockBinanceServer.start();
        }
        registry.add("binance.base-url", () -> "http://localhost:" + mockBinanceServer.getAddress().getPort());
    }

    @BeforeEach
    void setUp() {
        priceRepository.deleteAll();
        mockResponseStatus.set(200);
        mockResponseBody.set("""
                {"mins":5,"price":"625.123456","closeTime":1700000000000}
                """);
    }

    @Test
    void fetchSaveAndGetLatestPrice_endToEnd() throws Exception {
        priceService.save("BNBUSDT");
        priceService.save("BNBUSDT");

        assertThat(priceRepository.count()).isEqualTo(1);

        mockMvc.perform(get("/api/v1/prices/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("BNBUSDT"))
                .andExpect(jsonPath("$.price").value(625.12346))
                .andExpect(jsonPath("$.fetchedAt").value(matchesPattern("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$")));
    }

    @Test
    void binanceFailure_doesNotFailAndLatestReturns404() throws Exception {
        mockResponseStatus.set(500);
        mockResponseBody.set("{\"msg\":\"Internal error\"}");

        priceService.save("BNBUSDT");

        assertThat(priceRepository.count()).isZero();

        mockMvc.perform(get("/api/v1/prices/latest"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void getAveragePrice_returnsAverageForIntervalAndSymbol() throws Exception {
        Instant t1 = Instant.parse("2026-09-01T10:00:00Z");
        Instant t2 = Instant.parse("2026-09-02T10:00:00Z");
        Instant t3 = Instant.parse("2026-09-03T10:00:00Z");
        Instant outside = Instant.parse("2026-10-01T10:00:00Z");

        priceRepository.saveAll(List.of(
                new Price(null, "BNBUSDT", new BigDecimal("600.00000"), 1001L, t1),
                new Price(null, "BNBUSDT", new BigDecimal("610.00000"), 1002L, t2),
                new Price(null, "BNBUSDT", new BigDecimal("620.00000"), 1003L, t3),
                new Price(null, "BNBUSDT", new BigDecimal("999.00000"), 1004L, outside),
                new Price(null, "BTCUSDT", new BigDecimal("90000.00000"), 1005L, t2)
        ));

        mockMvc.perform(get("/api/v1/prices/average")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-09-30T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averagePrice").value(610.0));
    }

    @Test
    void getAveragePrice_invalidRangeAndNoData() throws Exception {
        mockMvc.perform(get("/api/v1/prices/average")
                        .param("from", "2026-09-30T00:00:00Z")
                        .param("to", "2026-09-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        mockMvc.perform(get("/api/v1/prices/average")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-09-30T00:00:00Z"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void getAllPrices_returnsPaginatedResult() throws Exception {
        priceRepository.saveAll(List.of(
                new Price(null, "BNBUSDT", new BigDecimal("601.00000"), 2001L, Instant.parse("2026-09-01T10:00:00Z")),
                new Price(null, "BNBUSDT", new BigDecimal("602.00000"), 2002L, Instant.parse("2026-09-02T10:00:00Z")),
                new Price(null, "BNBUSDT", new BigDecimal("603.00000"), 2003L, Instant.parse("2026-09-03T10:00:00Z")),
                new Price(null, "BNBUSDT", new BigDecimal("604.00000"), 2004L, Instant.parse("2026-09-04T10:00:00Z")),
                new Price(null, "BNBUSDT", new BigDecimal("605.00000"), 2005L, Instant.parse("2026-09-05T10:00:00Z"))
        ));

        mockMvc.perform(get("/api/v1/prices")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-09-30T23:59:59Z")
                        .param("page", "0")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].price").value(605.0))
                .andExpect(jsonPath("$.items[1].price").value(604.0))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(5))
                .andExpect(jsonPath("$.hasNext").value(true));

        mockMvc.perform(get("/api/v1/prices")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-09-30T23:59:59Z")
                        .param("page", "2")
                        .param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].price").value(601.0))
                .andExpect(jsonPath("$.hasNext").value(false));
    }

    @Test
    void getTrend_calculatesUpwardDownwardAndFlat() throws Exception {
        priceRepository.saveAll(List.of(
                new Price(null, "BNBUSDT", new BigDecimal("600.00000"), 3001L, Instant.parse("2026-09-01T08:00:00Z")),
                new Price(null, "BNBUSDT", new BigDecimal("630.00000"), 3002L, Instant.parse("2026-09-30T08:00:00Z")),
                new Price(null, "ETHUSDT", new BigDecimal("3000.00000"), 3003L, Instant.parse("2026-09-01T08:00:00Z")),
                new Price(null, "ETHUSDT", new BigDecimal("2800.00000"), 3004L, Instant.parse("2026-09-30T08:00:00Z")),
                new Price(null, "BTCUSDT", new BigDecimal("60000.00000"), 3005L, Instant.parse("2026-09-01T08:00:00Z")),
                new Price(null, "BTCUSDT", new BigDecimal("60010.00000"), 3006L, Instant.parse("2026-09-30T08:00:00Z"))
        ));

        mockMvc.perform(get("/api/v1/prices/trend")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-09-30T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("BNBUSDT"))
                .andExpect(jsonPath("$.start_date").value("2026-09-01"))
                .andExpect(jsonPath("$.end_date").value("2026-09-30"))
                .andExpect(jsonPath("$.trend").value("UPWARD"));

        mockMvc.perform(get("/api/v1/prices/trend")
                        .param("symbol", "ethusdt")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-09-30T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("ETHUSDT"))
                .andExpect(jsonPath("$.trend").value("DOWNWARD"));

        mockMvc.perform(get("/api/v1/prices/trend")
                        .param("symbol", "BTCUSDT")
                        .param("from", "2026-09-01T00:00:00Z")
                        .param("to", "2026-09-30T23:59:59Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("BTCUSDT"))
                .andExpect(jsonPath("$.trend").value("FLAT"));
    }

    @Test
    void getLatestPrice_customSymbolCaseInsensitive() throws Exception {
        priceRepository.save(new Price(
                null, "BTCUSDT", new BigDecimal("65432.12345"), 4001L, Instant.parse("2026-09-15T12:00:00Z")));

        mockMvc.perform(get("/api/v1/prices/latest")
                        .param("symbol", "btcusdt"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.symbol").value("BTCUSDT"))
                .andExpect(jsonPath("$.price").value(65432.12345))
                .andExpect(jsonPath("$.fetchedAt").value("2026-09-15T12:00:00Z"));
    }
}
