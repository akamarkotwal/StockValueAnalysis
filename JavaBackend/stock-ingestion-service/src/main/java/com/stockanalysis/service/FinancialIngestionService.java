package com.stockanalysis.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.stockanalysis.client.FinEdgeApiClient;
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
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Function;

@Slf4j
@Service
@RequiredArgsConstructor
public class FinancialIngestionService {

    private final FinEdgeApiClient         yahooClient;
    private final StockRepository          stockRepo;
    private final IncomeStatementRepository incomeRepo;
    private final BalanceSheetRepository   balanceRepo;
    private final CashFlowRepository       cashFlowRepo;
    private final ValuationRatioRepository ratioRepo;

    // ── Entry point ──────────────────────────────────────────

    @Transactional
    public void ingestTicker(String ticker) {
        log.info("=== Starting ingestion for {} ===", ticker);

        Stock stock = stockRepo.findByTicker(ticker)
                .orElseThrow(() -> new IllegalArgumentException("Unknown ticker: " + ticker));

        // Yahoo quoteSummary — all financials in one call
        JsonNode root = yahooClient.getQuoteSummary(ticker)
                .blockOptional()
                .orElse(null);

        if (root == null || root.isMissingNode()) {
            log.warn("No quoteSummary data from Yahoo for {}", ticker);
            return;
        }

        // Yahoo wraps everything under quoteSummary.result[0]
        JsonNode result = root.path("quoteSummary").path("result");
        if (!result.isArray() || result.isEmpty()) {
            log.warn("Empty result array in Yahoo response for {}", ticker);
            return;
        }

        JsonNode data = result.get(0);

        processIncomeStatements(stock, data);
        processBalanceSheets(stock, data);
        processCashFlows(stock, data);
        processValuationRatios(stock, data);
        computeTtmIncome(stock);
        computeTtmCashFlow(stock);

        log.info("=== Ingestion complete for {} ===", ticker);
    }

    // ── Income Statements ────────────────────────────────────

    private void processIncomeStatements(Stock stock, JsonNode data) {
        // Quarterly
        JsonNode quarterly = data
                .path("incomeStatementHistoryQuarterly")
                .path("incomeStatementHistory");
        parseAndSaveIncome(stock, quarterly, "Q");

        // Annual
        JsonNode annual = data
                .path("incomeStatementHistory")
                .path("incomeStatementHistory");
        parseAndSaveIncome(stock, annual, "A");
    }

    private void parseAndSaveIncome(Stock stock, JsonNode periods, String pt) {
        if (periods.isMissingNode() || !periods.isArray()) return;

        for (JsonNode d : periods) {
            try {
                LocalDate endDate = parseDate(d, "endDate");
                if (endDate == null) continue;
                if (incomeRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, pt, endDate)) continue;

                // Yahoo wraps numbers as {"raw": 123456, "fmt": "123K"}
                BigDecimal revenue    = raw(d, "totalRevenue");
                BigDecimal grossProfit = raw(d, "grossProfit");
                BigDecimal ebitda     = raw(d, "ebitda");
                BigDecimal netIncome  = raw(d, "netIncome");
                BigDecimal eps        = raw(d, "dilutedEps");
                BigDecimal rdExp      = raw(d, "researchDevelopment");
                BigDecimal sgaExp     = raw(d, "sellingGeneralAdministrative");
                BigDecimal intExp     = raw(d, "interestExpense");

                incomeRepo.save(IncomeStatement.builder()
                        .stock(stock).periodType(pt).periodEndDate(endDate)
                        .revenue(revenue)
                        .grossProfit(grossProfit)
                        .grossMargin(safeDiv(grossProfit, revenue))
                        .ebitda(ebitda)
                        .ebitdaMargin(safeDiv(ebitda, revenue))
                        .netIncome(netIncome)
                        .netMargin(safeDiv(netIncome, revenue))
                        .epsDiluted(eps)
                        .rdExpense(rdExp)
                        .rdToRevenue(safeDiv(rdExp, revenue))
                        .sgaExpense(sgaExp)
                        .interestExpense(intExp)
                        .source("YAHOO")
                        .rawJson(d.toString())
                        .build());

                log.debug("Saved income: {} {} {}", stock.getTicker(), pt, endDate);

            } catch (Exception e) {
                log.warn("Skipping income record for {}: {}", stock.getTicker(), e.getMessage());
            }
        }
    }

    private void computeTtmIncome(Stock stock) {
        List<IncomeStatement> q4 = incomeRepo.findLatestQuarters(stock.getId(), 4);
        if (q4.size() < 4) return;

        LocalDate ttmDate = q4.get(0).getPeriodEndDate();
        if (incomeRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "TTM", ttmDate)) return;

        BigDecimal rev  = sum(q4, IncomeStatement::getRevenue);
        BigDecimal ebit = sum(q4, IncomeStatement::getEbitda);
        BigDecimal ni   = sum(q4, IncomeStatement::getNetIncome);
        BigDecimal eps  = sum(q4, IncomeStatement::getEpsDiluted);
        BigDecimal rd   = sum(q4, IncomeStatement::getRdExpense);

        incomeRepo.save(IncomeStatement.builder()
                .stock(stock).periodType("TTM").periodEndDate(ttmDate)
                .revenue(rev).ebitda(ebit).ebitdaMargin(safeDiv(ebit, rev))
                .netIncome(ni).netMargin(safeDiv(ni, rev)).epsDiluted(eps)
                .rdExpense(rd).rdToRevenue(safeDiv(rd, rev))
                .source("COMPUTED_TTM").build());

        log.info("TTM income computed for {} as of {}", stock.getTicker(), ttmDate);
    }

    // ── Balance Sheets ───────────────────────────────────────

    private void processBalanceSheets(Stock stock, JsonNode data) {
        JsonNode quarterly = data
                .path("balanceSheetHistoryQuarterly")
                .path("balanceSheetStatements");
        parseAndSaveBalance(stock, quarterly, "Q");

        JsonNode annual = data
                .path("balanceSheetHistory")
                .path("balanceSheetStatements");
        parseAndSaveBalance(stock, annual, "A");
    }

    private void parseAndSaveBalance(Stock stock, JsonNode periods, String pt) {
        if (periods.isMissingNode() || !periods.isArray()) return;

        for (JsonNode d : periods) {
            try {
                LocalDate endDate = parseDate(d, "endDate");
                if (endDate == null) continue;
                if (balanceRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, pt, endDate)) continue;

                BigDecimal totalAssets   = raw(d, "totalAssets");
                BigDecimal currentAssets = raw(d, "totalCurrentAssets");
                BigDecimal cash          = raw(d, "cash");
                BigDecimal totalLiab     = raw(d, "totalLiab");
                BigDecimal currentLiab   = raw(d, "totalCurrentLiabilities");
                BigDecimal longTermDebt  = raw(d, "longTermDebt");
                BigDecimal totalDebt     = raw(d, "shortLongTermDebtTotal");
                BigDecimal equity        = raw(d, "totalStockholderEquity");
                BigDecimal goodwill      = raw(d, "goodWill");
                BigDecimal intangibles   = raw(d, "intangibleAssets");
                Long sharesOut           = rawLong(d, "commonStockSharesOutstanding");

                BigDecimal bvps = (equity != null && sharesOut != null && sharesOut > 0)
                        ? equity.divide(BigDecimal.valueOf(sharesOut), 4, RoundingMode.HALF_UP)
                        : null;

                balanceRepo.save(BalanceSheet.builder()
                        .stock(stock).periodType(pt).periodEndDate(endDate)
                        .totalAssets(totalAssets).currentAssets(currentAssets)
                        .cashAndEquivalents(cash).totalLiabilities(totalLiab)
                        .currentLiabilities(currentLiab).longTermDebt(longTermDebt)
                        .totalDebt(totalDebt).shareholdersEquity(equity)
                        .bookValuePerShare(bvps).goodwill(goodwill)
                        .intangibleAssets(intangibles).sharesOutstanding(sharesOut)
                        .currentRatio(safeDiv(currentAssets, currentLiab))
                        .debtToEquity(safeDiv(totalDebt, equity))
                        .debtToAssets(safeDiv(totalDebt, totalAssets))
                        .source("YAHOO").rawJson(d.toString()).build());

                log.debug("Saved balance sheet: {} {} {}", stock.getTicker(), pt, endDate);

            } catch (Exception e) {
                log.warn("Skipping balance sheet for {}: {}", stock.getTicker(), e.getMessage());
            }
        }
    }

    // ── Cash Flows ───────────────────────────────────────────

    private void processCashFlows(Stock stock, JsonNode data) {
        JsonNode quarterly = data
                .path("cashflowStatementHistoryQuarterly")
                .path("cashflowStatements");
        parseAndSaveCashFlow(stock, quarterly, "Q");

        JsonNode annual = data
                .path("cashflowStatementHistory")
                .path("cashflowStatements");
        parseAndSaveCashFlow(stock, annual, "A");
    }

    private void parseAndSaveCashFlow(Stock stock, JsonNode periods, String pt) {
        if (periods.isMissingNode() || !periods.isArray()) return;

        for (JsonNode d : periods) {
            try {
                LocalDate endDate = parseDate(d, "endDate");
                if (endDate == null) continue;
                if (cashFlowRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, pt, endDate)) continue;

                BigDecimal ocf   = raw(d, "totalCashFromOperatingActivities");
                BigDecimal capex = raw(d, "capitalExpenditures");
                BigDecimal fcf   = (ocf != null && capex != null) ? ocf.add(capex) : ocf;
                BigDecimal divs  = raw(d, "dividendsPaid");
                BigDecimal repurchases = raw(d, "repurchaseOfStock");

                cashFlowRepo.save(CashFlowStatement.builder()
                        .stock(stock).periodType(pt).periodEndDate(endDate)
                        .operatingCashFlow(ocf).capitalExpenditure(capex)
                        .freeCashFlow(fcf).dividendsPaid(divs)
                        .shareRepurchases(repurchases)
                        .source("YAHOO").rawJson(d.toString()).build());

                log.debug("Saved cash flow: {} {} {}", stock.getTicker(), pt, endDate);

            } catch (Exception e) {
                log.warn("Skipping cash flow for {}: {}", stock.getTicker(), e.getMessage());
            }
        }
    }

    private void computeTtmCashFlow(Stock stock) {
        List<CashFlowStatement> q4 = cashFlowRepo.findLatestQuarters(stock.getId(), 4);
        if (q4.size() < 4) return;

        LocalDate ttmDate = q4.get(0).getPeriodEndDate();
        if (cashFlowRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "TTM", ttmDate)) return;

        BigDecimal ocf   = sum(q4, CashFlowStatement::getOperatingCashFlow);
        BigDecimal capex = sum(q4, CashFlowStatement::getCapitalExpenditure);

        cashFlowRepo.save(CashFlowStatement.builder()
                .stock(stock).periodType("TTM").periodEndDate(ttmDate)
                .operatingCashFlow(ocf).capitalExpenditure(capex)
                .freeCashFlow(ocf != null ? ocf.add(capex != null ? capex : BigDecimal.ZERO) : null)
                .dividendsPaid(sum(q4, CashFlowStatement::getDividendsPaid))
                .shareRepurchases(sum(q4, CashFlowStatement::getShareRepurchases))
                .source("COMPUTED_TTM").build());

        log.info("TTM cashflow computed for {} as of {}", stock.getTicker(), ttmDate);
    }

    // ── Valuation Ratios ─────────────────────────────────────

    private void processValuationRatios(Stock stock, JsonNode data) {
        JsonNode fin  = data.path("financialData");
        JsonNode stats = data.path("defaultKeyStatistics");

        OffsetDateTime ts = LocalDate.now().atStartOfDay().atOffset(ZoneOffset.UTC);
        ratioRepo.deleteByStockAndTime(stock, ts);

        ratioRepo.save(ValuationRatio.builder()
                .time(ts).stock(stock)
                .peRatio(raw(stats, "trailingPE"))
                .pbRatio(raw(stats, "priceToBook"))
                .psRatio(raw(stats, "priceToSalesTrailing12Months"))
                .pegRatio(raw(stats, "pegRatio"))
                .evToEbitda(raw(stats, "enterpriseToEbitda"))
                .dividendYield(raw(stats, "dividendYield"))
                .roe(raw(fin,   "returnOnEquity"))
                .roa(raw(fin,   "returnOnAssets"))
                .build());

        log.debug("Valuation ratios saved for {} as of {}", stock.getTicker(), ts);
    }

    // ── Yahoo JSON helpers ───────────────────────────────────

    /**
     * Yahoo wraps numbers as {"raw": 123456789, "fmt": "123M"}
     * We always read the "raw" field for precision.
     */
    private BigDecimal raw(JsonNode node, String field) {
        JsonNode n = node.path(field).path("raw");
        if (n.isMissingNode() || n.isNull()) return null;
        try {
            return new BigDecimal(n.asText());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long rawLong(JsonNode node, String field) {
        JsonNode n = node.path(field).path("raw");
        if (n.isMissingNode() || n.isNull()) return null;
        try { return n.asLong(); } catch (Exception e) { return null; }
    }

    /**
     * Yahoo date fields look like {"raw": 1704067200, "fmt": "2023-12-31"}
     * We read "fmt" for easy parsing.
     */
    private LocalDate parseDate(JsonNode node, String field) {
        try {
            String fmt = node.path(field).path("fmt").asText("");
            return fmt.isEmpty() ? null : LocalDate.parse(fmt);
        } catch (Exception e) {
            return null;
        }
    }

    // ── Math helpers ─────────────────────────────────────────

    private BigDecimal safeDiv(BigDecimal num, BigDecimal den) {
        if (num == null || den == null || den.compareTo(BigDecimal.ZERO) == 0) return null;
        return num.divide(den, 6, RoundingMode.HALF_UP);
    }

    private <T> BigDecimal sum(List<T> items, Function<T, BigDecimal> getter) {
        return items.stream()
                .map(getter)
                .filter(v -> v != null)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}