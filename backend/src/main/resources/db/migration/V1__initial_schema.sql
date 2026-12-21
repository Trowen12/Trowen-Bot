CREATE TABLE bot_settings (
    id BIGSERIAL PRIMARY KEY,
    setting_key VARCHAR(100) NOT NULL UNIQUE,
    setting_value JSONB NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE account_snapshots (
    id BIGSERIAL PRIMARY KEY,
    broker VARCHAR(40) NOT NULL,
    account_login VARCHAR(80),
    account_currency VARCHAR(10),
    balance NUMERIC(20, 8),
    equity NUMERIC(20, 8),
    free_margin NUMERIC(20, 8),
    margin_level NUMERIC(20, 8),
    captured_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE market_candles (
    id BIGSERIAL PRIMARY KEY,
    broker VARCHAR(40) NOT NULL,
    symbol VARCHAR(20) NOT NULL,
    timeframe VARCHAR(10) NOT NULL,
    candle_time TIMESTAMPTZ NOT NULL,
    open_price NUMERIC(20, 10) NOT NULL,
    high_price NUMERIC(20, 10) NOT NULL,
    low_price NUMERIC(20, 10) NOT NULL,
    close_price NUMERIC(20, 10) NOT NULL,
    tick_volume BIGINT,
    UNIQUE (broker, symbol, timeframe, candle_time)
);

CREATE TABLE news_events (
    id BIGSERIAL PRIMARY KEY,
    source VARCHAR(150) NOT NULL,
    external_id VARCHAR(200),
    headline TEXT NOT NULL,
    body TEXT,
    affected_currencies VARCHAR(100),
    impact_level VARCHAR(30),
    published_at TIMESTAMPTZ,
    received_at TIMESTAMPTZ NOT NULL,
    source_url TEXT,
    UNIQUE (source, external_id)
);

CREATE TABLE trade_signals (
    id UUID PRIMARY KEY,
    symbol VARCHAR(20) NOT NULL,
    direction VARCHAR(10) NOT NULL,
    strategy_name VARCHAR(100) NOT NULL,
    timeframe VARCHAR(10) NOT NULL,
    entry_price NUMERIC(20, 10),
    stop_loss NUMERIC(20, 10),
    take_profit NUMERIC(20, 10),
    confidence NUMERIC(6, 5),
    decision VARCHAR(20) NOT NULL,
    rejection_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE execution_orders (
    id UUID PRIMARY KEY,
    signal_id UUID REFERENCES trade_signals(id),
    broker_order_id VARCHAR(100),
    idempotency_key VARCHAR(150) NOT NULL UNIQUE,
    symbol VARCHAR(20) NOT NULL,
    side VARCHAR(10) NOT NULL,
    requested_volume NUMERIC(20, 8) NOT NULL,
    filled_volume NUMERIC(20, 8),
    average_fill_price NUMERIC(20, 10),
    status VARCHAR(30) NOT NULL,
    submitted_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE risk_decisions (
    id BIGSERIAL PRIMARY KEY,
    signal_id UUID REFERENCES trade_signals(id),
    permitted_risk_amount NUMERIC(20, 8),
    calculated_volume NUMERIC(20, 8),
    approved_volume NUMERIC(20, 8),
    decision VARCHAR(20) NOT NULL,
    explanation TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_candles_symbol_time ON market_candles(symbol, timeframe, candle_time DESC);
CREATE INDEX idx_news_received_at ON news_events(received_at DESC);
CREATE INDEX idx_signals_created_at ON trade_signals(created_at DESC);
CREATE INDEX idx_orders_status ON execution_orders(status);
