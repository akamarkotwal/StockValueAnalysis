package com.stockanalysis.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import java.time.Duration;

@Configuration
public class WebClientConfig {

    // FinEdge — Primary Indian fundamentals (replaces FMP)
    @Bean("fmpWebClient")
    public WebClient finEdgeWebClient(
            @Value("${eodhd.api.base-url}") String baseUrl,   // ← change from finedge to eodhd
            @Value("${eodhd.api.timeout-seconds:30}") int timeout) {
        return WebClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .clientConnector(new ReactorClientHttpConnector(
                        HttpClient.create().responseTimeout(Duration.ofSeconds(timeout))))
                .filter(logRequest("EODHD"))
                .build();
    }

    // EODHD — Backup Indian fundamentals (replaces AlphaVantage)
    @Bean("alphaVantageWebClient")  // keep bean name so existing clients still resolve
    public WebClient eohdWebClient(
            @Value("${eodhd.api.base-url}") String baseUrl,
            @Value("${eodhd.api.timeout-seconds:30}") int timeout) {
        return WebClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .clientConnector(new ReactorClientHttpConnector(
                        HttpClient.create().responseTimeout(Duration.ofSeconds(timeout))))
                .filter(logRequest("EODHD"))
                .build();
    }

    // Yahoo Finance — Price & Volume
    @Bean("yahooFinanceWebClient")
    public WebClient yahooFinanceWebClient(
            @Value("${yahoo-finance.api.base-url}") String baseUrl,
            @Value("${yahoo-finance.api.timeout-seconds:15}") int timeout) {
        return WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(
                        HttpClient.create().responseTimeout(Duration.ofSeconds(timeout))))
                .filter(logRequest("YahooFinance"))
                .build();
    }

    // NewsAPI — News & Sentiment
    @Bean("newsWebClient")
    public WebClient newsWebClient(
            @Value("${news-api.base-url}") String baseUrl,
            @Value("${news-api.timeout-seconds:15}") int timeout) {
        return WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(
                        HttpClient.create().responseTimeout(Duration.ofSeconds(timeout))))
                .filter(logRequest("NewsAPI"))
                .build();
    }

    // RBI DBIE — Indian Macro Data (replaces FRED)
    @Bean("fredWebClient")  // keep bean name so RbiDbieClient @Qualifier still works
    public WebClient rbiWebClient(
            @Value("${rbi.api.base-url}") String baseUrl,
            @Value("${rbi.api.timeout-seconds:30}") int timeout) {
        return WebClient.builder()
                .baseUrl(baseUrl)
                .clientConnector(new ReactorClientHttpConnector(
                        HttpClient.create().responseTimeout(Duration.ofSeconds(timeout))))
                .filter(logRequest("RBI-DBIE"))
                .build();
    }

    private ExchangeFilterFunction logRequest(String name) {
        return ExchangeFilterFunction.ofRequestProcessor(req -> {
            System.out.printf("[%s] %s %s%n", name, req.method(), req.url());
            return Mono.just(req);
        });
    }
}