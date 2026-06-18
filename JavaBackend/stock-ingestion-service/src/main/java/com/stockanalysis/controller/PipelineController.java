package com.stockanalysis.controller;

import com.stockanalysis.client.MlPredictionClient;
import com.stockanalysis.service.PredictionHistoryService;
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
 *
 * After a successful pipeline run, also calls /predict/{ticker} and /price/{ticker}
 * via MlPredictionClient, then logs a PredictionHistory row.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/analysis")
public class PipelineController {

    private final WebClient webClient;
    private final MlPredictionClient mlClient;
    private final PredictionHistoryService historyService;

    public PipelineController(
            @Value("${ml.api.base-url:http://localhost:8000}") String mlBaseUrl,
            MlPredictionClient mlClient,
            PredictionHistoryService historyService) {
        this.webClient      = WebClient.builder().baseUrl(mlBaseUrl).build();
        this.mlClient       = mlClient;
        this.historyService = historyService;
    }

    @PostMapping("/pipeline/{ticker}")
    public ResponseEntity<?> runPipeline(@PathVariable String ticker) {
        String upper = ticker.toUpperCase();
        log.info("[Pipeline] Running feature pipeline for {}", upper);

        try {
            // 1. Run the feature pipeline in FastAPI
            Map<?, ?> response = webClient.post()
                    .uri("/pipeline/" + upper)
                    .retrieve()
                    .bodyToMono(Map.class)
                    .block();

            log.info("[Pipeline] Completed for {}", upper);

            // 2. Fetch prediction + live price, then log to history
            //    Both calls are best-effort — failures must never break the pipeline response
            try {
                Map<?, ?> prediction = mlClient.predict(upper)
                        .block(java.time.Duration.ofSeconds(10));
                Map<?, ?> priceMap   = mlClient.getPrice(upper)
                        .block(java.time.Duration.ofSeconds(8));
                historyService.logPrediction(upper, prediction, priceMap);
            } catch (Exception e) {
                log.warn("[Pipeline] History logging skipped for {}: {}", upper, e.getMessage());
            }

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
