ALTER TABLE risk_settings
    ALTER COLUMN risk_per_trade SET DEFAULT 0.00250;

UPDATE risk_settings
SET risk_per_trade = 0.00250
WHERE risk_per_trade = 0.01000;

CREATE TABLE market_ticks (
    id BIGSERIAL PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    symbol VARCHAR(50) NOT NULL,
    canonical_symbol VARCHAR(20) NOT NULL,
    bid NUMERIC(20, 10) NOT NULL,
    ask NUMERIC(20, 10) NOT NULL,
    spread NUMERIC(20, 10) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT chk_market_tick_prices CHECK (bid > 0 AND ask >= bid)
);

CREATE INDEX idx_market_ticks_account_symbol_time
    ON market_ticks(account_id, symbol, received_at DESC);
