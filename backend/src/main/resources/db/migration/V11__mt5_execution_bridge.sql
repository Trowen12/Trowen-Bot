ALTER TABLE order_commands
    ADD COLUMN command_type VARCHAR(30) NOT NULL DEFAULT 'OPEN_MARKET',
    ADD COLUMN broker_server VARCHAR(100),
    ADD COLUMN terminal_id VARCHAR(200),
    ADD COLUMN execution_mode VARCHAR(30),
    ADD COLUMN target_position_ticket BIGINT,
    ADD COLUMN claimed_at TIMESTAMPTZ;

CREATE INDEX idx_order_commands_poll
    ON order_commands(account_id, broker_server, terminal_id, status, expires_at, created_at);

CREATE TABLE mt5_execution_reports (
    command_id UUID PRIMARY KEY REFERENCES order_commands(id),
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    terminal_id VARCHAR(200) NOT NULL,
    result_status VARCHAR(30) NOT NULL,
    broker_retcode INTEGER NOT NULL,
    broker_order_id BIGINT NOT NULL DEFAULT 0,
    broker_deal_id BIGINT NOT NULL DEFAULT 0,
    broker_position_id BIGINT NOT NULL DEFAULT 0,
    requested_volume NUMERIC(20, 8) NOT NULL,
    executed_volume NUMERIC(20, 8) NOT NULL,
    executed_price NUMERIC(20, 10) NOT NULL,
    broker_comment TEXT,
    reported_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
