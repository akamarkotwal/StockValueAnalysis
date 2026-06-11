package com.stockanalysis.controller;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.util.Map;

/**
 * Triggers the Python feature pipeline and ANN prediction
 * for a given ticker after Excel import.
 *
 * POST /api/v1/analysis/pipeline/{ticker}
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/analysis")
public class PipelineController {

    @Value("${ml.python.path:python}")
    private String pythonPath;

    @Value("${ml.pipeline.script:C:/Users/91976/Documents/StockValueAnlysis/PythonML/feature_pipeline.py}")
    private String pipelineScript;

    @PostMapping("/pipeline/{ticker}")
    public ResponseEntity<?> runPipeline(@PathVariable String ticker) {
        log.info("[Pipeline] Running feature pipeline for {}", ticker);

        try {
            // Run: python feature_pipeline.py single RELIANCE
            ProcessBuilder pb = new ProcessBuilder(
                    pythonPath, pipelineScript, "single", ticker.toUpperCase()
            );
            pb.redirectErrorStream(true);
            Process process = pb.start();

            // Capture output
            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                    log.info("[Pipeline] {}", line);
                }
            }

            int exitCode = process.waitFor();

            if (exitCode == 0) {
                log.info("[Pipeline] Completed for {} — exit code 0", ticker);
                return ResponseEntity.ok(Map.of(
                        "ticker",  ticker,
                        "status",  "success",
                        "message", "Feature pipeline completed",
                        "output",  output.toString().trim()
                ));
            } else {
                log.error("[Pipeline] Failed for {} — exit code {}", ticker, exitCode);
                return ResponseEntity.status(500).body(Map.of(
                        "ticker",  ticker,
                        "status",  "error",
                        "message", "Pipeline failed with exit code " + exitCode,
                        "output",  output.toString().trim()
                ));
            }

        } catch (Exception e) {
            log.error("[Pipeline] Exception for {}: {}", ticker, e.getMessage());
            return ResponseEntity.status(500).body(Map.of(
                    "ticker",  ticker,
                    "status",  "error",
                    "message", e.getMessage()
            ));
        }
    }
}
