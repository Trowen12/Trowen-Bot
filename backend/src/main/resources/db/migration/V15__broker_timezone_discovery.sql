CREATE TABLE broker_time_zone_observations (
    broker_server VARCHAR(100) PRIMARY KEY,
    broker_name VARCHAR(100),
    account_currency VARCHAR(10),
    utc_offset_seconds INTEGER NOT NULL,
    server_time_local TIMESTAMP,
    observed_at TIMESTAMPTZ NOT NULL,
    candidate_zone_ids TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE market_candles
    ADD COLUMN timezone_confidence VARCHAR(30);

ALTER TABLE mt5_closed_trades
    ADD COLUMN timezone_confidence VARCHAR(30);
