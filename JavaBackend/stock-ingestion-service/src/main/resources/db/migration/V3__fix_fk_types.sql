-- V3__fix_fk_types.sql
-- Fix stock_id foreign key columns from INTEGER to BIGINT across all tables

ALTER TABLE income_statements
    ALTER COLUMN stock_id TYPE BIGINT;

ALTER TABLE balance_sheets
    ALTER COLUMN stock_id TYPE BIGINT;

ALTER TABLE cash_flow_statements
    ALTER COLUMN stock_id TYPE BIGINT;

ALTER TABLE valuation_ratios
    ALTER COLUMN stock_id TYPE BIGINT;

ALTER TABLE ann_feature_vectors
    ALTER COLUMN stock_id TYPE BIGINT;