-- V2__fix_id_types.sql
-- Fix SERIAL → BIGINT for tables that have an id column
-- Note: valuation_ratios uses composite PK (ticker, date) — no id column to alter

ALTER TABLE stocks
ALTER COLUMN id TYPE BIGINT;

ALTER TABLE income_statements
ALTER COLUMN id TYPE BIGINT;

ALTER TABLE balance_sheets
ALTER COLUMN id TYPE BIGINT;

ALTER TABLE cash_flow_statements
ALTER COLUMN id TYPE BIGINT;

ALTER TABLE ann_feature_vectors
ALTER COLUMN id TYPE BIGINT;