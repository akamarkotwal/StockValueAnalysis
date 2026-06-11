package com.stockanalysis.client;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.resilience4j.ratelimiter.annotation.RateLimiter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Slf4j
@Component
public class FinEdgeApiClient {

    private final WebClient webClient;
    private final String nseSuffix;

    public FinEdgeApiClient(
            @Qualifier("yahooFinanceWebClient") WebClient webClient,
            @Value("${yahoo-finance.api.exchange-suffix.nse:.NS}") String nseSuffix) {
        this.webClient = webClient;
        this.nseSuffix = nseSuffix;
    }

    /**
     * Fetch 1-year daily OHLCV price data.
     * RELIANCE → /chart/RELIANCE.NS
     */
    @RateLimiter(name = "yahooFinanceClient")
    public Mono<JsonNode> getDailyPrices(String ticker) {
        String symbol = ticker + nseSuffix;
        log.info("[Yahoo] Fetching daily prices: {}", symbol);
        return webClient.get()
                .uri(u -> u.path("/chart/{symbol}")
                        .queryParam("interval", "1d")
                        .queryParam("range", "1y")
                        .build(symbol))
                .retrieve()
                .bodyToMono(JsonNode.class)
                .onErrorResume(e -> {
                    log.error("[Yahoo] Error fetching {}: {}", symbol, e.getMessage());
                    return Mono.empty();
                });
    }

    /**
     * Fetch full fundamentals — income statement, balance sheet,
     * cash flow, valuation ratios — all in one call.
     * RELIANCE → /quoteSummary/RELIANCE.NS?modules=...
     */
    @RateLimiter(name = "yahooFinanceClient")
    public Mono<JsonNode> getQuoteSummary(String ticker) {
        String symbol = ticker + nseSuffix;
        log.info("[Yahoo] Fetching quote summary: {}", symbol);
        return webClient.get()
                .uri(u -> u.path("/quoteSummary/{symbol}")
                        .queryParam("modules",
                                "financialData," +
                                        "defaultKeyStatistics," +
                                        "incomeStatementHistory," +
                                        "incomeStatementHistoryQuarterly," +
                                        "balanceSheetHistory," +
                                        "balanceSheetHistoryQuarterly," +
                                        "cashflowStatementHistory," +
                                        "cashflowStatementHistoryQuarterly")
                        .build(symbol))
                .retrieve()
                .bodyToMono(JsonNode.class)
                .onErrorResume(e -> {
                    log.error("[Yahoo] QuoteSummary error {}: {}", symbol, e.getMessage());
                    return Mono.empty();
                });
    }
}