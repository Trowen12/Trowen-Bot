package com.forexbot.strategy;

import org.springframework.stereotype.Component;

@Component
public class HighFrequencyMomentumStrategy implements TradingStrategy {
    @Override
    public String name() {
        return "HIGH_FREQUENCY_MOMENTUM";
    }

    @Override
    public TradeProposal evaluate(MarketAnalysisContext context) {
        var m1 = context.timeframe("M1");
        var m5 = context.timeframe("M5");
        if (m1 == null) {
            return StrategySupport.noTrade(
                    name(), context, "M1", "M1 momentum inputs are unavailable");
        }

        String direction = m1.trendDirection();
        boolean buy = "BUY".equals(direction);
        boolean sell = "SELL".equals(direction);
        boolean momentum = buy
                ? m1.macdHistogram() > 0 && m1.momentumPercent() > 0.001
                    && m1.rsi14() >= 50 && m1.rsi14() <= 80
                : sell && m1.macdHistogram() < 0 && m1.momentumPercent() < -0.001
                    && m1.rsi14() >= 20 && m1.rsi14() <= 50;
        if (!(buy || sell) || !momentum || m1.adx14() < 12
                || context.spreadTicks().doubleValue() > 30) {
            return StrategySupport.noTrade(
                    name(), context, "M1",
                    "M1 momentum, ADX, RSI, or spread conditions do not confirm");
        }

        double strength = Math.min(1,
                (m1.adx14() + (m5 == null ? 0 : m5.adx14())) / 100.0);
        return StrategySupport.proposal(
                name(), context, "M1", direction,
                "M1 directional momentum with a short-term ADX and RSI filter",
                0.7, 1.7, strength,
                "Short-term M1 momentum remains within the spread and risk limits.");
    }
}
