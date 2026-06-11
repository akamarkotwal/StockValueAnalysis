"""
Feature Engineering Pipeline for Stock Value Analysis ANN
=========================================================
Reads raw financial data from PostgreSQL, computes and
normalizes features, and writes feature vectors back to the
ann_feature_vectors table for model training and inference.

Dependencies:
    pip install pandas numpy sqlalchemy psycopg2-binary scikit-learn ta
"""

import os
import json
import logging
from datetime import date, timedelta
from typing import Optional

import numpy as np
import pandas as pd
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


# ════════════════════════════════════════════════════════════
# 1. DATA LOADING
# ════════════════════════════════════════════════════════════

def load_fundamentals(ticker: str) -> dict[str, pd.DataFrame]:
    """Pull the last 8 quarters of all financial statements for a ticker."""
    with engine.connect() as conn:

        income = pd.read_sql(text("""
            SELECT i.*
            FROM income_statements i
            JOIN stocks s ON s.id = i.stock_id
            WHERE s.ticker = :ticker
              AND i.period_type IN ('Q','TTM')
            ORDER BY i.period_end_date DESC
            LIMIT 12
        """), conn, params={"ticker": ticker})

        balance = pd.read_sql(text("""
            SELECT b.*
            FROM balance_sheets b
            JOIN stocks s ON s.id = b.stock_id
            WHERE s.ticker = :ticker
              AND b.period_type = 'Q'
            ORDER BY b.period_end_date DESC
            LIMIT 8
        """), conn, params={"ticker": ticker})

        cashflow = pd.read_sql(text("""
            SELECT c.*
            FROM cash_flow_statements c
            JOIN stocks s ON s.id = c.stock_id
            WHERE s.ticker = :ticker
              AND c.period_type IN ('Q','TTM')
            ORDER BY c.period_end_date DESC
            LIMIT 12
        """), conn, params={"ticker": ticker})

        ratios = pd.read_sql(text("""
            SELECT v.*
            FROM valuation_ratios v
            JOIN stocks s ON s.id = v.stock_id
            WHERE s.ticker = :ticker
            ORDER BY v.time DESC
            LIMIT 1
        """), conn, params={"ticker": ticker})

    return {
        "income": income,
        "balance": balance,
        "cashflow": cashflow,
        "ratios": ratios,
    }


# ════════════════════════════════════════════════════════════
# 2. FEATURE ENGINEERING
# ════════════════════════════════════════════════════════════

FEATURE_NAMES = [
    # ── Valuation multiples ──────────────────────────────
    "pe_ratio",
    "pb_ratio",
    "ps_ratio",
    "ev_to_ebitda",
    "price_to_fcf",
    "peg_ratio",
    "earnings_yield",          # 1 / PE — sometimes more linear than PE
    "dividend_yield",

    # ── Profitability ────────────────────────────────────
    "gross_margin",
    "ebitda_margin",
    "net_margin",
    "fcf_margin",
    "roe",
    "roic",

    # ── Growth ───────────────────────────────────────────
    "revenue_growth_yoy",
    "eps_growth_yoy",
    "revenue_growth_2yr",      # 2-year CAGR
    "fcf_growth_yoy",

    # ── Financial health ─────────────────────────────────
    "current_ratio",
    "debt_to_equity",
    "debt_to_assets",
    "interest_coverage",       # EBIT / interest expense
    "cash_to_debt",

    # ── Efficiency ───────────────────────────────────────
    "asset_turnover",          # revenue / total_assets
    "capex_to_revenue",
    "rd_to_revenue",

    # ── Quality / momentum ───────────────────────────────
    "accruals_ratio",          # (net_income - OCF) / total_assets  — earnings quality
    "fcf_to_net_income",       # >1 = cash-backed earnings
    "gross_profit_growth_yoy",
    "shares_change_yoy",       # negative = buybacks (positive signal)
]


def engineer_features(data: dict[str, pd.DataFrame]) -> dict[str, Optional[float]]:
    """
    Compute all features from raw statement DataFrames.
    Returns a dict of {feature_name: value}, with None for unavailable metrics.
    """
    income   = data["income"]
    balance  = data["balance"]
    cashflow = data["cashflow"]
    ratios   = data["ratios"]

    def latest(df: pd.DataFrame, col: str, period_type: str = None) -> Optional[float]:
        """Return the most recent non-null value of a column."""
        if df.empty or col not in df.columns:
            return None
        subset = df[df["period_type"] == period_type] if period_type else df
        vals = subset[col].dropna()
        return float(vals.iloc[0]) if not vals.empty else None

    def yoy_growth(df: pd.DataFrame, col: str, period_type: str = "Q") -> Optional[float]:
        """(current - year_ago) / abs(year_ago)"""
        subset = df[df["period_type"] == period_type].sort_values("period_end_date", ascending=False)
        vals = subset[col].dropna()
        if len(vals) < 5:
            return None
        curr, prev = float(vals.iloc[0]), float(vals.iloc[4])
        return (curr - prev) / abs(prev) if prev != 0 else None

    def cagr_2yr(df: pd.DataFrame, col: str, period_type: str = "Q") -> Optional[float]:
        """2-year CAGR (8 quarters)"""
        subset = df[df["period_type"] == period_type].sort_values("period_end_date", ascending=False)
        vals = subset[col].dropna()
        if len(vals) < 9:
            return None
        curr, base = float(vals.iloc[0]), float(vals.iloc[8])
        if base <= 0:
            return None
        return (curr / base) ** 0.5 - 1

    r = ratios.iloc[0] if not ratios.empty else {}

    def ratio_val(col: str) -> Optional[float]:
        return float(r[col]) if not ratios.empty and col in r and pd.notna(r[col]) else None

    # ── Earnings yield (1/PE) ────────────────────────────
    pe = ratio_val("pe_ratio")
    earnings_yield = (1.0 / pe) if pe and pe > 0 else None

    # ── Interest coverage ────────────────────────────────
    ebitda_ttm = latest(income, "ebitda", "TTM")
    int_exp     = latest(income, "interest_expense", "TTM")
    interest_coverage = (ebitda_ttm / abs(int_exp)) if ebitda_ttm and int_exp and int_exp != 0 else None

    # ── Cash to debt ─────────────────────────────────────
    cash  = latest(balance, "cash_and_equivalents")
    debt  = latest(balance, "total_debt")
    cash_to_debt = (cash / debt) if cash and debt and debt > 0 else None

    # ── Asset turnover ───────────────────────────────────
    rev    = latest(income, "revenue", "TTM")
    assets = latest(balance, "total_assets")
    asset_turnover = (rev / assets) if rev and assets and assets > 0 else None

    # ── FCF to net income ────────────────────────────────
    fcf       = latest(cashflow, "free_cash_flow", "TTM")
    net_inc   = latest(income,   "net_income",    "TTM")
    fcf_to_ni = (fcf / abs(net_inc)) if fcf and net_inc and net_inc != 0 else None

    # ── Accruals ratio (earnings quality) ───────────────
    ocf = latest(cashflow, "operating_cash_flow", "TTM")
    accruals = ((net_inc - ocf) / assets) if net_inc and ocf and assets and assets != 0 else None

    # ── Shares outstanding change ────────────────────────
    shares_q = balance.sort_values("period_end_date", ascending=False)["shares_outstanding"].dropna()
    shares_change = None
    if len(shares_q) >= 5:
        curr_sh, prev_sh = float(shares_q.iloc[0]), float(shares_q.iloc[4])
        shares_change = (curr_sh - prev_sh) / abs(prev_sh) if prev_sh != 0 else None

    # ── FCF growth YoY ───────────────────────────────────
    cf_q = cashflow[cashflow["period_type"] == "Q"].sort_values("period_end_date", ascending=False)
    cf_vals = cf_q["free_cash_flow"].dropna()
    fcf_growth_yoy = None
    if len(cf_vals) >= 5:
        c, p = float(cf_vals.iloc[0]), float(cf_vals.iloc[4])
        fcf_growth_yoy = (c - p) / abs(p) if p != 0 else None

    features = {
        "pe_ratio":              pe,
        "pb_ratio":              ratio_val("pb_ratio"),
        "ps_ratio":              ratio_val("ps_ratio"),
        "ev_to_ebitda":          ratio_val("ev_to_ebitda"),
        "price_to_fcf":          ratio_val("price_to_fcf"),
        "peg_ratio":             ratio_val("peg_ratio"),
        "earnings_yield":        earnings_yield,
        "dividend_yield":        ratio_val("dividend_yield"),

        "gross_margin":          latest(income, "gross_margin",   "TTM"),
        "ebitda_margin":         latest(income, "ebitda_margin",  "TTM"),
        "net_margin":            latest(income, "net_margin",     "TTM"),
        "fcf_margin":            latest(cashflow, "fcf_margin",   "TTM"),
        "roe":                   ratio_val("roe"),
        "roic":                  ratio_val("roic"),

        "revenue_growth_yoy":    yoy_growth(income, "revenue"),
        "eps_growth_yoy":        yoy_growth(income, "eps_diluted"),
        "revenue_growth_2yr":    cagr_2yr(income, "revenue"),
        "fcf_growth_yoy":        fcf_growth_yoy,

        "current_ratio":         latest(balance, "current_ratio"),
        "debt_to_equity":        latest(balance, "debt_to_equity"),
        "debt_to_assets":        latest(balance, "debt_to_assets"),
        "interest_coverage":     interest_coverage,
        "cash_to_debt":          cash_to_debt,

        "asset_turnover":        asset_turnover,
        "capex_to_revenue":      latest(cashflow, "capex_to_revenue", "TTM"),
        "rd_to_revenue":         latest(income,   "rd_to_revenue",    "TTM"),

        "accruals_ratio":        accruals,
        "fcf_to_net_income":     fcf_to_ni,
        "gross_profit_growth_yoy": yoy_growth(income, "gross_profit"),
        "shares_change_yoy":     shares_change,
    }

    return features


# ════════════════════════════════════════════════════════════
# 3. NORMALIZATION
# ════════════════════════════════════════════════════════════

# Features with hard upper/lower clipping before scaling
CLIP_BOUNDS: dict[str, tuple[float, float]] = {
    "pe_ratio":         (0,    100),
    "pb_ratio":         (0,    30),
    "ev_to_ebitda":     (0,    50),
    "peg_ratio":        (-5,   10),
    "debt_to_equity":   (0,    10),
    "interest_coverage":(-5,   50),
    "revenue_growth_yoy": (-1, 3),
    "eps_growth_yoy":   (-2,   5),
}

IMPUTE_STRATEGY: dict[str, float] = {
    "peg_ratio":        2.0,   # missing PEG → assume fairly valued
    "dividend_yield":   0.0,   # no dividend
    "rd_to_revenue":    0.0,
    "shares_change_yoy": 0.0,
}


def impute_and_clip(features: dict[str, Optional[float]]) -> dict[str, float]:
    """Replace None values and clip outliers."""
    result = {}
    for name in FEATURE_NAMES:
        val = features.get(name)

        # Impute missing
        if val is None or np.isnan(val):
            val = IMPUTE_STRATEGY.get(name, 0.0)

        # Clip outliers
        if name in CLIP_BOUNDS:
            lo, hi = CLIP_BOUNDS[name]
            val = float(np.clip(val, lo, hi))

        result[name] = val
    return result


def build_feature_vector(features: dict[str, float]) -> np.ndarray:
    """Convert feature dict → ordered numpy array for model input."""
    return np.array([features[name] for name in FEATURE_NAMES], dtype=np.float32)


def normalize_vector(
    vector: np.ndarray,
    scaler: Optional[RobustScaler] = None,
    fit: bool = False
) -> tuple[np.ndarray, RobustScaler]:
    """
    RobustScaler: median-centered, IQR-scaled.
    Handles outliers better than MinMaxScaler for financial data.

    - Training mode: fit=True, scaler=None
    - Inference mode: fit=False, pass saved scaler
    """
    if scaler is None:
        scaler = RobustScaler()

    v2d = vector.reshape(1, -1)
    if fit:
        normalized = scaler.fit_transform(v2d)
    else:
        normalized = scaler.transform(v2d)

    return normalized.flatten(), scaler


# ════════════════════════════════════════════════════════════
# 4. BATCH PIPELINE (all active stocks)
# ════════════════════════════════════════════════════════════

def run_batch_pipeline(
    save_scaler_path: str = "models/feature_scaler.pkl",
    output_table: bool = True
):
    """
    1. Load all active tickers from DB
    2. Engineer features for each
    3. Fit a RobustScaler across all stocks
    4. Normalize and store feature vectors
    """
    log.info("Loading active tickers...")
    with engine.connect() as conn:
        tickers_df = pd.read_sql(
            text("SELECT id, ticker FROM stocks WHERE is_active = TRUE ORDER BY ticker"),
            conn
        )

    all_vectors = []
    stock_ids   = []
    as_of_dates = []

    for _, row in tickers_df.iterrows():
        ticker = row["ticker"]
        try:
            data     = load_fundamentals(ticker)
            features = engineer_features(data)
            imputed  = impute_and_clip(features)
            vector   = build_feature_vector(imputed)
            all_vectors.append(vector)
            stock_ids.append(int(row["id"]))
            as_of_dates.append(date.today())
            log.info(f"  {ticker}: {sum(1 for v in imputed.values() if v != 0)} non-zero features")
        except Exception as e:
            log.warning(f"  {ticker}: failed — {e}")

    if not all_vectors:
        log.error("No feature vectors built. Aborting.")
        return

    # Fit scaler on all stocks simultaneously
    matrix = np.vstack(all_vectors)           # shape (n_stocks, n_features)
    scaler = RobustScaler()
    normalized_matrix = scaler.fit_transform(matrix)

    # Persist scaler for inference use
    os.makedirs(os.path.dirname(save_scaler_path), exist_ok=True)
    joblib.dump(scaler, save_scaler_path)
    log.info(f"Scaler saved to {save_scaler_path}")

    # Write feature vectors back to PostgreSQL
    if output_table:
        _write_features_to_db(stock_ids, as_of_dates, normalized_matrix, all_vectors)

    log.info(f"Pipeline complete. {len(all_vectors)} stocks processed.")
    return scaler, normalized_matrix


def _write_features_to_db(
    stock_ids: list[int],
    as_of_dates: list[date],
    normalized_matrix: np.ndarray,
    raw_matrix: list[np.ndarray]
):
    insert_sql = text("""
        INSERT INTO ann_feature_vectors
            (stock_id, as_of_date, feature_version, features, feature_names, feature_count)
        VALUES
            (:stock_id, :as_of_date, :version, :features::jsonb, :feature_names::jsonb, :count)
        ON CONFLICT (stock_id, as_of_date, feature_version)
        DO UPDATE SET
            features       = EXCLUDED.features,
            feature_count  = EXCLUDED.feature_count
    """)

    feature_names_json = json.dumps(FEATURE_NAMES)

    with engine.begin() as conn:
        for i, (sid, dt) in enumerate(zip(stock_ids, as_of_dates)):
            conn.execute(insert_sql, {
                "stock_id":     sid,
                "as_of_date":   dt,
                "version":      "v1",
                "features":     json.dumps(normalized_matrix[i].tolist()),
                "feature_names": feature_names_json,
                "count":        len(FEATURE_NAMES),
            })

    log.info(f"Wrote {len(stock_ids)} feature vectors to ann_feature_vectors.")


# ════════════════════════════════════════════════════════════
# 5. SINGLE-STOCK INFERENCE HELPER
# ════════════════════════════════════════════════════════════

def get_inference_vector(
    ticker: str,
    scaler_path: str = "models/feature_scaler.pkl"
) -> np.ndarray:
    """
    Load saved scaler and return a normalized feature vector
    for a single stock — used by the FastAPI inference endpoint.
    """
    scaler: RobustScaler = joblib.load(scaler_path)
    data     = load_fundamentals(ticker)
    features = engineer_features(data)
    imputed  = impute_and_clip(features)
    raw_vec  = build_feature_vector(imputed)
    norm_vec, _ = normalize_vector(raw_vec, scaler=scaler, fit=False)
    return norm_vec


# ════════════════════════════════════════════════════════════
# 6. ENTRY POINT
# ════════════════════════════════════════════════════════════

if __name__ == "__main__":
    import sys

    if len(sys.argv) > 1 and sys.argv[1] == "single":
        # python feature_pipeline.py single AAPL
        ticker = sys.argv[2].upper()
        log.info(f"Single-stock feature check for {ticker}")
        data     = load_fundamentals(ticker)
        features = engineer_features(data)
        imputed  = impute_and_clip(features)
        print("\n── Feature values ──────────────────────")
        for name, val in imputed.items():
            print(f"  {name:<30} {val:>12.4f}")
    else:
        # Full batch run
        run_batch_pipeline()
