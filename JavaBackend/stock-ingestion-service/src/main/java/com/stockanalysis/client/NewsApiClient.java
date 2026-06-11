package com.stockanalysis.client;

import com.stockanalysis.dto.NewsApiResponseDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Slf4j
@Component
public class NewsApiClient {

    private final WebClient webClient;
    private final String apiKey;

    public NewsApiClient(@Qualifier("newsWebClient") WebClient webClient,
                         @Value("${news-api.key}") String apiKey) {
        this.webClient = webClient;
        this.apiKey    = apiKey;
    }

    public Mono<NewsApiResponseDto> getStockNews(String ticker, int pageSize) {
        log.info("[NewsAPI] Fetching news for {}", ticker);
        return webClient.get()
                .uri(u -> u.path("/everything")
                        .queryParam("q", ticker + " stock")
                        .queryParam("sortBy", "publishedAt")
                        .queryParam("pageSize", pageSize)
                        .queryParam("language", "en")
                        .queryParam("apiKey", apiKey).build())
                .retrieve()
                .bodyToMono(NewsApiResponseDto.class)
                .onErrorResume(e -> { log.error("[News] Error {}: {}", ticker, e.getMessage()); return Mono.empty(); });
    }
}
