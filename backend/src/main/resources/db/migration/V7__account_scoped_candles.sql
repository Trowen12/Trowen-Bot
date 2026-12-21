ALTER TABLE market_candles
    DROP CONSTRAINT IF EXISTS market_candles_broker_symbol_timeframe_candle_time_key,
    ALTER COLUMN broker TYPE VARCHAR(100),
    ALTER COLUMN symbol TYPE VARCHAR(50),
    ADD COLUMN account_id VARCHAR(200),
    ADD COLUMN real_volume BIGINT NOT NULL DEFAULT 0;

UPDATE market_candles
SET account_id = 'legacy:' || broker
WHERE account_id IS NULL;

ALTER TABLE market_candles
    ALTER COLUMN account_id SET NOT NULL;

ALTER TABLE market_candles
    ADD CONSTRAINT uq_market_candles_account_time
        UNIQUE (account_id, symbol, timeframe, candle_time);

CREATE INDEX idx_market_candles_account_time
    ON market_candles(account_id, symbol, timeframe, candle_time DESC);
