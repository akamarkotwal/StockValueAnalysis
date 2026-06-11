package com.stockanalysis.controller;

import com.stockanalysis.domain.Stock;
import com.stockanalysis.repository.StockRepository;
import com.stockanalysis.service.FinancialIngestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class IngestionController {

    private final FinancialIngestionService ingestionService;
    private final StockRepository           stockRepo;

    /** POST /api/v1/stocks — Register a new ticker */
    @PostMapping("/stocks")
    public ResponseEntity<Stock> addStock(@RequestBody Map<String, String> body) {
        String ticker = body.get("ticker").toUpperCase().trim();
        if (stockRepo.findByTicker(ticker).isPresent())
            return ResponseEntity.badRequest().build();

        Stock stock = Stock.builder()
                .ticker(ticker)
                .companyName(body.getOrDefault("companyName", ticker))
                .sector(body.get("sector"))
                .exchange(body.getOrDefault("exchange", "NASDAQ"))
                .build();
        return ResponseEntity.ok(stockRepo.save(stock));
    }

    /** GET /api/v1/stocks — List all active tickers */
    @GetMapping("/stocks")
    public ResponseEntity<List<Stock>> listStocks() {
        return ResponseEntity.ok(stockRepo.findByActiveTrue());
    }

    /** POST /api/v1/ingest/{ticker} — Trigger ingestion manually */
    @PostMapping("/ingest/{ticker}")
    public ResponseEntity<Map<String, Object>> ingestOne(@PathVariable String ticker) {
        String t = ticker.toUpperCase().trim();
        if (stockRepo.findByTicker(t).isEmpty())
            return ResponseEntity.badRequest().body(Map.of("error", "Ticker not found. Register via POST /api/v1/stocks"));

        ingestionService.ingestTicker(t);
        return ResponseEntity.ok(Map.of("status", "completed", "ticker", t));
    }

    /** POST /api/v1/ingest/bulk — Trigger bulk ingestion */
    @PostMapping("/ingest/bulk")
    public ResponseEntity<Map<String, Object>> ingestBulk(@RequestBody List<String> tickers) {
        tickers.forEach(t -> {
            try { ingestionService.ingestTicker(t.toUpperCase()); }
            catch (Exception ignored) {}
        });
        return ResponseEntity.ok(Map.of("status", "completed", "count", tickers.size()));
    }

    /** DELETE /api/v1/stocks/{ticker} — Soft delete */
    @DeleteMapping("/stocks/{ticker}")
    public ResponseEntity<Void> deactivate(@PathVariable String ticker) {
        stockRepo.findByTicker(ticker.toUpperCase()).ifPresent(s -> {
            s.setActive(false);
            stockRepo.save(s);
        });
        return ResponseEntity.noContent().build();
    }
}
