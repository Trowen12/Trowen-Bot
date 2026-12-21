CREATE TABLE news_event_observations (
    id BIGSERIAL PRIMARY KEY,
    event_id BIGINT NOT NULL REFERENCES news_events(id),
    observed_at TIMESTAMPTZ NOT NULL,
    data_as_of TIMESTAMPTZ NOT NULL,
    previous_value TEXT,
    forecast_value TEXT,
    actual_value TEXT,
    revised_previous_value TEXT
);

CREATE INDEX idx_news_observations_event_time
    ON news_event_observations(event_id, observed_at DESC);
