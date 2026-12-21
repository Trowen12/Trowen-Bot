CREATE TABLE symbol_specs (
    id BIGSERIAL PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    symbol VARCHAR(50) NOT NULL,
    canonical_symbol VARCHAR(20) NOT NULL,
    digits INTEGER,
    tick_size NUMERIC(20, 10),
    tick_value NUMERIC(20, 10),
    contract_size NUMERIC(20, 10),
    minimum_volume NUMERIC(20, 8),
    maximum_volume NUMERIC(20, 8),
    volume_step NUMERIC(20, 8),
    stop_level_points BIGINT,
    freeze_level_points BIGINT,
    spread NUMERIC(20, 10),
    trade_allowed BOOLEAN NOT NULL DEFAULT FALSE,
    filling_mode INTEGER,
    order_mode INTEGER,
    margin_initial NUMERIC(20, 10),
    margin_maintenance NUMERIC(20, 10),
    bid NUMERIC(20, 10),
    ask NUMERIC(20, 10),
    captured_at TIMESTAMPTZ NOT NULL,
    UNIQUE(account_id, symbol)
);

CREATE INDEX idx_symbol_specs_lookup
    ON symbol_specs(account_id, canonical_symbol, symbol);
