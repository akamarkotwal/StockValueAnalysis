"""
Feature Engineering Pipeline — Indian Stock Market
====================================================
Reads financial data from PostgreSQL (imported via Screener.in),
computes 25 features per stock, normalizes using RobustScaler,
and writes feature vectors to ann_feature_vectors table.

Run single stock:  python feature_pipeline.py single RELIANCE
Run all stocks:    python feature_pipeline.py
"""

import os
import sys
import json
import logging
import numpy as np
import pandas as pd
from datetime import date
from sqlalchemy import create_engine, text
from sklearn.preprocessing import RobustScaler
import joblib

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s")
log = logging.getLogger(__name__)

# ── Database connection ──────────────────────────────────────
DB_URL = os.getenv(
    "DATABASE_URL",
    "postgresql://stockuser:stockpass@localhost:5432/stockanalysis"
)
engine = create_engine(DB_URL, pool_size=5, max_overflow=10)

MODELS_DIR = "models"
os.makedirs(MODELS_DIR, exist_ok=True)

# ── Feature names (25 features) ─────────────────────────────
FEATURE_NAMES = [
    # Profitability
    "ebitda_margin",
    "net_margin",
    "fcf_margin",
    "roe",
    "roa",

    # Growth
    "revenue_growth_yoy",
    "net_income_growth_yoy",
    "revenue_growth_2yr",
    "ebitda_growth_yoy",

    # Valuation (price-based where available, else book-based)
    "pb_ratio",
    "pe_ratio",
    "ev_to_ebitda",
    "price_to_fcf",
    "earnings_yield",

    # Financial Health
    "debt_to_equity",
    "debt_to_assets",
    "current_ratio",
    "interest_coverage",
    "cash_to_debt",

    # Efficiency
    "asset_turnover",
    "capex_to_revenue",

    # Quality
    "fcf_to_net_income",
    "accruals_ratio",
    "gross_profit_growth_yoy",
    "shares_change_yoy",
]


# ════════════════════════════════════════════════════════════
# 1. DATA LOADING
# ════════════════════════════════════════════════════════════

def load_stock_data(ticker: str) -> dict:
    """Load all financial data for a ticker from PostgreSQL."""
    with engine.connect() as conn:

        income = pd.read_sql(text("""
            SELECT i.*
            FROM income_statements i
            JOIN stocks s ON s.id = i.stock_id
            WHERE s.ticker = :ticker
            ORDER BY i.period_end_date DESC
        """), conn, params={"ticker": ticker})

        balance = pd.read_sql(text("""
            SELECT b.*
            FROM balance_sheets b
            JOIN stocks s ON s.id = b.stock_id
            WHERE s.ticker = :ticker
            ORDER BY b.period_end_date DESC
        """), conn, params={"ticker": ticker})

        cashflow = pd.read_sql(text("""
            SELECT c.*
            FROM cash_flow_statements c
            JOIN stocks s ON s.id = c.stock_id
            WHERE s.ticker = :ticker
            ORDER BY c.period_end_date DESC
        """), conn, params={"ticker": ticker})

        ratios = pd.read_sql(text("""
            SELECT v.*
            FROM valuation_ratios v
            JOIN stocks s ON s.id = v.stock_id
            WHERE s.ticker = :ticker
            ORDER BY v.time DESC
            LIMIT 1
        """), conn, params={"ticker": ticker})

    log.info(f"[{ticker}] Loaded: income={len(income)}, balance={len(balance)}, cashflow={len(cashflow)}")
    return {"income": income, "balance": balance, "cashflow": cashflow, "ratios": ratios}


# ════════════════════════════════════════════════════════════
# 2. FEATURE ENGINEERING
# ════════════════════════════════════════════════════════════

def safe_div(a, b):
    """Safe division — returns None if denominator is zero or None."""
    try:
        if a is None or b is None or float(b) == 0:
            return None
        return float(a) / float(b)
    except:
        return None


def yoy_growth(series: pd.Series) -> float:
    """Year-over-year growth from a sorted (newest first) series."""
    vals = series.dropna()
    if len(vals) < 5:
        return None
    curr, prev = float(vals.iloc[0]), float(vals.iloc[4])
    return safe_div(curr - prev, abs(prev))


def cagr_2yr(series: pd.Series) -> float:
    """2-year CAGR from a sorted (newest first) series."""
    vals = series.dropna()
    if len(vals) < 9:
        return None
    curr, base = float(vals.iloc[0]), float(vals.iloc[8])
    if base <= 0:
        return None
    return (curr / base) ** 0.5 - 1


def engineer_features(data: dict) -> dict:
    """Compute all 25 features from loaded DataFrames."""
    income   = data["income"]
    balance  = data["balance"]
    cashflow = data["cashflow"]
    ratios   = data["ratios"]

    def get(df, col, period_type=None):
        """Get latest non-null value of a column, optionally filtered by period_type."""
        try:
            subset = df[df["period_type"] == period_type] if period_type else df
            vals = subset[col].dropna()
            return float(vals.iloc[0]) if len(vals) > 0 else None
        except:
            return None

    def ratio_val(col):
        """Get value from valuation_ratios table."""
        try:
            if ratios.empty or col not in ratios.columns:
                return None
            v = ratios[col].dropna()
            return float(v.iloc[0]) if len(v) > 0 else None
        except:
            return None

    # ── TTM values ───────────────────────────────────────────
    ttm_revenue  = get(income,   "revenue",            "TTM")
    ttm_ebitda   = get(income,   "ebitda",             "TTM")
    ttm_ni       = get(income,   "net_income",         "TTM")
    ttm_interest = get(income,   "interest_expense",   "TTM")
    ttm_fcf      = get(cashflow, "free_cash_flow",     "TTM")
    ttm_ocf      = get(cashflow, "operating_cash_flow","TTM")

    # ── Balance sheet (latest quarter) ───────────────────────
    total_assets   = get(balance, "total_assets")
    total_debt     = get(balance, "total_debt")
    equity         = get(balance, "shareholders_equity")
    cash           = get(balance, "cash_and_equivalents")
    curr_assets    = get(balance, "current_assets")
    curr_liab      = get(balance, "current_liabilities")
    capex          = get(cashflow,"capital_expenditure", "TTM")

    # ── Profitability ─────────────────────────────────────────
    ebitda_margin = safe_div(ttm_ebitda, ttm_revenue)
    net_margin    = safe_div(ttm_ni,     ttm_revenue)
    fcf_margin    = safe_div(ttm_fcf,    ttm_revenue)
    roe           = safe_div(ttm_ni,     equity)
    roa           = safe_div(ttm_ni,     total_assets)

    # ── Growth ────────────────────────────────────────────────
    income_q = income[income["period_type"] == "Q"].sort_values("period_end_date", ascending=False)
    revenue_growth_yoy      = yoy_growth(income_q["revenue"])
    net_income_growth_yoy   = yoy_growth(income_q["net_income"])
    revenue_growth_2yr      = cagr_2yr(income_q["revenue"])
    ebitda_growth_yoy       = yoy_growth(income_q["ebitda"])
    gross_profit_growth_yoy = yoy_growth(income_q["gross_profit"])

    # ── Valuation ─────────────────────────────────────────────
    pb_ratio     = ratio_val("pb_ratio")
    pe_ratio     = ratio_val("pe_ratio")
    ev_to_ebitda = ratio_val("ev_to_ebitda")
    price_to_fcf = ratio_val("price_to_fcf")
    earnings_yield = safe_div(1.0, pe_ratio) if pe_ratio and pe_ratio > 0 else None

    # ── Financial health ──────────────────────────────────────
    debt_to_equity   = safe_div(total_debt, equity)
    debt_to_assets   = safe_div(total_debt, total_assets)
    current_ratio    = safe_div(curr_assets, curr_liab)
    interest_coverage = safe_div(ttm_ebitda, abs(ttm_interest)) if ttm_interest else None
    cash_to_debt     = safe_div(cash, total_debt)

    # ── Efficiency ────────────────────────────────────────────
    asset_turnover   = safe_div(ttm_revenue, total_assets)
    capex_to_revenue = safe_div(abs(capex) if capex else None, ttm_revenue)

    # ── Quality ───────────────────────────────────────────────
    fcf_to_ni    = safe_div(ttm_fcf, abs(ttm_ni)) if ttm_ni else None
    accruals     = safe_div((ttm_ni or 0) - (ttm_ocf or 0), total_assets) if total_assets else None

    # ── Shares change ─────────────────────────────────────────
    bal_q = balance.sort_values("period_end_date", ascending=False)["shares_outstanding"].dropna()
    shares_change = None
    if len(bal_q) >= 5:
        curr_sh, prev_sh = float(bal_q.iloc[0]), float(bal_q.iloc[4])
        shares_change = safe_div(curr_sh - prev_sh, abs(prev_sh))

    return {
        "ebitda_margin":          ebitda_margin,
        "net_margin":             net_margin,
        "fcf_margin":             fcf_margin,
        "roe":                    roe,
        "roa":                    roa,
        "revenue_growth_yoy":     revenue_growth_yoy,
        "net_income_growth_yoy":  net_income_growth_yoy,
        "revenue_growth_2yr":     revenue_growth_2yr,
        "ebitda_growth_yoy":      ebitda_growth_yoy,
        "pb_ratio":               pb_ratio,
        "pe_ratio":               pe_ratio,
        "ev_to_ebitda":           ev_to_ebitda,
        "price_to_fcf":           price_to_fcf,
        "earnings_yield":         earnings_yield,
        "debt_to_equity":         debt_to_equity,
        "debt_to_assets":         debt_to_assets,
        "current_ratio":          current_ratio,
        "interest_coverage":      interest_coverage,
        "cash_to_debt":           cash_to_debt,
        "asset_turnover":         asset_turnover,
        "capex_to_revenue":       capex_to_revenue,
        "fcf_to_net_income":      fcf_to_ni,
        "accruals_ratio":         accruals,
        "gross_profit_growth_yoy": gross_profit_growth_yoy,
        "shares_change_yoy":      shares_change,
    }


# ════════════════════════════════════════════════════════════
# 3. IMPUTE + CLIP OUTLIERS
# ════════════════════════════════════════════════════════════

CLIP_BOUNDS = {
    "pe_ratio":            (0,   100),
    "pb_ratio":            (0,   30),
    "ev_to_ebitda":        (0,   50),
    "debt_to_equity":      (0,   10),
    "interest_coverage":   (-5,  50),
    "revenue_growth_yoy":  (-1,  3),
    "net_income_growth_yoy": (-2, 5),
}

IMPUTE_DEFAULTS = {
    "pb_ratio":          2.0,
    "pe_ratio":          25.0,
    "ev_to_ebitda":      15.0,
    "price_to_fcf":      20.0,
    "earnings_yield":    0.04,
    "shares_change_yoy": 0.0,
    "capex_to_revenue":  0.05,
    "accruals_ratio":    0.0,
}


def impute_and_clip(features: dict) -> dict:
    result = {}
    for name in FEATURE_NAMES:
        val = features.get(name)
        if val is None or (isinstance(val, float) and np.isnan(val)):
            val = IMPUTE_DEFAULTS.get(name, 0.0)
        if name in CLIP_BOUNDS:
            lo, hi = CLIP_BOUNDS[name]
            val = float(np.clip(val, lo, hi))
        result[name] = float(val)
    return result


def build_vector(features: dict) -> np.ndarray:
    return np.array([features[n] for n in FEATURE_NAMES], dtype=np.float32)


# ════════════════════════════════════════════════════════════
# 4. SAVE TO DATABASE
# ════════════════════════════════════════════════════════════

def save_feature_vector(ticker: str, vector: np.ndarray):
    with engine.begin() as conn:
        stock_id = conn.execute(
        text("SELECT id FROM stocks WHERE ticker = :t"), {"t": ticker}
            ).scalar_one_or_none()
           
        if not stock_id:
            log.error(f"Stock {ticker} not found in DB")
            return

        conn.execute(text("""
      INSERT INTO ann_feature_vectors
        (stock_id, as_of_date, feature_version, features, feature_names, feature_count)
    VALUES
        (:sid, :dt, 'v1', CAST(:features AS jsonb), CAST(:names AS jsonb), :cnt)
    ON CONFLICT (stock_id, as_of_date, feature_version)
    DO UPDATE SET
        features      = EXCLUDED.features,
        feature_count = EXCLUDED.feature_count
        """), {
    "sid":      stock_id,
    "dt":       date.today().isoformat(),
    "features": json.dumps(vector.tolist()),
    "names":    json.dumps(FEATURE_NAMES),
    "cnt":      len(FEATURE_NAMES),
})
    log.info(f"[{ticker}] Feature vector saved to ann_feature_vectors")


# ════════════════════════════════════════════════════════════
# 5. MAIN PIPELINE
# ════════════════════════════════════════════════════════════

def run_single(ticker: str):
    """Run pipeline for one stock and print feature values."""
    log.info(f"Running feature pipeline for {ticker}")
    data     = load_stock_data(ticker)
    features = engineer_features(data)
    imputed  = impute_and_clip(features)
    vector   = build_vector(imputed)

    print(f"\n{'='*50}")
    print(f"  Feature vector for {ticker}")
    print(f"{'='*50}")
    print(f"  {'Feature':<28} {'Raw':>12}  {'Imputed':>10}")
    print(f"  {'-'*52}")
    for name in FEATURE_NAMES:
        raw = features.get(name)
        imp = imputed[name]
        raw_str = f"{raw:.4f}" if raw is not None else "None"
        print(f"  {name:<28} {raw_str:>12}  {imp:>10.4f}")

    print(f"\n  Total features: {len(vector)}")
    print(f"  Non-zero:       {np.count_nonzero(vector)}")
    print(f"  Min: {vector.min():.4f}  Max: {vector.max():.4f}")

    save_feature_vector(ticker, vector)
    return vector


def run_all():
    with engine.connect() as conn:
        result = conn.execute(
            text("SELECT ticker FROM stocks WHERE is_active = true ORDER BY ticker")
        )
        tickers = list(result.scalars())

    log.info(f"Processing {len(tickers)} stocks: {tickers}")

    all_vectors = []
    valid_tickers = []

    for ticker in tickers:
        try:
            data     = load_stock_data(ticker)
            features = engineer_features(data)
            imputed  = impute_and_clip(features)
            vector   = build_vector(imputed)
            all_vectors.append(vector)
            valid_tickers.append(ticker)
            log.info(f"[{ticker}] Features computed OK")
        except Exception as e:
            log.error(f"[{ticker}] Failed: {e}")

    if not all_vectors:
        log.error("No feature vectors computed. Aborting.")
        return

    # Fit RobustScaler across all stocks
    matrix     = np.vstack(all_vectors)
    scaler     = RobustScaler()
    normalized = scaler.fit_transform(matrix)

    # Save scaler
    scaler_path = f"{MODELS_DIR}/feature_scaler.pkl"
    joblib.dump(scaler, scaler_path)
    log.info(f"Scaler saved to {scaler_path}")

    # Save normalized vectors to DB
    for i, ticker in enumerate(valid_tickers):
        save_feature_vector(ticker, normalized[i])

    log.info(f"Pipeline complete. {len(valid_tickers)} stocks processed.")
    print(f"\n✅ Done! Feature vectors saved for: {valid_tickers}")
    print(f"   Scaler saved to: {scaler_path}")


# ════════════════════════════════════════════════════════════
# ENTRY POINT
# ════════════════════════════════════════════════════════════

if __name__ == "__main__":
    if len(sys.argv) >= 3 and sys.argv[1] == "single":
        run_single(sys.argv[2].upper())
    else:
        run_all()
