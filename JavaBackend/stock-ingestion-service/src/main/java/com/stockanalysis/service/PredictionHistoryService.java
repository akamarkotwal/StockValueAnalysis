package com.stockanalysis.service;

import com.stockanalysis.client.MlPredictionClient;
import com.stockanalysis.domain.PredictionHistory;
import com.stockanalysis.repository.PredictionHistoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PredictionHistoryService {

    private final PredictionHistoryRepository repo;
    private final MlPredictionClient mlClient;

    // ── Log a prediction after a pipeline run ────────────────────────────────

    /**
     * Called by PipelineController after a successful pipeline + predict cycle.
     *
     * @param ticker     NSE ticker (already uppercased)
     * @param prediction the map returned by FastAPI /predict/{ticker}
     * @param priceMap   the map returned by FastAPI /price/{ticker}, may be null
     */
    public void logPrediction(String ticker, Map<?, ?> prediction, Map<?, ?> priceMap) {
        try {
            BigDecimal price = extractPrice(priceMap);

            String direction  = extractString(prediction, "direction",  "label");
            String valuation  = extractString(prediction, "valuation",  "label");
            BigDecimal score  = extractDecimal(prediction, "value_score");

            PredictionHistory row = PredictionHistory.builder()
                    .ticker(ticker)
                    .predictedAt(OffsetDateTime.now())
                    .priceAtPrediction(price)
                    .predictedDirection(direction)
                    .predictedValuation(valuation)
                    .valueScore(score)
                    .evaluationDueAt(OffsetDateTime.now().plusDays(7))
                    .status("PENDING")
                    .build();

            repo.save(row);
            log.info("[History] Logged prediction for {} — dir={} val={} score={} price={}",
                    ticker, direction, valuation, score, price);

        } catch (Exception e) {
            // Never let history logging break the pipeline response
            log.error("[History] Failed to log prediction for {}: {}", ticker, e.getMessage());
        }
    }

    // ── Scheduled evaluation job ─────────────────────────────────────────────

    /**
     * Runs once daily at 18:30 IST (13:00 UTC) — after NSE market close.
     * Finds all PENDING rows past their evaluation window, fetches the current
     * live price, computes actual direction vs predicted direction, and marks
     * the row CORRECT, INCORRECT, or PRICE_UNAVAILABLE.
     */
    @Scheduled(cron = "0 0 13 * * *", zone = "UTC")
    public void evaluatePending() {
        List<PredictionHistory> due =
                repo.findByStatusAndEvaluationDueAtBefore("PENDING", OffsetDateTime.now());

        if (due.isEmpty()) {
            log.info("[History] Evaluation job: no pending rows due");
            return;
        }

        log.info("[History] Evaluation job: {} rows to evaluate", due.size());

        for (PredictionHistory row : due) {
            try {
                Map<?, ?> priceMap = mlClient.getPrice(row.getTicker())
                        .block(java.time.Duration.ofSeconds(8));

                BigDecimal currentPrice = extractPrice(priceMap);

                if (currentPrice == null || row.getPriceAtPrediction() == null) {
                    row.setStatus("PRICE_UNAVAILABLE");
                    row.setEvaluatedAt(OffsetDateTime.now());
                    repo.save(row);
                    log.warn("[History] Price unavailable for {} (id={})", row.getTicker(), row.getId());
                    continue;
                }

                // Actual direction: compare current price to price at prediction
                int cmp = currentPrice.compareTo(row.getPriceAtPrediction());
                String actualDir = cmp > 0 ? "UP" : cmp < 0 ? "DOWN" : "NEUTRAL";

                boolean correct = actualDir.equals(row.getPredictedDirection());

                row.setPriceAtEvaluation(currentPrice);
                row.setActualDirection(actualDir);
                row.setDirectionCorrect(correct);
                row.setEvaluatedAt(OffsetDateTime.now());
                row.setStatus(correct ? "CORRECT" : "INCORRECT");
                repo.save(row);

                log.info("[History] Evaluated {} id={}: predicted={} actual={} → {}",
                        row.getTicker(), row.getId(),
                        row.getPredictedDirection(), actualDir,
                        row.getStatus());

            } catch (Exception e) {
                log.error("[History] Error evaluating row id={} ticker={}: {}",
                        row.getId(), row.getTicker(), e.getMessage());
            }
        }
    }

    // ── Read ─────────────────────────────────────────────────────────────────

    public List<PredictionHistory> getHistory(String ticker) {
        return repo.findByTickerOrderByPredictedAtDesc(ticker);
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private BigDecimal extractPrice(Map<?, ?> priceMap) {
        if (priceMap == null) return null;
        Object v = priceMap.get("price");
        if (v == null) return null;
        try { return new BigDecimal(v.toString()); }
        catch (Exception e) { return null; }
    }

    @SuppressWarnings("unchecked")
    private String extractString(Map<?, ?> map, String outerKey, String innerKey) {
        if (map == null) return null;
        Object outer = map.get(outerKey);
        if (!(outer instanceof Map)) return null;
        Object inner = ((Map<?, ?>) outer).get(innerKey);
        return inner != null ? inner.toString() : null;
    }

    private BigDecimal extractDecimal(Map<?, ?> map, String key) {
        if (map == null) return null;
        Object v = map.get(key);
        if (v == null) return null;
        try { return new BigDecimal(v.toString()); }
        catch (Exception e) { return null; }
    }
}
