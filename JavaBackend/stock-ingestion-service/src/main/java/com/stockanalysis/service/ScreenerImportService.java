package com.stockanalysis.service;

import com.stockanalysis.domain.*;
import com.stockanalysis.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Imports Screener.in Excel exports into the DB.
 *
 * Screener.in Data Sheet layout (all values in INR Crore):
 *   Row 0  : COMPANY NAME
 *   Row 14 : "PROFIT & LOSS" header
 *   Row 15 : Annual Report Dates   (cols 1–10)
 *   Row 16 : Sales
 *   Row 17 : Raw Material Cost
 *   Row 21 : Employee Cost
 *   Row 22 : Selling and admin
 *   Row 24 : Other Income
 *   Row 25 : Depreciation
 *   Row 26 : Interest
 *   Row 27 : Profit before tax
 *   Row 28 : Tax
 *   Row 29 : Net profit
 *   Row 39 : "Quarters" header
 *   Row 40 : Quarterly Report Dates
 *   Row 41 : Sales (quarterly)
 *   Row 42 : Expenses (quarterly)
 *   Row 43 : Other Income
 *   Row 44 : Depreciation
 *   Row 45 : Interest
 *   Row 46 : Profit before tax
 *   Row 47 : Tax
 *   Row 48 : Net profit
 *   Row 49 : Operating Profit
 *   Row 54 : "BALANCE SHEET" header
 *   Row 55 : BS Report Dates
 *   Row 56 : Equity Share Capital
 *   Row 57 : Reserves
 *   Row 58 : Borrowings (total debt)
 *   Row 59 : Other Liabilities
 *   Row 60 : Total (Liabilities side)
 *   Row 61 : Net Block (fixed assets)
 *   Row 63 : Investments
 *   Row 64 : Other Assets
 *   Row 66 : Receivables
 *   Row 68 : Cash & Bank
 *   Row 69 : No. of Equity Shares
 *   Row 79 : "CASH FLOW" header
 *   Row 80 : CF Report Dates
 *   Row 81 : Cash from Operating Activity
 *   Row 82 : Cash from Investing Activity
 *   Row 83 : Cash from Financing Activity
 *
 * NOTE: All monetary values are in INR Crore.
 *       1 Crore = 10,000,000 (10^7)
 *       We store as absolute INR values (multiply by 10,000,000).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScreenerImportService {

    private static final BigDecimal CRORE = new BigDecimal("10000000"); // 1 Crore = 10^7

    private final StockRepository          stockRepo;
    private final IncomeStatementRepository incomeRepo;
    private final BalanceSheetRepository   balanceRepo;
    private final CashFlowRepository       cashFlowRepo;

    // ── Public entry points ──────────────────────────────────

    /**
     * Import from uploaded MultipartFile (used by REST controller).
     */
    @Transactional
    public ImportResult importFromFile(String ticker, MultipartFile file) throws Exception {
        try (InputStream is = file.getInputStream();
             Workbook wb = new XSSFWorkbook(is)) {
            return doImport(ticker, wb);
        }
    }

    /**
     * Import from file path (used for local testing).
     */
    @Transactional
    public ImportResult importFromPath(String ticker, String filePath) throws Exception {
        try (InputStream is = new java.io.FileInputStream(filePath);
             Workbook wb = new XSSFWorkbook(is)) {
            return doImport(ticker, wb);
        }
    }

    // ── Core import logic ────────────────────────────────────

    private ImportResult doImport(String ticker, Workbook wb) {
        ImportResult result = new ImportResult(ticker);

        Stock stock = stockRepo.findByTicker(ticker)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Ticker not registered: " + ticker +
                        ". POST /api/v1/stocks first."));

        Sheet dataSheet = wb.getSheet("Data Sheet");
        if (dataSheet == null) {
            throw new IllegalArgumentException("No 'Data Sheet' found in Excel file.");
        }

        // Read all rows into a simple list for easy access
        List<List<Object>> rows = readAllRows(dataSheet);

        // Import each section
        result.annualIncomeCount   = importAnnualIncome(stock, rows);
        result.quarterlyIncomeCount = importQuarterlyIncome(stock, rows);
        result.balanceSheetCount   = importBalanceSheets(stock, rows);
        result.cashFlowCount       = importCashFlows(stock, rows);
        result.ttmComputed         = computeTtm(stock);

        log.info("Import complete for {}: annual_income={}, quarterly_income={}, " +
                 "balance_sheets={}, cash_flows={}, ttm={}",
                 ticker, result.annualIncomeCount, result.quarterlyIncomeCount,
                 result.balanceSheetCount, result.cashFlowCount, result.ttmComputed);

        return result;
    }

    // ── Annual Income Statements (rows 15–29) ────────────────

    private int importAnnualIncome(Stock stock, List<List<Object>> rows) {
        List<LocalDate> dates = parseDates(rows.get(15), 1);
        int saved = 0;

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            if (incomeRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "A", date)) continue;

            try {
                BigDecimal revenue    = crore(rows.get(16), i + 1);
                BigDecimal empCost    = crore(rows.get(21), i + 1);
                BigDecimal sgaExp     = crore(rows.get(22), i + 1);
                BigDecimal otherInc   = crore(rows.get(24), i + 1);
                BigDecimal deprec     = crore(rows.get(25), i + 1);
                BigDecimal interest   = crore(rows.get(26), i + 1);
                BigDecimal pbt        = crore(rows.get(27), i + 1);
                BigDecimal tax        = crore(rows.get(28), i + 1);
                BigDecimal netIncome  = crore(rows.get(29), i + 1);

                // EBITDA = PBT + Depreciation + Interest - Other Income
                BigDecimal ebitda = safeAdd(safeAdd(pbt, deprec), interest);
                if (otherInc != null && ebitda != null) {
                    ebitda = ebitda.subtract(otherInc);
                }

                incomeRepo.save(IncomeStatement.builder()
                        .stock(stock)
                        .periodType("A")
                        .periodEndDate(date)
                        .revenue(revenue)
                        .ebitda(ebitda)
                        .ebitdaMargin(safeDiv(ebitda, revenue))
                        .netIncome(netIncome)
                        .netMargin(safeDiv(netIncome, revenue))
                        .sgaExpense(sgaExp)
                        .interestExpense(interest)
                        .source("SCREENER")
                        .build());
                saved++;
            } catch (Exception e) {
                log.warn("Skipping annual income {} {}: {}", stock.getTicker(), date, e.getMessage());
            }
        }
        return saved;
    }

    // ── Quarterly Income Statements (rows 40–49) ─────────────

    private int importQuarterlyIncome(Stock stock, List<List<Object>> rows) {
        List<LocalDate> dates = parseDates(rows.get(40), 1);
        int saved = 0;

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            if (incomeRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "Q", date)) continue;

            try {
                BigDecimal revenue   = crore(rows.get(41), i + 1);
                BigDecimal expenses  = crore(rows.get(42), i + 1);
                BigDecimal otherInc  = crore(rows.get(43), i + 1);
                BigDecimal deprec    = crore(rows.get(44), i + 1);
                BigDecimal interest  = crore(rows.get(45), i + 1);
                BigDecimal pbt       = crore(rows.get(46), i + 1);
                BigDecimal tax       = crore(rows.get(47), i + 1);
                BigDecimal netIncome = crore(rows.get(48), i + 1);
                BigDecimal ebitda    = crore(rows.get(49), i + 1); // Operating Profit row

                // Gross profit = Revenue - Expenses
                BigDecimal grossProfit = (revenue != null && expenses != null)
                        ? revenue.subtract(expenses) : null;

                incomeRepo.save(IncomeStatement.builder()
                        .stock(stock)
                        .periodType("Q")
                        .periodEndDate(date)
                        .revenue(revenue)
                        .grossProfit(grossProfit)
                        .grossMargin(safeDiv(grossProfit, revenue))
                        .ebitda(ebitda)
                        .ebitdaMargin(safeDiv(ebitda, revenue))
                        .netIncome(netIncome)
                        .netMargin(safeDiv(netIncome, revenue))
                        .interestExpense(interest)
                        .source("SCREENER")
                        .build());
                saved++;
            } catch (Exception e) {
                log.warn("Skipping quarterly income {} {}: {}", stock.getTicker(), date, e.getMessage());
            }
        }
        return saved;
    }

    // ── Balance Sheets (rows 55–69) ──────────────────────────

    private int importBalanceSheets(Stock stock, List<List<Object>> rows) {
        List<LocalDate> dates = parseDates(rows.get(55), 1);
        int saved = 0;

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            if (balanceRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "A", date)) continue;

            try {
                BigDecimal equityCapital = crore(rows.get(56), i + 1);
                BigDecimal reserves      = crore(rows.get(57), i + 1);
                BigDecimal borrowings    = crore(rows.get(58), i + 1);
                BigDecimal otherLiab     = crore(rows.get(59), i + 1);
                BigDecimal totalAssets   = crore(rows.get(60), i + 1);
                BigDecimal netBlock      = crore(rows.get(61), i + 1);
                BigDecimal investments   = crore(rows.get(63), i + 1);
                BigDecimal otherAssets   = crore(rows.get(64), i + 1);
                BigDecimal receivables   = crore(rows.get(66), i + 1);
                BigDecimal cash          = crore(rows.get(68), i + 1);
                Long sharesOut           = longVal(rows.get(69), i + 1);

                // Shareholders equity = Equity Capital + Reserves
                BigDecimal equity = safeAdd(equityCapital, reserves);

                // Current assets approximation = cash + receivables
                BigDecimal currentAssets = safeAdd(cash, receivables);

                // Current liabilities approximation = Other Liabilities
                BigDecimal currentLiab = otherLiab;

                // Book value per share
                BigDecimal bvps = (equity != null && sharesOut != null && sharesOut > 0)
                        ? equity.divide(BigDecimal.valueOf(sharesOut), 4, RoundingMode.HALF_UP)
                        : null;

                balanceRepo.save(BalanceSheet.builder()
                        .stock(stock)
                        .periodType("A")
                        .periodEndDate(date)
                        .totalAssets(totalAssets)
                        .currentAssets(currentAssets)
                        .cashAndEquivalents(cash)
                        .totalDebt(borrowings)
                        .longTermDebt(borrowings)
                        .shareholdersEquity(equity)
                        .bookValuePerShare(bvps)
                        .sharesOutstanding(sharesOut)
                        .currentRatio(safeDiv(currentAssets, currentLiab))
                        .debtToEquity(safeDiv(borrowings, equity))
                        .debtToAssets(safeDiv(borrowings, totalAssets))
                        .source("SCREENER")
                        .build());
                saved++;
            } catch (Exception e) {
                log.warn("Skipping balance sheet {} {}: {}", stock.getTicker(), date, e.getMessage());
            }
        }
        return saved;
    }

    // ── Cash Flows (rows 80–83) ──────────────────────────────

    private int importCashFlows(Stock stock, List<List<Object>> rows) {
        List<LocalDate> dates = parseDates(rows.get(80), 1);
        int saved = 0;

        for (int i = 0; i < dates.size(); i++) {
            LocalDate date = dates.get(i);
            if (cashFlowRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "A", date)) continue;

            try {
                BigDecimal ocf      = crore(rows.get(81), i + 1);
                BigDecimal icf      = crore(rows.get(82), i + 1);
                BigDecimal fcf_flow = crore(rows.get(83), i + 1);

                // FCF = Operating CF + Investing CF (investing is negative for capex)
                BigDecimal fcf = safeAdd(ocf, icf);

                cashFlowRepo.save(CashFlowStatement.builder()
                        .stock(stock)
                        .periodType("A")
                        .periodEndDate(date)
                        .operatingCashFlow(ocf)
                        .capitalExpenditure(icf)   // investing CF as proxy for capex
                        .freeCashFlow(fcf)
                        .source("SCREENER")
                        .build());
                saved++;
            } catch (Exception e) {
                log.warn("Skipping cash flow {} {}: {}", stock.getTicker(), date, e.getMessage());
            }
        }
        return saved;
    }

    // ── TTM Computation ──────────────────────────────────────

    private boolean computeTtm(Stock stock) {
        List<IncomeStatement> q4 = incomeRepo.findLatestQuarters(stock.getId(), 4);
        if (q4.size() < 4) return false;

        LocalDate ttmDate = q4.get(0).getPeriodEndDate();
        if (incomeRepo.existsByStockAndPeriodTypeAndPeriodEndDate(stock, "TTM", ttmDate)) return false;

        BigDecimal rev = q4.stream().map(IncomeStatement::getRevenue)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal ni  = q4.stream().map(IncomeStatement::getNetIncome)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal ebitda = q4.stream().map(IncomeStatement::getEbitda)
                .filter(Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);

        incomeRepo.save(IncomeStatement.builder()
                .stock(stock).periodType("TTM").periodEndDate(ttmDate)
                .revenue(rev).netIncome(ni).netMargin(safeDiv(ni, rev))
                .ebitda(ebitda).ebitdaMargin(safeDiv(ebitda, rev))
                .source("COMPUTED_TTM").build());

        log.info("TTM computed for {} as of {}", stock.getTicker(), ttmDate);
        return true;
    }

    // ── Excel reading helpers ────────────────────────────────

    private List<List<Object>> readAllRows(Sheet sheet) {
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 0; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            List<Object> cells = new ArrayList<>();
            if (row == null) {
                rows.add(cells);
                continue;
            }
            for (int j = 0; j < row.getLastCellNum(); j++) {
                Cell cell = row.getCell(j);
                cells.add(getCellValue(cell));
            }
            rows.add(cells);
        }
        return rows;
    }

    private Object getCellValue(Cell cell) {
        if (cell == null) return null;
        return switch (cell.getCellType()) {
            case NUMERIC -> DateUtil.isCellDateFormatted(cell)
                    ? cell.getDateCellValue()
                    : cell.getNumericCellValue();
            case STRING  -> cell.getStringCellValue();
            case BOOLEAN -> cell.getBooleanCellValue();
            case FORMULA -> {
                try { yield cell.getNumericCellValue(); }
                catch (Exception e) { yield cell.getStringCellValue(); }
            }
            default -> null;
        };
    }

    private List<LocalDate> parseDates(List<Object> row, int startCol) {
        List<LocalDate> dates = new ArrayList<>();
        for (int i = startCol; i < row.size(); i++) {
            Object val = row.get(i);
            if (val == null) continue;
            if (val instanceof java.util.Date d) {
                dates.add(d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate());
            } else if (val instanceof Double d) {
                // Excel numeric date
                dates.add(DateUtil.getJavaDate(d).toInstant()
                        .atZone(ZoneId.systemDefault()).toLocalDate());
            }
        }
        return dates;
    }

    /**
     * Read a value in INR Crore and convert to absolute INR.
     * Screener stores 25223 meaning ₹25,223 Crore = ₹252,230,000,000
     */
    private BigDecimal crore(List<Object> row, int col) {
        if (row == null || col >= row.size()) return null;
        Object val = row.get(col);
        if (val == null) return null;
        try {
            BigDecimal croreVal = new BigDecimal(val.toString().trim());
            return croreVal.multiply(CRORE);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long longVal(List<Object> row, int col) {
        if (row == null || col >= row.size()) return null;
        Object val = row.get(col);
        if (val == null) return null;
        try {
            return new BigDecimal(val.toString().trim()).longValue();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ── Math helpers ─────────────────────────────────────────

    private BigDecimal safeDiv(BigDecimal num, BigDecimal den) {
        if (num == null || den == null || den.compareTo(BigDecimal.ZERO) == 0) return null;
        return num.divide(den, 6, RoundingMode.HALF_UP);
    }

    private BigDecimal safeAdd(BigDecimal a, BigDecimal b) {
        if (a == null && b == null) return null;
        if (a == null) return b;
        if (b == null) return a;
        return a.add(b);
    }

    // ── Result DTO ───────────────────────────────────────────

    public static class ImportResult {
        public final String ticker;
        public int annualIncomeCount;
        public int quarterlyIncomeCount;
        public int balanceSheetCount;
        public int cashFlowCount;
        public boolean ttmComputed;

        public ImportResult(String ticker) { this.ticker = ticker; }

        @Override
        public String toString() {
            return String.format(
                "ImportResult{ticker=%s, annual_income=%d, quarterly_income=%d, " +
                "balance_sheets=%d, cash_flows=%d, ttm=%s}",
                ticker, annualIncomeCount, quarterlyIncomeCount,
                balanceSheetCount, cashFlowCount, ttmComputed);
        }
    }
}
