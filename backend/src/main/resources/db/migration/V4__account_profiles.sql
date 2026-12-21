ALTER TABLE account_snapshots
    ADD COLUMN account_trade_mode INTEGER,
    ADD COLUMN stop_out_mode INTEGER,
    ADD COLUMN stop_out_level NUMERIC(20, 8),
    ADD COLUMN account_connected BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN terminal_id VARCHAR(200),
    ADD COLUMN heartbeat_at TIMESTAMPTZ;

CREATE TABLE accounts (
    id VARCHAR(200) PRIMARY KEY,
    account_login VARCHAR(80) NOT NULL,
    broker_name VARCHAR(100) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    account_currency VARCHAR(10) NOT NULL,
    account_type VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN',
    account_trade_mode INTEGER,
    trading_allowed BOOLEAN,
    stop_out_mode INTEGER,
    stop_out_level NUMERIC(20, 8),
    active BOOLEAN NOT NULL DEFAULT FALSE,
    connected BOOLEAN NOT NULL DEFAULT FALSE,
    terminal_id VARCHAR(200),
    leverage BIGINT,
    first_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at TIMESTAMPTZ NOT NULL,
    disconnected_at TIMESTAMPTZ,
    UNIQUE(broker_server, account_login)
);

CREATE INDEX idx_accounts_active ON accounts(active, connected);
CREATE INDEX idx_accounts_last_seen ON accounts(last_seen_at DESC);

UPDATE risk_settings
SET risk_per_trade = 0.00250
WHERE risk_per_trade = 0.01000;
