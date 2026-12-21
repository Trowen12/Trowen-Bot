CREATE TABLE mt5_position_snapshots (
    id UUID PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    terminal_id VARCHAR(200) NOT NULL,
    position_ticket BIGINT NOT NULL,
    position_identifier BIGINT NOT NULL,
    symbol VARCHAR(100) NOT NULL,
    direction VARCHAR(4) NOT NULL,
    volume NUMERIC(20, 8) NOT NULL,
    open_price NUMERIC(20, 10) NOT NULL,
    stop_loss NUMERIC(20, 10) NOT NULL,
    take_profit NUMERIC(20, 10) NOT NULL,
    profit NUMERIC(20, 8) NOT NULL,
    swap NUMERIC(20, 8) NOT NULL,
    active BOOLEAN NOT NULL,
    observed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_mt5_position_snapshot_identity
        UNIQUE (account_id, broker_server, terminal_id, position_ticket)
);

CREATE INDEX idx_mt5_position_snapshots_active
    ON mt5_position_snapshots(account_id, broker_server, terminal_id, active, observed_at);
