CREATE TABLE backtest_runs (
    id UUID PRIMARY KEY,
    account_id VARCHAR(200) NOT NULL,
    symbol VARCHAR(50) NOT NULL,
    timeframe VARCHAR(10) NOT NULL,
    parameters TEXT NOT NULL,
    status VARCHAR(30) NOT NULL,
    metrics TEXT,
    trades TEXT,
    error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_backtest_runs_created ON backtest_runs(created_at DESC);
