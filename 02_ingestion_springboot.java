// ============================================================
//  Spring Boot — Financial Data Ingestion Layer
//  Single file showing all key classes. In a real project,
//  split into separate files per package.
// ============================================================

// ── DEPENDENCIES (pom.xml) ───────────────────────────────────
// spring-boot-starter-web
// spring-boot-starter-data-jpa
// spring-boot-starter-webflux        (WebClient)
// spring-boot-starter-quartz         (scheduled jobs)
// postgresql
// jackson-databind
// lombok
// ────────────────────────────────────────────────────────────


// ════════════════════════════════════════════════════════════
// PACKAGE: com.stockanalysis.domain
// ════════════════════════════════════════════════════════════

package com.stockanalysis.domain;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

@Entity @Table(name = "stocks")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class Stock {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 10)
    private String ticker;

    @Column(name = "company_name", nullable = false)
    private String companyName;

    private String sector;
    private String industry;
    private String exchange;

    @Column(length = 10)
    private String currency = "USD";

    @Column(name = "is_active")
    private boolean active = true;

    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}


@Entity @Table(name = "income_statements",
    uniqueConstraints = @UniqueConstraint(columnNames = {"stock_id","period_type","period_end_date"}))
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class IncomeStatement {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_id", nullable = false)
    private Stock stock;

    @Column(name = "period_type", length = 10)
    private String periodType;          // Q | A | TTM

    @Column(name = "period_end_date")
    private LocalDate periodEndDate;

    private Integer fiscalYear;
    private Integer fiscalQuarter;

    private BigDecimal revenue;
    private BigDecimal revenueGrowthYoy;
    private BigDecimal grossProfit;
    private BigDecimal grossMargin;
    private BigDecimal ebitda;
    private BigDecimal ebitdaMargin;
    private BigDecimal netIncome;
    private BigDecimal netMargin;
    private BigDecimal epsDiluted;
    private BigDecimal epsGrowthYoy;
    private BigDecimal rdExpense;
    private BigDecimal rdToRevenue;

    private String source;

    @Column(columnDefinition = "jsonb")
    private String rawJson;

    @Column(name = "created_at", updatable = false)
    private OffsetDateTime createdAt = OffsetDateTime.now();
}


@Entity @Table(name = "valuation_ratios")
@Data @NoArgsConstructor @AllArgsConstructor @Builder
public class ValuationRatio {
    @Id
    @Column(name = "time")
    private OffsetDateTime time;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "stock_id")
    private Stock stock;

    private BigDecimal price;
    private BigDecimal marketCap;
    private BigDecimal peRatio;
    private BigDecimal pbRatio;
    private BigDecimal psRatio;
    private BigDecimal pegRatio;
    private BigDecimal evToEbitda;
    private BigDecimal priceToFcf;
    private BigDecimal dividendYield;
    private BigDecimal roe;
    private BigDecimal roic;
}


// ════════════════════════════════════════════════════════════
// PACKAGE: com.stockanalysis.repository
// ════════════════════════════════════════════════════════════

package com.stockanalysis.repository;

import com.stockanalysis.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface StockRepository extends JpaRepository<Stock, Long> {
    Optional<Stock> findByTicker(String ticker);
    List<Stock> findByActiveTrue();
}

public interface IncomeStatementRepository extends JpaRepository<IncomeStatement, Long> {

    @Query("""
        SELECT i FROM IncomeStatement i
        WHERE i.stock.ticker = :ticker
          AND i.periodType = :periodType
        ORDER BY i.periodEndDate DESC
        LIMIT :limit
    """)
    List<IncomeStatement> findLatest(
        @Param("ticker") String ticker,
        @Param("periodType") String periodType,
        @Param("limit") int limit
    );

    boolean existsByStockAndPeriodTypeAndPeriodEndDate(
        Stock stock, String periodType, LocalDate periodEndDate);
}


// ════════════════════════════════════════════════════════════
// PACKAGE: com.stockanalysis.client  (FMP API DTO)
// ════════════════════════════════════════════════════════════

package com.stockanalysis.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import java.math.BigDecimal;
import java.util.List;

/** Maps Financial Modeling Prep /income-statement response */
@Data
public class FmpIncomeStatementResponse {
    private String symbol;
    private List<FmpIncomeStatementItem> data;

    @Data
    public static class FmpIncomeStatementItem {
        private String date;
        private String period;            // "Q1", "Q2", "FY"
        private BigDecimal revenue;
        private BigDecimal grossProfit;
        private BigDecimal ebitda;
        @JsonProperty("netIncome")
        private BigDecimal netIncome;
        @JsonProperty("epsdiluted")
        private BigDecimal epsDiluted;
        @JsonProperty("researchAndDevelopmentExpenses")
        private BigDecimal rdExpense;
        @JsonProperty("grossProfitRatio")
        private BigDecimal grossMargin;
        @JsonProperty("ebitdaratio")
        private BigDecimal ebitdaMargin;
        @JsonProperty("netIncomeRatio")
        private BigDecimal netMargin;
    }
}

/** Maps Financial Modeling Prep /key-metrics response for ratios */
@Data
public class FmpKeyMetricsResponse {
    private String symbol;
    private List<FmpKeyMetricsItem> data;

    @Data
    public static class FmpKeyMetricsItem {
        private String date;
        private BigDecimal peRatio;
        private BigDecimal pbRatio;
        private BigDecimal psRatio;
        private BigDecimal pegRatio;
        @JsonProperty("enterpriseValueOverEBITDA")
        private BigDecimal evToEbitda;
        private BigDecimal priceToFreeCashFlowsRatio;
        private BigDecimal dividendYield;
        private BigDecimal roe;
        private BigDecimal roic;
        private BigDecimal bookValuePerShare;
        private BigDecimal freeCashFlowPerShare;
    }
}


// ════════════════════════════════════════════════════════════
// PACKAGE: com.stockanalysis.client  (API WebClient)
// ════════════════════════════════════════════════════════════

package com.stockanalysis.client;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Component
public class FmpApiClient {

    private final WebClient webClient;
    private final String apiKey;

    public FmpApiClient(
        WebClient.Builder builder,
        @Value("${fmp.api.base-url:https://financialmodelingprep.com/api/v3}") String baseUrl,
        @Value("${fmp.api.key}") String apiKey
    ) {
        this.webClient = builder.baseUrl(baseUrl).build();
        this.apiKey = apiKey;
    }

    public Mono<FmpIncomeStatementResponse> getIncomeStatements(String ticker, String period, int limit) {
        return webClient.get()
            .uri(u -> u.path("/income-statement/{ticker}")
                .queryParam("period", period)   // "quarter" or "annual"
                .queryParam("limit", limit)
                .queryParam("apikey", apiKey)
                .build(ticker))
            .retrieve()
            .bodyToMono(FmpIncomeStatementResponse.class)
            .onErrorResume(ex -> {
                System.err.println("FMP income-statement error for " + ticker + ": " + ex.getMessage());
                return Mono.empty();
            });
    }

    public Mono<FmpKeyMetricsResponse> getKeyMetrics(String ticker, String period, int limit) {
        return webClient.get()
            .uri(u -> u.path("/key-metrics/{ticker}")
                .queryParam("period", period)
                .queryParam("limit", limit)
                .queryParam("apikey", apiKey)
                .build(ticker))
            .retrieve()
            .bodyToMono(FmpKeyMetricsResponse.class)
            .onErrorResume(ex -> {
                System.err.println("FMP key-metrics error for " + ticker + ": " + ex.getMessage());
                return Mono.empty();
            });
    }
}


// ════════════════════════════════════════════════════════════
// PACKAGE: com.stockanalysis.service  (Ingestion Service)
// ════════════════════════════════════════════════════════════

package com.stockanalysis.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockanalysis.client.*;
import com.stockanalysis.domain.*;
import com.stockanalysis.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class FinancialIngestionService {

    private final FmpApiClient fmpClient;
    private final StockRepository stockRepo;
    private final IncomeStatementRepository incomeRepo;
    private final ObjectMapper objectMapper;

    /**
     * Full ingestion for one ticker: income statements + key metrics ratios.
     * Call this from the scheduler or an admin REST endpoint.
     */
    @Transactional
    public void ingestTicker(String ticker) {
        log.info("Starting ingestion for {}", ticker);

        Stock stock = stockRepo.findByTicker(ticker)
            .orElseThrow(() -> new IllegalArgumentException("Unknown ticker: " + ticker));

        ingestIncomeStatements(stock, "quarter", 20);
        ingestIncomeStatements(stock, "annual",  10);
        ingestKeyMetrics(stock, "quarter", 20);

        log.info("Ingestion complete for {}", ticker);
    }

    // ── Income statements ────────────────────────────────────

    private void ingestIncomeStatements(Stock stock, String period, int limit) {
        fmpClient.getIncomeStatements(stock.getTicker(), period, limit)
            .blockOptional()
            .ifPresent(response -> saveIncomeStatements(stock, response, period));
    }

    private void saveIncomeStatements(
        Stock stock,
        FmpIncomeStatementResponse response,
        String period
    ) {
        if (response.getData() == null) return;

        String periodType = "annual".equals(period) ? "A" : "Q";

        for (var item : response.getData()) {
            LocalDate endDate = LocalDate.parse(item.getDate());

            if (incomeRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, periodType, endDate)) {
                log.debug("Already have {} {} {}, skipping", stock.getTicker(), periodType, endDate);
                continue;
            }

            IncomeStatement stmt = IncomeStatement.builder()
                .stock(stock)
                .periodType(periodType)
                .periodEndDate(endDate)
                .revenue(item.getRevenue())
                .grossProfit(item.getGrossProfit())
                .grossMargin(item.getGrossMargin())
                .ebitda(item.getEbitda())
                .ebitdaMargin(item.getEbitdaMargin())
                .netIncome(item.getNetIncome())
                .netMargin(item.getNetMargin())
                .epsDiluted(item.getEpsDiluted())
                .rdExpense(item.getRdExpense())
                .rdToRevenue(safeDiv(item.getRdExpense(), item.getRevenue()))
                .source("FMP")
                .rawJson(toJson(item))
                .build();

            incomeRepo.save(stmt);
        }

        // Compute TTM (trailing twelve months) by summing last 4 quarters
        computeAndSaveTtm(stock);
    }

    /**
     * TTM = sum of the last 4 quarterly values for flow items.
     * Margins are recomputed from TTM totals — not averaged.
     */
    private void computeAndSaveTtm(Stock stock) {
        List<IncomeStatement> lastFourQ = incomeRepo.findLatest(stock.getTicker(), "Q", 4);
        if (lastFourQ.size() < 4) return;

        BigDecimal ttmRevenue    = sum(lastFourQ, IncomeStatement::getRevenue);
        BigDecimal ttmEbitda     = sum(lastFourQ, IncomeStatement::getEbitda);
        BigDecimal ttmNetIncome  = sum(lastFourQ, IncomeStatement::getNetIncome);
        BigDecimal ttmEps        = sum(lastFourQ, IncomeStatement::getEpsDiluted);

        LocalDate ttmDate = lastFourQ.get(0).getPeriodEndDate();

        if (incomeRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "TTM", ttmDate)) return;

        IncomeStatement ttm = IncomeStatement.builder()
            .stock(stock)
            .periodType("TTM")
            .periodEndDate(ttmDate)
            .revenue(ttmRevenue)
            .ebitda(ttmEbitda)
            .ebitdaMargin(safeDiv(ttmEbitda, ttmRevenue))
            .netIncome(ttmNetIncome)
            .netMargin(safeDiv(ttmNetIncome, ttmRevenue))
            .epsDiluted(ttmEps)
            .source("COMPUTED_TTM")
            .build();

        incomeRepo.save(ttm);
        log.info("Saved TTM income for {} as of {}", stock.getTicker(), ttmDate);
    }

    // ── Key metrics / ratios ─────────────────────────────────

    private void ingestKeyMetrics(Stock stock, String period, int limit) {
        fmpClient.getKeyMetrics(stock.getTicker(), period, limit)
            .blockOptional()
            .ifPresent(response -> saveKeyMetrics(stock, response));
    }

    private void saveKeyMetrics(Stock stock, FmpKeyMetricsResponse response) {
        if (response.getData() == null) return;

        for (var item : response.getData()) {
            OffsetDateTime ts = LocalDate.parse(item.getDate()).atStartOfDay()
                .atOffset(java.time.ZoneOffset.UTC);

            ValuationRatio ratio = ValuationRatio.builder()
                .time(ts)
                .stock(stock)
                .peRatio(item.getPeRatio())
                .pbRatio(item.getPbRatio())
                .psRatio(item.getPsRatio())
                .pegRatio(item.getPegRatio())
                .evToEbitda(item.getEvToEbitda())
                .priceToFcf(item.getPriceToFreeCashFlowsRatio())
                .dividendYield(item.getDividendYield())
                .roe(item.getRoe())
                .roic(item.getRoic())
                .build();

            // upsert pattern — use saveAndFlush with merge in real code
            // valRatioRepo.save(ratio);
        }
    }

    // ── Helpers ──────────────────────────────────────────────

    private BigDecimal safeDiv(BigDecimal numerator, BigDecimal denominator) {
        if (numerator == null || denominator == null || denominator.compareTo(BigDecimal.ZERO) == 0)
            return null;
        return numerator.divide(denominator, 6, RoundingMode.HALF_UP);
    }

    private BigDecimal sum(
        List<IncomeStatement> stmts,
        java.util.function.Function<IncomeStatement, BigDecimal> getter
    ) {
        return stmts.stream()
            .map(getter)
            .filter(v -> v != null)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String toJson(Object obj) {
        try { return objectMapper.writeValueAsString(obj); }
        catch (Exception e) { return "{}"; }
    }
}


// ════════════════════════════════════════════════════════════
// PACKAGE: com.stockanalysis.scheduler
// ════════════════════════════════════════════════════════════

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
    private final StockRepository stockRepo;

    /**
     * Quarterly financial statement refresh — every Monday at 06:00 UTC.
     * Idempotent: skips records that already exist for the period.
     */
    @Scheduled(cron = "0 0 6 * * MON", zone = "UTC")
    public void refreshQuarterlyStatements() {
        log.info("=== Quarterly ingestion job started ===");
        stockRepo.findByActiveTrue().forEach(stock -> {
            try {
                ingestionService.ingestTicker(stock.getTicker());
                Thread.sleep(500);          // respect API rate limit (FMP free: 250 req/day)
            } catch (Exception e) {
                log.error("Ingestion failed for {}: {}", stock.getTicker(), e.getMessage());
            }
        });
        log.info("=== Quarterly ingestion job finished ===");
    }

    /**
     * Daily ratio refresh — every weekday at 18:00 UTC (after US market close).
     */
    @Scheduled(cron = "0 0 18 * * MON-FRI", zone = "UTC")
    public void refreshDailyRatios() {
        log.info("=== Daily ratio refresh started ===");
        stockRepo.findByActiveTrue().forEach(stock -> {
            try {
                // Only refresh ratios (price-based) daily
                ingestionService.ingestTicker(stock.getTicker());
                Thread.sleep(300);
            } catch (Exception e) {
                log.error("Ratio refresh failed for {}: {}", stock.getTicker(), e.getMessage());
            }
        });
    }
}


// ════════════════════════════════════════════════════════════
// PACKAGE: com.stockanalysis.controller  (Admin REST API)
// ════════════════════════════════════════════════════════════

package com.stockanalysis.controller;

import com.stockanalysis.service.FinancialIngestionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/ingestion")
@RequiredArgsConstructor
public class IngestionController {

    private final FinancialIngestionService ingestionService;

    /** Trigger ingestion for a single ticker on demand */
    @PostMapping("/ticker/{ticker}")
    public ResponseEntity<Map<String, String>> ingestOne(@PathVariable String ticker) {
        ingestionService.ingestTicker(ticker.toUpperCase());
        return ResponseEntity.ok(Map.of(
            "status", "queued",
            "ticker", ticker.toUpperCase()
        ));
    }

    /** Trigger bulk ingestion for a list of tickers */
    @PostMapping("/bulk")
    public ResponseEntity<Map<String, Object>> ingestBulk(@RequestBody List<String> tickers) {
        tickers.forEach(t -> ingestionService.ingestTicker(t.toUpperCase()));
        return ResponseEntity.ok(Map.of(
            "status", "queued",
            "count", tickers.size()
        ));
    }
}


// ════════════════════════════════════════════════════════════
// application.yml  (key properties)
// ════════════════════════════════════════════════════════════

/*
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/stockanalysis
    username: ${DB_USER}
    password: ${DB_PASS}
  jpa:
    hibernate:
      ddl-auto: validate          # schema managed by Flyway/Liquibase
    properties:
      hibernate:
        dialect: org.hibernate.dialect.PostgreSQLDialect
  scheduling:
    enabled: true

fmp:
  api:
    base-url: https://financialmodelingprep.com/api/v3
    key: ${FMP_API_KEY}
*/
