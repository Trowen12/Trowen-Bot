CREATE TABLE ai_advisories (
    id UUID PRIMARY KEY,
    symbol VARCHAR(50) NOT NULL,
    provider VARCHAR(50) NOT NULL,
    model VARCHAR(100),
    status VARCHAR(30) NOT NULL,
    latency_ms BIGINT,
    summary TEXT,
    analysis TEXT,
    error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ai_advisories_symbol_created ON ai_advisories(symbol, created_at DESC);
CREATE INDEX idx_ai_advisories_created ON ai_advisories(created_at DESC);
