package com.stockanalysis.controller;

import com.stockanalysis.client.MlPredictionClient;

import com.stockanalysis.domain.PredictionHistory;
import com.stockanalysis.service.PredictionHistoryService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/analysis")
@RequiredArgsConstructor
public class PredictionController {

    private final MlPredictionClient mlClient;
    private final PredictionHistoryService historyService;

    @GetMapping("/predict/{ticker}")
    public ResponseEntity<?> predict(@PathVariable String ticker) {
        Map result = mlClient.predict(ticker.toUpperCase()).block();
        if (result == null) {
            return ResponseEntity.status(503)
                    .body(Map.of("error", "ML service unavailable or no data for " + ticker));
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("/stocks")
    public ResponseEntity<?> getAllStocks() {
        Map result = mlClient.getAllStocks().block();
        if (result == null) {
            return ResponseEntity.status(503)
                    .body(Map.of("error", "ML service unavailable"));
        }
        return ResponseEntity.ok(result);
    }

    @GetMapping("/health")
    public ResponseEntity<?> mlHealth() {
        try {
            Map result = mlClient.getHealth()
                    .block(java.time.Duration.ofSeconds(3));
            if (result != null && "UP".equals(result.get("status"))
                    && Boolean.TRUE.equals(result.get("models_loaded"))) {
                return ResponseEntity.ok(Map.of("status", "ok", "ml_service", "online"));
            }
            return ResponseEntity.ok(Map.of("status", "ok", "ml_service", "degraded"));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("status", "ok", "ml_service", "offline"));
        }
    }

    @GetMapping("/sentiment/{ticker}")
    public ResponseEntity<Map<String, Object>> getSentiment(@PathVariable String ticker) {
        try {
            Map result = mlClient.getSentiment(ticker.toUpperCase()).block();
            if (result == null) {
                return ResponseEntity.status(503)
                        .body(Map.of("error", "Sentiment service unavailable", "ticker", ticker));
            }
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return ResponseEntity.status(503)
                    .body(Map.of("error", "Sentiment service unavailable", "ticker", ticker));
        }
    }

    @GetMapping("/price/{ticker}")
    public ResponseEntity<?> getPrice(@PathVariable String ticker) {
        try {
            Map result = mlClient.getPrice(ticker.toUpperCase()).block();
            if (result == null) {
                return ResponseEntity.status(503)
                        .body(Map.of("error", "Price service unavailable", "ticker", ticker));
            }
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            return ResponseEntity.status(503)
                    .body(Map.of("error", "Price service unavailable", "ticker", ticker));
        }
    }

    /** Returns all logged predictions for a ticker, newest first */
    @GetMapping("/history/{ticker}")
    public ResponseEntity<?> getHistory(@PathVariable String ticker) {
        try {
            List<PredictionHistory> history = historyService.getHistory(ticker.toUpperCase());
            return ResponseEntity.ok(history);
        } catch (Exception e) {
            return ResponseEntity.status(500)
                    .body(Map.of("error", "Could not fetch history for " + ticker));
        }
    }
}
