package com.stockanalysis.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Slf4j
@Component
public class RbiDbieClient {

    // RBI DBIE series codes for Indian macro indicators
    public static final String REPO_RATE     = "REPO_RATE";
    public static final String CPI_INFLATION = "CPI_COMBINED";
    public static final String GDP_GROWTH    = "GDP_GROWTH_RATE";
    public static final String WPI_INFLATION = "WPI_ALL_COMMODITIES";
    public static final String FOREX_USD_INR = "FOREX_USD_INR";

    private final WebClient webClient;

    // RBI DBIE is a public API — no API key required
    public RbiDbieClient(@Qualifier("fredWebClient") WebClient webClient) {
        this.webClient = webClient;
    }

    /**
     * Fetch macro time-series data from RBI DBIE.
     * Returns raw JSON string — RBI DBIE has a custom response format,
     * not compatible with FredObservationsDto.
     */
    public Mono<String> getSeries(String seriesId, String fromDate) {
        log.info("[RBI-DBIE] Fetching series: {} from: {}", seriesId, fromDate);
        return webClient.get()
                .uri(u -> u.path("/getData")
                        .queryParam("sid", seriesId)
                        .queryParam("from", fromDate)
                        .queryParam("to", "")
                        .queryParam("lang", "en")
                        .build())
                .retrieve()
                .bodyToMono(String.class)
                .onErrorResume(e -> {
                    log.error("[RBI-DBIE] Error fetching series {}: {}", seriesId, e.getMessage());
                    return Mono.empty();
                });
    }

    /**
     * Convenience method — fetch repo rate (most commonly needed for valuation).
     */
    public Mono<String> getRepoRate() {
        return getSeries(REPO_RATE, "2020-01-01");
    }

    /**
     * Convenience method — fetch CPI inflation data.
     */
    public Mono<String> getCpiInflation() {
        return getSeries(CPI_INFLATION, "2020-01-01");
    }
}