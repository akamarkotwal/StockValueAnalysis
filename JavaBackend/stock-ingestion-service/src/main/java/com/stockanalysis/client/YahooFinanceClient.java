package com.stockanalysis.client;

import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.util.Map;

@Slf4j
@Component
public class YahooFinanceClient {

    private final WebClient webClient;
    private final String nseSuffix;
    private final String bseSuffix;

    // Yahoo Finance is free — no API key required
    public YahooFinanceClient(
            @Qualifier("yahooFinanceWebClient") WebClient webClient,
            @Value("${yahoo-finance.api.exchange-suffix.nse:.NS}") String nseSuffix,
            @Value("${yahoo-finance.api.exchange-suffix.bse:.BO}") String bseSuffix) {
        this.webClient = webClient;
        this.nseSuffix = nseSuffix;
        this.bseSuffix = bseSuffix;
    }

    /**
     * Fetch 1-year daily OHLCV data for an NSE-listed stock.
     * ticker = "RELIANCE" → fetches RELIANCE.NS
     */
    @RateLimiter(name = "yahooFinanceClient")
    public Mono<Map<String, Object>> getDailyPricesNse(String ticker) {
        return fetchChart(ticker + nseSuffix);
    }

    /**
     * Fetch 1-year daily OHLCV data for a BSE-listed stock.
     * ticker = "500325" → fetches 500325.BO
     */
    @RateLimiter(name = "yahooFinanceClient")
    public Mono<Map<String, Object>> getDailyPricesBse(String ticker) {
        return fetchChart(ticker + bseSuffix);
    }

    private Mono<Map<String, Object>> fetchChart(String symbol) {
        log.info("[Yahoo] Fetching chart: {}", symbol);
        return webClient.get()
                .uri(u -> u.path("/chart/{symbol}")
                        .queryParam("interval", "1d")
                        .queryParam("range", "1y")
                        .build(symbol))
                .retrieve()
                .bodyToMono(new ParameterizedTypeReference<Map<String, Object>>() {})
                .onErrorResume(e -> {
                    log.error("[Yahoo] Error fetching {}: {}", symbol, e.getMessage());
                    return Mono.empty();
                });
    }
}