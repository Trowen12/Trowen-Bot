CREATE TABLE news_provider_syncs (
    id UUID PRIMARY KEY,
    provider VARCHAR(50) NOT NULL,
    status VARCHAR(30) NOT NULL,
    ingested_count INTEGER NOT NULL DEFAULT 0,
    error TEXT,
    synced_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_news_provider_syncs_provider ON news_provider_syncs(provider, synced_at DESC);
CREATE INDEX idx_news_provider_syncs_synced ON news_provider_syncs(synced_at DESC);
