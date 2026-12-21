package com.forexbot.strategy;

import com.forexbot.service.TechnicalIndicatorService;
import org.springframework.stereotype.Component;

@Component
public class TrendFollowingStrategy implements TradingStrategy {
    @Override
    public String name() { return "TREND_FOLLOWING"; }

    @Override
    public TradeProposal evaluate(MarketAnalysisContext context) {
        var h4 = context.timeframe("H4");
        var h1 = context.timeframe("H1");
        var m15 = context.timeframe("M15");
        var m5 = context.timeframe("M5");
        if (h4 == null || h1 == null || m15 == null || m5 == null) {
            return StrategySupport.noTrade(name(), context, "M15", "Required confirmation timeframe is unavailable");
        }
        String direction = h4.trendDirection();
        if (!direction.equals(h1.trendDirection())
                || !direction.equals(m15.trendDirection())
                || !direction.equals(m5.trendDirection())
                || "RANGE".equals(direction)
                || h4.adx14() < 18 || h1.adx14() < 18 || m15.adx14() < 18) {
            return StrategySupport.noTrade(name(), context, "M15",
                    "H4, H1, M15 and M5 must confirm one directional trend with ADX strength");
        }
        boolean buy = "BUY".equals(direction);
        if ((buy && (m15.rsi14() < 50 || m15.rsi14() > 70))
                || (!buy && (m15.rsi14() < 30 || m15.rsi14() > 50))) {
            return StrategySupport.noTrade(name(), context, "M15", "M15 RSI is outside the trend-entry range");
        }
        double strength = Math.min(1, (h4.adx14() + h1.adx14() + m15.adx14()) / 120.0);
        return StrategySupport.proposal(name(), context, "M15", direction,
                "H4/H1/M15/M5 trend alignment; M15 EMA stack and RSI confirmation",
                1.5, 1.8, strength,
                "Higher-timeframe trend, M15 momentum and M5 direction agree.");
    }
}
