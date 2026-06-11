-- ============================================================
--  Stock Value Analysis System — PostgreSQL Schema
--  Uses TimescaleDB for time-series tables (price, ratios)
-- ============================================================

-- Enable TimescaleDB extension
CREATE EXTENSION IF NOT EXISTS timescaledb;

-- ------------------------------------------------------------
-- MASTER TABLES
-- ------------------------------------------------------------

CREATE TABLE stocks (
    id              SERIAL PRIMARY KEY,
    ticker          VARCHAR(10)  NOT NULL UNIQUE,
    company_name    VARCHAR(255) NOT NULL,
    sector          VARCHAR(100),
    industry        VARCHAR(100),
    exchange        VARCHAR(20),
    currency        VARCHAR(10)  DEFAULT 'USD',
    is_active       BOOLEAN      DEFAULT TRUE,
    created_at      TIMESTAMPTZ  DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  DEFAULT NOW()
);

-- ------------------------------------------------------------
-- INCOME STATEMENT  (quarterly + annual)
-- ------------------------------------------------------------

CREATE TABLE income_statements (
    id                      SERIAL PRIMARY KEY,
    stock_id                INT          NOT NULL REFERENCES stocks(id),
    period_type             VARCHAR(10)  NOT NULL CHECK (period_type IN ('Q','A','TTM')),
    period_end_date         DATE         NOT NULL,
    fiscal_year             INT,
    fiscal_quarter          INT,

    revenue                 NUMERIC(20,2),
    revenue_growth_yoy      NUMERIC(10,6),   -- e.g. 0.1234 = 12.34%
    gross_profit            NUMERIC(20,2),
    gross_margin            NUMERIC(10,6),
    operating_income        NUMERIC(20,2),
    operating_margin        NUMERIC(10,6),
    ebitda                  NUMERIC(20,2),
    ebitda_margin           NUMERIC(10,6),
    net_income              NUMERIC(20,2),
    net_margin              NUMERIC(10,6),
    eps_basic               NUMERIC(14,4),
    eps_diluted             NUMERIC(14,4),
    eps_growth_yoy          NUMERIC(10,6),
    rd_expense              NUMERIC(20,2),
    rd_to_revenue           NUMERIC(10,6),
    sga_expense             NUMERIC(20,2),
    interest_expense        NUMERIC(20,2),
    tax_rate                NUMERIC(10,6),

    source                  VARCHAR(50),
    raw_json                JSONB,
    created_at              TIMESTAMPTZ DEFAULT NOW(),

    UNIQUE (stock_id, period_type, period_end_date)
);

-- ------------------------------------------------------------
-- BALANCE SHEET
-- ------------------------------------------------------------

CREATE TABLE balance_sheets (
    id                          SERIAL PRIMARY KEY,
    stock_id                    INT         NOT NULL REFERENCES stocks(id),
    period_type                 VARCHAR(10) NOT NULL CHECK (period_type IN ('Q','A')),
    period_end_date             DATE        NOT NULL,
    fiscal_year                 INT,
    fiscal_quarter              INT,

    total_assets                NUMERIC(20,2),
    total_assets_growth_yoy     NUMERIC(10,6),
    current_assets              NUMERIC(20,2),
    cash_and_equivalents        NUMERIC(20,2),
    total_liabilities           NUMERIC(20,2),
    current_liabilities         NUMERIC(20,2),
    long_term_debt              NUMERIC(20,2),
    total_debt                  NUMERIC(20,2),
    shareholders_equity         NUMERIC(20,2),
    book_value_per_share        NUMERIC(14,4),
    goodwill                    NUMERIC(20,2),
    intangible_assets           NUMERIC(20,2),
    goodwill_to_assets          NUMERIC(10,6),
    shares_outstanding          BIGINT,

    -- Derived ratios stored here for fast query
    current_ratio               NUMERIC(10,4),   -- current_assets / current_liabilities
    quick_ratio                 NUMERIC(10,4),
    debt_to_equity              NUMERIC(10,4),
    debt_to_assets              NUMERIC(10,4),

    source                      VARCHAR(50),
    raw_json                    JSONB,
    created_at                  TIMESTAMPTZ DEFAULT NOW(),

    UNIQUE (stock_id, period_type, period_end_date)
);

-- ------------------------------------------------------------
-- CASH FLOW STATEMENT
-- ------------------------------------------------------------

CREATE TABLE cash_flow_statements (
    id                          SERIAL PRIMARY KEY,
    stock_id                    INT         NOT NULL REFERENCES stocks(id),
    period_type                 VARCHAR(10) NOT NULL CHECK (period_type IN ('Q','A','TTM')),
    period_end_date             DATE        NOT NULL,
    fiscal_year                 INT,
    fiscal_quarter              INT,

    operating_cash_flow         NUMERIC(20,2),
    capital_expenditure         NUMERIC(20,2),
    free_cash_flow              NUMERIC(20,2),   -- OCF - CapEx
    fcf_margin                  NUMERIC(10,6),
    capex_to_revenue            NUMERIC(10,6),
    dividends_paid              NUMERIC(20,2),
    share_repurchases           NUMERIC(20,2),
    net_acquisitions            NUMERIC(20,2),
    investing_cash_flow         NUMERIC(20,2),
    financing_cash_flow         NUMERIC(20,2),

    source                      VARCHAR(50),
    raw_json                    JSONB,
    created_at                  TIMESTAMPTZ DEFAULT NOW(),

    UNIQUE (stock_id, period_type, period_end_date)
);

-- ------------------------------------------------------------
-- VALUATION RATIOS  (daily — converted to hypertable)
-- ------------------------------------------------------------

CREATE TABLE valuation_ratios (
    time                    TIMESTAMPTZ  NOT NULL,
    stock_id                INT          NOT NULL REFERENCES stocks(id),

    -- Price-based (require daily market price)
    price                   NUMERIC(14,4),
    market_cap              NUMERIC(22,2),
    enterprise_value        NUMERIC(22,2),
    pe_ratio                NUMERIC(12,4),
    pb_ratio                NUMERIC(12,4),
    ps_ratio                NUMERIC(12,4),
    peg_ratio               NUMERIC(12,4),
    ev_to_ebitda            NUMERIC(12,4),
    ev_to_revenue           NUMERIC(12,4),
    price_to_fcf            NUMERIC(12,4),
    dividend_yield          NUMERIC(10,6),
    earnings_yield          NUMERIC(10,6),   -- inverse of P/E

    -- Profitability (from TTM financials)
    roe                     NUMERIC(10,6),
    roa                     NUMERIC(10,6),
    roic                    NUMERIC(10,6),
    roce                    NUMERIC(10,6),

    created_at              TIMESTAMPTZ DEFAULT NOW(),

    PRIMARY KEY (time, stock_id)
);

-- Convert to TimescaleDB hypertable (partitioned by month)
SELECT create_hypertable('valuation_ratios', 'time', chunk_time_interval => INTERVAL '1 month');

-- ------------------------------------------------------------
-- ANN FEATURE STORE  (normalized features ready for model)
-- ------------------------------------------------------------

CREATE TABLE ann_feature_vectors (
    id              BIGSERIAL    PRIMARY KEY,
    stock_id        INT          NOT NULL REFERENCES stocks(id),
    as_of_date      DATE         NOT NULL,
    feature_version VARCHAR(20)  NOT NULL DEFAULT 'v1',

    -- Serialized feature vector (Python list → JSON array)
    features        JSONB        NOT NULL,
    feature_names   JSONB,       -- ordered list of feature names
    feature_count   INT,

    -- ANN predictions stored alongside features
    predicted_score         NUMERIC(8,4),   -- 0–100 value score
    predicted_direction     VARCHAR(10),    -- UP / DOWN / NEUTRAL
    undervalued_probability NUMERIC(8,6),
    overvalued_probability  NUMERIC(8,6),

    created_at      TIMESTAMPTZ DEFAULT NOW(),

    UNIQUE (stock_id, as_of_date, feature_version)
);

-- ------------------------------------------------------------
-- INDEXES
-- ------------------------------------------------------------

CREATE INDEX idx_income_stock_period  ON income_statements   (stock_id, period_end_date DESC);
CREATE INDEX idx_balance_stock_period ON balance_sheets       (stock_id, period_end_date DESC);
CREATE INDEX idx_cf_stock_period      ON cash_flow_statements (stock_id, period_end_date DESC);
CREATE INDEX idx_ratios_stock_time    ON valuation_ratios     (stock_id, time DESC);
CREATE INDEX idx_features_stock_date  ON ann_feature_vectors  (stock_id, as_of_date DESC);
CREATE INDEX idx_features_gin         ON ann_feature_vectors  USING GIN (features);

-- ------------------------------------------------------------
-- HELPER VIEW: latest TTM ratios per stock
-- ------------------------------------------------------------

CREATE OR REPLACE VIEW vw_latest_fundamentals AS
SELECT
    s.ticker,
    s.company_name,
    s.sector,
    i.period_end_date,
    i.revenue,
    i.revenue_growth_yoy,
    i.ebitda_margin,
    i.net_margin,
    i.eps_diluted,
    i.eps_growth_yoy,
    b.current_ratio,
    b.debt_to_equity,
    b.book_value_per_share,
    c.free_cash_flow,
    c.fcf_margin,
    v.pe_ratio,
    v.pb_ratio,
    v.ev_to_ebitda,
    v.price_to_fcf,
    v.peg_ratio,
    v.roe,
    v.roic,
    v.dividend_yield
FROM stocks s
LEFT JOIN LATERAL (
    SELECT * FROM income_statements
    WHERE stock_id = s.id AND period_type = 'TTM'
    ORDER BY period_end_date DESC LIMIT 1
) i ON TRUE
LEFT JOIN LATERAL (
    SELECT * FROM balance_sheets
    WHERE stock_id = s.id AND period_type = 'Q'
    ORDER BY period_end_date DESC LIMIT 1
) b ON TRUE
LEFT JOIN LATERAL (
    SELECT * FROM cash_flow_statements
    WHERE stock_id = s.id AND period_type = 'TTM'
    ORDER BY period_end_date DESC LIMIT 1
) c ON TRUE
LEFT JOIN LATERAL (
    SELECT * FROM valuation_ratios
    WHERE stock_id = s.id
    ORDER BY time DESC LIMIT 1
) v ON TRUE
WHERE s.is_active = TRUE;
