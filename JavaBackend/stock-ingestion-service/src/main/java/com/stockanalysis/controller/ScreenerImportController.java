package com.stockanalysis.controller;

import com.stockanalysis.service.ScreenerImportService;
import com.stockanalysis.service.ScreenerImportService.ImportResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/import")
@RequiredArgsConstructor
public class ScreenerImportController {

    private final ScreenerImportService importService;

    /**
     * Upload a Screener.in Excel file for a specific ticker.
     *
     * Usage:
     * curl -X POST http://localhost:8080/api/v1/import/screener/RELIANCE \
     *   -F "file=@Reliance_Industries.xlsx"
     */
    @PostMapping("/screener/{ticker}")
    public ResponseEntity<?> importScreener(
            @PathVariable String ticker,
            @RequestParam("file") MultipartFile file) {

        if (file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "File is empty"));
        }

        String filename = file.getOriginalFilename();
        if (filename == null || !filename.endsWith(".xlsx")) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Only .xlsx files are supported"));
        }

        log.info("Importing Screener file for {}: {}", ticker, filename);

        try {
            ImportResult result = importService.importFromFile(ticker.toUpperCase(), file);
            return ResponseEntity.ok(Map.of(
                    "ticker",            result.ticker,
                    "annual_income",     result.annualIncomeCount,
                    "quarterly_income",  result.quarterlyIncomeCount,
                    "balance_sheets",    result.balanceSheetCount,
                    "cash_flows",        result.cashFlowCount,
                    "ttm_computed",      result.ttmComputed,
                    "status",            "success"
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            log.error("Import failed for {}: {}", ticker, e.getMessage(), e);
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Import failed: " + e.getMessage()));
        }
    }
}
