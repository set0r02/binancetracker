package com.binancetracker.unit;

import com.binancetracker.client.BinanceClient;
import com.binancetracker.dto.BinanceAvgPriceResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class BinanceClientTest {

    private static final String BASE_URL = "https://api.binance.com";
    private static final String SYMBOL = "BNBUSDT";

    private MockRestServiceServer mockServer;
    private BinanceClient binanceClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        mockServer = MockRestServiceServer.bindTo(builder).build();
        binanceClient = new BinanceClient(builder.build());
    }

    @Test
    void fetchAvgPrice_success_returnsResponse() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-MBX-USED-WEIGHT-1M", "2");

        mockServer.expect(once(), requestTo(BASE_URL + "/api/v3/avgPrice?symbol=" + SYMBOL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        """
                        {"mins":5,"price":"625.12345678","closeTime":1700000000000}
                        """,
                        MediaType.APPLICATION_JSON
                ).headers(headers));

        Optional<BinanceAvgPriceResponse> result = binanceClient.fetchAvgPrice(SYMBOL);

        assertThat(result).isPresent();
        assertThat(result.get().mins()).isEqualTo(5L);
        assertThat(result.get().price()).isEqualByComparingTo(new BigDecimal("625.12345678"));
        assertThat(result.get().closeTime()).isEqualTo(1700000000000L);
        mockServer.verify();
    }

    @Test
    void fetchAvgPrice_rateLimit429_activatesBackoff() {
        HttpHeaders headers = new HttpHeaders();
        headers.add("Retry-After", "60");

        mockServer.expect(once(), requestTo(BASE_URL + "/api/v3/avgPrice?symbol=" + SYMBOL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS)
                        .headers(headers)
                        .body("{\"code\":-1003,\"msg\":\"Too many requests\"}"));

        Optional<BinanceAvgPriceResponse> first = binanceClient.fetchAvgPrice(SYMBOL);
        Optional<BinanceAvgPriceResponse> second = binanceClient.fetchAvgPrice(SYMBOL);

        assertThat(first).isEmpty();
        assertThat(second).isEmpty();
        mockServer.verify();
    }

    @Test
    void fetchAvgPrice_ipBan418_activatesDefaultBackoff() {
        mockServer.expect(once(), requestTo(BASE_URL + "/api/v3/avgPrice?symbol=" + SYMBOL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.I_AM_A_TEAPOT)
                        .body("{\"code\":-1003,\"msg\":\"IP banned\"}"));

        Optional<BinanceAvgPriceResponse> first = binanceClient.fetchAvgPrice(SYMBOL);
        Optional<BinanceAvgPriceResponse> second = binanceClient.fetchAvgPrice(SYMBOL);

        assertThat(first).isEmpty();
        assertThat(second).isEmpty();
        mockServer.verify();
    }

    @Test
    void fetchAvgPrice_serverError500_returnsEmptyWithoutBackoff() {
        mockServer.expect(once(), requestTo(BASE_URL + "/api/v3/avgPrice?symbol=" + SYMBOL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        mockServer.expect(once(), requestTo(BASE_URL + "/api/v3/avgPrice?symbol=" + SYMBOL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        """
                        {"mins":5,"price":"630.00000","closeTime":1700000005000}
                        """,
                        MediaType.APPLICATION_JSON
                ));

        Optional<BinanceAvgPriceResponse> first = binanceClient.fetchAvgPrice(SYMBOL);
        Optional<BinanceAvgPriceResponse> second = binanceClient.fetchAvgPrice(SYMBOL);

        assertThat(first).isEmpty();
        assertThat(second).isPresent();
        assertThat(second.get().price()).isEqualByComparingTo(new BigDecimal("630.00000"));
        mockServer.verify();
    }
}
