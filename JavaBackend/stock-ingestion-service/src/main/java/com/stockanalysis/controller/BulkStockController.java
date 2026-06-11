package com.stockanalysis.controller;

import com.stockanalysis.domain.Stock;
import com.stockanalysis.repository.StockRepository;
import com.stockanalysis.service.ScreenerImportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.*;

@Slf4j
@RestController
@RequestMapping("/api/v1/bulk")
@RequiredArgsConstructor
public class BulkStockController {

    private final StockRepository        stockRepo;
    private final ScreenerImportService  importService;

    // ── Request DTOs ─────────────────────────────────────────

    @lombok.Data
    public static class BulkTickerRequest {
        private List<StockEntry> stocks;
    }

    @lombok.Data
    public static class StockEntry {
        private String ticker;
        private String companyName;
        private String sector;
        private String exchange = "NSE";
    }

    @lombok.Data
    public static class BulkResult {
        private String  ticker;
        private String  status;   // "registered" | "already_exists" | "failed"
        private String  message;
    }

    // ────────────────────────────────────────────────────────
    // POST /api/v1/bulk/register
    // Body: { "stocks": [{"ticker":"WIPRO","companyName":"Wipro","sector":"IT"}, ...] }
    // ────────────────────────────────────────────────────────
    @PostMapping("/register")
    public ResponseEntity<Map<String, Object>> bulkRegister(
            @RequestBody BulkTickerRequest request) {

        List<BulkResult> results    = new ArrayList<>();
        int registered = 0, skipped = 0, failed = 0;

        for (StockEntry entry : request.getStocks()) {
            BulkResult result = new BulkResult();
            result.setTicker(entry.getTicker().toUpperCase().trim());

            try {
                String ticker = entry.getTicker().toUpperCase().trim();

                if (stockRepo.findByTicker(ticker).isPresent()) {
                    result.setStatus("already_exists");
                    result.setMessage("Ticker already registered");
                    skipped++;
                } else {
                    Stock stock = Stock.builder()
                            .ticker(ticker)
                            .companyName(entry.getCompanyName() != null
                                    ? entry.getCompanyName() : ticker)
                            .sector(entry.getSector())
                            .exchange(entry.getExchange() != null
                                    ? entry.getExchange() : "NSE")
                            .currency("INR")
                            .build();
                    stockRepo.save(stock);
                    result.setStatus("registered");
                    result.setMessage("Successfully registered");
                    registered++;
                }
            } catch (Exception e) {
                result.setStatus("failed");
                result.setMessage(e.getMessage());
                failed++;
                log.error("Failed to register {}: {}", entry.getTicker(), e.getMessage());
            }

            results.add(result);
        }

        return ResponseEntity.ok(Map.of(
                "summary", Map.of(
                        "total",      request.getStocks().size(),
                        "registered", registered,
                        "skipped",    skipped,
                        "failed",     failed
                ),
                "results", results
        ));
    }

    // ────────────────────────────────────────────────────────
    // POST /api/v1/bulk/register-csv
    // Upload a CSV file: ticker,companyName,sector,exchange
    // Example row: WIPRO,Wipro Limited,IT,NSE
    // ────────────────────────────────────────────────────────
    @PostMapping("/register-csv")
    public ResponseEntity<Map<String, Object>> bulkRegisterCsv(
            @RequestParam("file") MultipartFile file) {

        List<BulkResult> results    = new ArrayList<>();
        int registered = 0, skipped = 0, failed = 0;

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream()))) {

            String line;
            int    lineNum = 0;

            while ((line = reader.readLine()) != null) {
                lineNum++;
                line = line.trim();

                // Skip header row and empty lines
                if (line.isEmpty() || lineNum == 1 && line.toLowerCase().startsWith("ticker")) {
                    continue;
                }

                String[] parts = line.split(",");
                BulkResult result = new BulkResult();

                try {
                    String ticker      = parts[0].trim().toUpperCase();
                    String companyName = parts.length > 1 ? parts[1].trim() : ticker;
                    String sector      = parts.length > 2 ? parts[2].trim() : "Unknown";
                    String exchange    = parts.length > 3 ? parts[3].trim() : "NSE";

                    result.setTicker(ticker);

                    if (stockRepo.findByTicker(ticker).isPresent()) {
                        result.setStatus("already_exists");
                        result.setMessage("Ticker already registered");
                        skipped++;
                    } else {
                        Stock stock = Stock.builder()
                                .ticker(ticker)
                                .companyName(companyName)
                                .sector(sector)
                                .exchange(exchange)
                                .currency("INR")
                                .build();
                        stockRepo.save(stock);
                        result.setStatus("registered");
                        result.setMessage("Successfully registered");
                        registered++;
                    }
                } catch (Exception e) {
                    result.setTicker(parts.length > 0 ? parts[0] : "line-" + lineNum);
                    result.setStatus("failed");
                    result.setMessage("Parse error: " + e.getMessage());
                    failed++;
                }

                results.add(result);
            }

        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of(
                    "error", "Failed to read CSV: " + e.getMessage()
            ));
        }

        return ResponseEntity.ok(Map.of(
                "summary", Map.of(
                        "total",      results.size(),
                        "registered", registered,
                        "skipped",    skipped,
                        "failed",     failed
                ),
                "results", results
        ));
    }
}
