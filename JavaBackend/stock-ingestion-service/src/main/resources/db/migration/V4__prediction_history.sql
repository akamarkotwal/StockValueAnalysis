CREATE TABLE prediction_history (
    id                  BIGSERIAL PRIMARY KEY,
    ticker              VARCHAR(20)    NOT NULL,
    predicted_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    price_at_prediction NUMERIC(12,2),
    predicted_direction VARCHAR(10),
    predicted_valuation VARCHAR(20),
    value_score         NUMERIC(5,2),
    evaluation_due_at   TIMESTAMPTZ    NOT NULL,
    price_at_evaluation NUMERIC(12,2),
    actual_direction    VARCHAR(10),
    direction_correct   BOOLEAN,
    evaluated_at        TIMESTAMPTZ,
    status              VARCHAR(10)    NOT NULL DEFAULT 'PENDING'
);

CREATE INDEX idx_ph_ticker ON prediction_history(ticker);
CREATE INDEX idx_ph_status ON prediction_history(status);
CREATE INDEX idx_ph_due    ON prediction_history(evaluation_due_at);
