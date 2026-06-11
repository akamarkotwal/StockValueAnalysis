package com.stockanalysis.scheduler;

import com.stockanalysis.repository.StockRepository;
import com.stockanalysis.service.FinancialIngestionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class IngestionScheduler {

    private final FinancialIngestionService ingestionService;
    private final StockRepository           stockRepo;

    /** Every Monday 06:00 UTC — quarterly financials */
    @Scheduled(cron = "0 0 6 * * MON", zone = "UTC")
    public void refreshQuarterlyStatements() {
        var stocks = stockRepo.findByActiveTrue();
        log.info("=== Quarterly ingestion started: {} tickers ===", stocks.size());
        stocks.forEach(stock -> {
            try {
                ingestionService.ingestTicker(stock.getTicker());
                Thread.sleep(600); // respect FMP free tier rate limit
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                log.error("Quarterly ingestion failed for {}: {}", stock.getTicker(), e.getMessage());
            }
        });
        log.info("=== Quarterly ingestion finished ===");
    }

    /** Every weekday 18:00 UTC — daily valuation ratios */
    @Scheduled(cron = "0 0 18 * * MON-FRI", zone = "UTC")
    public void refreshDailyRatios() {
        var stocks = stockRepo.findByActiveTrue();
        log.info("=== Daily ratio refresh started: {} tickers ===", stocks.size());
        stocks.forEach(stock -> {
            try {
                ingestionService.ingestTicker(stock.getTicker());
                Thread.sleep(400);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            } catch (Exception e) {
                log.error("Daily refresh failed for {}: {}", stock.getTicker(), e.getMessage());
            }
        });
        log.info("=== Daily ratio refresh finished ===");
    }
}
