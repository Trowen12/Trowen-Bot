ALTER TABLE market_ticks
    ADD COLUMN source_time TIMESTAMPTZ;

UPDATE market_ticks
SET source_time = received_at
WHERE source_time IS NULL;

ALTER TABLE market_ticks
    ALTER COLUMN source_time SET NOT NULL;

CREATE UNIQUE INDEX uq_market_ticks_account_symbol_source_time
    ON market_ticks(account_id, symbol, source_time);

CREATE INDEX idx_market_ticks_source_time
    ON market_ticks(account_id, symbol, source_time DESC);
