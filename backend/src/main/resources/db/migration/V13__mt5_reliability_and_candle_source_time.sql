ALTER TABLE order_commands
    ADD COLUMN target_position_identifier BIGINT;

ALTER TABLE market_candles
    ADD COLUMN source_time_local TIMESTAMP,
    ADD COLUMN source_time_zone VARCHAR(100),
    ADD COLUMN received_at TIMESTAMPTZ;

UPDATE market_candles
SET received_at = NOW()
WHERE received_at IS NULL;

ALTER TABLE market_candles
    ALTER COLUMN received_at SET NOT NULL;

CREATE TABLE mt5_execution_audit_events (
    id UUID PRIMARY KEY,
    command_id UUID REFERENCES order_commands(id),
    event_type VARCHAR(40) NOT NULL,
    account_id VARCHAR(200) NOT NULL,
    broker_server VARCHAR(100) NOT NULL,
    terminal_id VARCHAR(200) NOT NULL,
    command_status VARCHAR(30),
    details TEXT,
    occurred_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_mt5_execution_audit_command
    ON mt5_execution_audit_events(command_id, occurred_at);
