package com.stockanalysis.client;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import java.util.Map;

@Slf4j
@Component
public class MlPredictionClient {

    private final WebClient webClient;

    public MlPredictionClient(
            WebClient.Builder builder,
            @Value("${ml.api.base-url:http://fastapi:8000}") String mlBaseUrl
    ) {
        this.webClient = builder.baseUrl(mlBaseUrl).build();
    }

    public Mono<Map> predict(String ticker) {
        log.info("[ML] Predicting for {}", ticker);
        return webClient.get()
                .uri("/predict/{ticker}", ticker)
                .retrieve()
                .bodyToMono(Map.class)
                .onErrorResume(e -> {
                    log.error("[ML] Prediction error for {}: {}", ticker, e.getMessage());
                    return Mono.empty();
                });
    }

    public Mono<Map> getAllStocks() {
        log.info("[ML] Fetching all stock rankings");
        return webClient.get()
                .uri("/stocks")
                .retrieve()
                .bodyToMono(Map.class)
                .onErrorResume(e -> {
                    log.error("[ML] Rankings error: {}", e.getMessage());
                    return Mono.empty();
                });
    }

    public Mono<Map> getHealth() {
        return webClient.get()
                .uri("/health")
                .retrieve()
                .bodyToMono(Map.class)
                .onErrorResume(e -> Mono.empty());
    }
    public Mono<Map> getSentiment(String ticker) {
        log.info("[ML] Fetching sentiment for {}", ticker);
        return webClient.get()
                .uri("/sentiment/{ticker}", ticker)
                .retrieve()
                .bodyToMono(Map.class)
                .onErrorResume(e -> {
                    log.error("[ML] Sentiment error for {}: {}", ticker, e.getMessage());
                    return Mono.empty();
                });
    }
    public Mono<Map> getPrice(String ticker) {
        return webClient.get()
                .uri("/price/{ticker}", ticker)
                .retrieve()
                .bodyToMono(Map.class);
    }

}