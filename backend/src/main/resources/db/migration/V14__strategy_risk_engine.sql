ALTER TABLE accounts
    ADD COLUMN last_position_snapshot_at TIMESTAMPTZ;

ALTER TABLE order_commands
    ADD COLUMN IF NOT EXISTS signal_id UUID,
    ADD COLUMN IF NOT EXISTS reference_price NUMERIC(20, 10),
    ADD COLUMN IF NOT EXISTS max_slippage_ticks INTEGER;

CREATE TABLE strategy_decisions (
    id UUID PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    terminal_id VARCHAR(200) NOT NULL,
    symbol VARCHAR(20) NOT NULL,
    broker_symbol VARCHAR(50) NOT NULL,
    timeframe VARCHAR(10) NOT NULL,
    strategy_name VARCHAR(100) NOT NULL,
    direction VARCHAR(10) NOT NULL,
    entry_price NUMERIC(20, 10),
    stop_loss NUMERIC(20, 10),
    take_profit NUMERIC(20, 10),
    risk_reward_ratio NUMERIC(12, 6),
    signal_strength NUMERIC(8, 6),
    supporting_indicators TEXT NOT NULL,
    entry_conditions TEXT NOT NULL,
    explanation TEXT NOT NULL,
    data_status VARCHAR(30) NOT NULL,
    decision_status VARCHAR(40) NOT NULL,
    risk_amount NUMERIC(20, 8),
    approved_volume NUMERIC(20, 8),
    risk_explanation TEXT,
    command_id UUID,
    source_candle_time TIMESTAMPTZ NOT NULL,
    evaluated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_strategy_decision_candle
        UNIQUE (account_id, terminal_id, symbol, strategy_name, source_candle_time)
);

CREATE INDEX idx_strategy_decisions_latest
    ON strategy_decisions(account_id, evaluated_at DESC);

ALTER TABLE order_commands
    ADD CONSTRAINT fk_order_command_strategy_decision
        FOREIGN KEY (signal_id) REFERENCES strategy_decisions(id);

CREATE TABLE mt5_closed_trades (
    id UUID PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    terminal_id VARCHAR(200) NOT NULL,
    deal_ticket BIGINT NOT NULL,
    position_identifier BIGINT NOT NULL,
    symbol VARCHAR(100) NOT NULL,
    realized_pnl NUMERIC(20, 8) NOT NULL,
    closed_at TIMESTAMPTZ NOT NULL,
    source_time_local TIMESTAMP NOT NULL,
    source_time_zone VARCHAR(100) NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_mt5_closed_trade_deal
        UNIQUE (account_id, broker_server, terminal_id, deal_ticket)
);

CREATE INDEX idx_mt5_closed_trades_streak
    ON mt5_closed_trades(account_id, broker_server, terminal_id, closed_at DESC);

CREATE TABLE mt5_closed_trade_syncs (
    id UUID PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    terminal_id VARCHAR(200) NOT NULL,
    synced_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_mt5_closed_trade_sync_identity
        UNIQUE (account_id, broker_server, terminal_id)
);
