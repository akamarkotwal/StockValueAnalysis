-- Stock Value Analysis System - Initial Schema
-- Run by Flyway automatically on startup


CREATE EXTENSION IF NOT EXISTS timescaledb;

CREATE TABLE stocks (
    id           SERIAL PRIMARY KEY,
    ticker       VARCHAR(10)  NOT NULL UNIQUE,
    company_name VARCHAR(255) NOT NULL,
    sector       VARCHAR(100),
    industry     VARCHAR(100),
    exchange     VARCHAR(20),
    currency     VARCHAR(10)  DEFAULT 'USD',
    is_active    BOOLEAN      DEFAULT TRUE,
    created_at   TIMESTAMPTZ  DEFAULT NOW(),
    updated_at   TIMESTAMPTZ  DEFAULT NOW()
);

CREATE TABLE income_statements (
    id                   SERIAL PRIMARY KEY,
    stock_id             INT         NOT NULL REFERENCES stocks(id),
    period_type          VARCHAR(10) NOT NULL CHECK (period_type IN ('Q','A','TTM')),
    period_end_date      DATE        NOT NULL,
    fiscal_year          INT,
    fiscal_quarter       INT,
    revenue              NUMERIC(20,2),
    revenue_growth_yoy   NUMERIC(10,6),
    gross_profit         NUMERIC(20,2),
    gross_margin         NUMERIC(10,6),
    operating_income     NUMERIC(20,2),
    operating_margin     NUMERIC(10,6),
    ebitda               NUMERIC(20,2),
    ebitda_margin        NUMERIC(10,6),
    net_income           NUMERIC(20,2),
    net_margin           NUMERIC(10,6),
    eps_basic            NUMERIC(14,4),
    eps_diluted          NUMERIC(14,4),
    eps_growth_yoy       NUMERIC(10,6),
    rd_expense           NUMERIC(20,2),
    rd_to_revenue        NUMERIC(10,6),
    sga_expense          NUMERIC(20,2),
    interest_expense     NUMERIC(20,2),
    source               VARCHAR(50),
    raw_json             JSONB,
    created_at           TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE (stock_id, period_type, period_end_date)
);

CREATE TABLE balance_sheets (
    id                      SERIAL PRIMARY KEY,
    stock_id                INT         NOT NULL REFERENCES stocks(id),
    period_type             VARCHAR(10) NOT NULL CHECK (period_type IN ('Q','A')),
    period_end_date         DATE        NOT NULL,
    fiscal_year             INT,
    fiscal_quarter          INT,
    total_assets            NUMERIC(20,2),
    total_assets_growth_yoy NUMERIC(10,6),
    current_assets          NUMERIC(20,2),
    cash_and_equivalents    NUMERIC(20,2),
    total_liabilities       NUMERIC(20,2),
    current_liabilities     NUMERIC(20,2),
    long_term_debt          NUMERIC(20,2),
    total_debt              NUMERIC(20,2),
    shareholders_equity     NUMERIC(20,2),
    book_value_per_share    NUMERIC(14,4),
    goodwill                NUMERIC(20,2),
    intangible_assets       NUMERIC(20,2),
    goodwill_to_assets      NUMERIC(10,6),
    shares_outstanding      BIGINT,
    current_ratio           NUMERIC(10,4),
    quick_ratio             NUMERIC(10,4),
    debt_to_equity          NUMERIC(10,4),
    debt_to_assets          NUMERIC(10,4),
    source                  VARCHAR(50),
    raw_json                JSONB,
    created_at              TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE (stock_id, period_type, period_end_date)
);

CREATE TABLE cash_flow_statements (
    id                    SERIAL PRIMARY KEY,
    stock_id              INT         NOT NULL REFERENCES stocks(id),
    period_type           VARCHAR(10) NOT NULL CHECK (period_type IN ('Q','A','TTM')),
    period_end_date       DATE        NOT NULL,
    operating_cash_flow   NUMERIC(20,2),
    capital_expenditure   NUMERIC(20,2),
    free_cash_flow        NUMERIC(20,2),
    fcf_margin            NUMERIC(10,6),
    capex_to_revenue      NUMERIC(10,6),
    dividends_paid        NUMERIC(20,2),
    share_repurchases     NUMERIC(20,2),
    investing_cash_flow   NUMERIC(20,2),
    financing_cash_flow   NUMERIC(20,2),
    source                VARCHAR(50),
    raw_json              JSONB,
    created_at            TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE (stock_id, period_type, period_end_date)
);

CREATE TABLE valuation_ratios (
    time              TIMESTAMPTZ NOT NULL,
    stock_id          INT         NOT NULL REFERENCES stocks(id),
    price             NUMERIC(14,4),
    market_cap        NUMERIC(22,2),
    enterprise_value  NUMERIC(22,2),
    pe_ratio          NUMERIC(12,4),
    pb_ratio          NUMERIC(12,4),
    ps_ratio          NUMERIC(12,4),
    peg_ratio         NUMERIC(12,4),
    ev_to_ebitda      NUMERIC(12,4),
    price_to_fcf      NUMERIC(12,4),
    dividend_yield    NUMERIC(10,6),
    earnings_yield    NUMERIC(10,6),
    roe               NUMERIC(10,6),
    roa               NUMERIC(10,6),
    roic              NUMERIC(10,6),
    current_ratio     NUMERIC(10,4),
    debt_to_equity    NUMERIC(10,4),
    interest_coverage NUMERIC(10,4),
    created_at        TIMESTAMPTZ DEFAULT NOW(),
    PRIMARY KEY (time, stock_id)
);

SELECT create_hypertable('valuation_ratios', 'time', chunk_time_interval => INTERVAL '1 month');

CREATE TABLE ann_feature_vectors (
    id              BIGSERIAL PRIMARY KEY,
    stock_id        INT         NOT NULL REFERENCES stocks(id),
    as_of_date      DATE        NOT NULL,
    feature_version VARCHAR(20) NOT NULL DEFAULT 'v1',
    features        JSONB       NOT NULL,
    feature_names   JSONB,
    feature_count   INT,
    predicted_score          NUMERIC(8,4),
    predicted_direction      VARCHAR(10),
    undervalued_probability  NUMERIC(8,6),
    overvalued_probability   NUMERIC(8,6),
    created_at      TIMESTAMPTZ DEFAULT NOW(),
    UNIQUE (stock_id, as_of_date, feature_version)
);

CREATE INDEX idx_income_stock_period  ON income_statements   (stock_id, period_end_date DESC);
CREATE INDEX idx_balance_stock_period ON balance_sheets       (stock_id, period_end_date DESC);
CREATE INDEX idx_cf_stock_period      ON cash_flow_statements (stock_id, period_end_date DESC);
CREATE INDEX idx_ features_stock_date  ON ann_feature_vectors  (stock_id, as_of_date DESC);
