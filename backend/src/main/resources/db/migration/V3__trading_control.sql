CREATE TABLE risk_settings (
    id BIGSERIAL PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    mode VARCHAR(20) NOT NULL,
    risk_per_trade NUMERIC(8, 5) NOT NULL DEFAULT 0.01000,
    max_daily_loss NUMERIC(8, 5) NOT NULL DEFAULT 0.02000,
    max_weekly_loss NUMERIC(8, 5) NOT NULL DEFAULT 0.05000,
    max_drawdown NUMERIC(8, 5) NOT NULL DEFAULT 0.10000,
    max_positions INTEGER NOT NULL DEFAULT 3,
    max_exposure NUMERIC(8, 5) NOT NULL DEFAULT 0.20000,
    max_spread NUMERIC(20, 10) NOT NULL DEFAULT 0.000300,
    min_margin_level NUMERIC(20, 8) NOT NULL DEFAULT 500,
    emergency_stopped BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE(account_id, mode)
);

CREATE TABLE bot_state (
    id SMALLINT PRIMARY KEY,
    trading_mode VARCHAR(20) NOT NULL DEFAULT 'MONITOR_ONLY',
    bot_status VARCHAR(20) NOT NULL DEFAULT 'STOPPED',
    active_account_id VARCHAR(200),
    live_authorized BOOLEAN NOT NULL DEFAULT FALSE,
    emergency_stopped BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO bot_state(id) VALUES (1);

CREATE TABLE order_commands (
    id UUID PRIMARY KEY,
    signal_id UUID,
    account_id VARCHAR(200) NOT NULL,
    idempotency_key VARCHAR(150) NOT NULL UNIQUE,
    symbol VARCHAR(20) NOT NULL,
    direction VARCHAR(10) NOT NULL,
    volume NUMERIC(20, 8) NOT NULL,
    stop_loss NUMERIC(20, 10),
    take_profit NUMERIC(20, 10),
    expires_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(30) NOT NULL,
    risk_explanation TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_order_commands_account_status
    ON order_commands(account_id, status, expires_at);
