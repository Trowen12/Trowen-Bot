ALTER TABLE strategy_decisions
    ADD COLUMN minimum_risk_usd NUMERIC(20, 8),
    ADD COLUMN maximum_risk_usd NUMERIC(20, 8),
    ADD COLUMN selected_risk_usd NUMERIC(20, 8),
    ADD COLUMN permitted_risk_usd NUMERIC(20, 8),
    ADD COLUMN actual_risk_usd NUMERIC(20, 8),
    ADD COLUMN risk_percent_of_equity NUMERIC(12, 8),
    ADD COLUMN selected_risk_level VARCHAR(30),
    ADD COLUMN risk_selection_reason TEXT,
    ADD COLUMN expected_profit_usd NUMERIC(20, 8),
    ADD COLUMN remaining_daily_loss_usd NUMERIC(20, 8),
    ADD COLUMN remaining_weekly_loss_usd NUMERIC(20, 8);
