package com.stockanalysis.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.Map;

/**
 * Triggers the Python feature pipeline via FastAPI HTTP call.
 * POST /api/v1/analysis/pipeline/{ticker}
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/analysis")
public class PipelineController {

    private final WebClient webClient;

    public PipelineController(@Value("${ml.api.base-url:http://localhost:8000}") String mlBaseUrl) {
        this.webClient = WebClient.builder()
                .baseUrl(mlBaseUrl)
                .build();
    }

    @PostMapping("/pipeline/{ticker}")
    public ResponseEntity<?> runPipeline(@PathVariable String ticker) {
        String upper = ticker.toUpperCase();
        log.info("[Pipeline] Running feature pipeline for {}", upper);

        try {
            Map<?, ?> response = webClient.post()
                    .uri("/pipeline/" + upper)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            log.info("[Pipeline] Completed for {}", upper);
            return ResponseEntity.ok(response);

        } catch (WebClientResponseException e) {
            log.error("[Pipeline] FastAPI error for {}: {} — {}", upper, e.getStatusCode(), e.getResponseBodyAsString());
            return ResponseEntity.status(e.getStatusCode()).body(Map.of(
                    "ticker",  upper,
                    "status",  "error",
                    "message", e.getResponseBodyAsString()
            ));
        } catch (Exception e) {
            log.error("[Pipeline] Exception for {}: {}", upper, e.getMessage());
            return ResponseEntity.status(500).body(Map.of(
                    "ticker",  upper,
                    "status",  "error",
                    "message", e.getMessage()
            ));
        }
    }
}