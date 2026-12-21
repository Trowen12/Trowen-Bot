ALTER TABLE news_events
    ADD COLUMN country VARCHAR(3),
    ADD COLUMN event_name VARCHAR(300),
    ADD COLUMN event_category VARCHAR(100),
    ADD COLUMN previous_value TEXT,
    ADD COLUMN forecast_value TEXT,
    ADD COLUMN actual_value TEXT,
    ADD COLUMN revised_previous_value TEXT,
    ADD COLUMN data_as_of TIMESTAMPTZ,
    ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'RECEIVED';

CREATE INDEX idx_news_events_currency_time
    ON news_events(affected_currencies, published_at);

CREATE INDEX idx_news_events_impact_time
    ON news_events(impact_level, published_at);
