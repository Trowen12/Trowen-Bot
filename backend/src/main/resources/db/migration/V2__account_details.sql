ALTER TABLE account_snapshots
    ADD COLUMN broker_name VARCHAR(100),
    ADD COLUMN broker_server VARCHAR(100),
    ADD COLUMN used_margin NUMERIC(20, 8),
    ADD COLUMN leverage BIGINT,
    ADD COLUMN trading_allowed BOOLEAN,
    ADD COLUMN account_type VARCHAR(20) NOT NULL DEFAULT 'UNKNOWN';

CREATE UNIQUE INDEX uq_account_snapshot_connection
    ON account_snapshots(broker, account_login, captured_at);

CREATE INDEX idx_account_snapshots_account_latest
    ON account_snapshots(account_login, broker, captured_at DESC);
