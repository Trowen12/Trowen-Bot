package com.forexbot.strategy;

import org.springframework.stereotype.Component;

@Component
public class MomentumScalpingStrategy implements TradingStrategy {
    @Override
    public String name() { return "MOMENTUM_SCALPING"; }

    @Override
    public TradeProposal evaluate(MarketAnalysisContext context) {
        var m1 = context.timeframe("M1");
        var m5 = context.timeframe("M5");
        var m15 = context.timeframe("M15");
        var h1 = context.timeframe("H1");
        if (m1 == null || m5 == null || m15 == null || h1 == null) {
            return StrategySupport.noTrade(name(), context, "M1", "Required confirmation timeframe is unavailable");
        }
        String direction = m1.trendDirection();
        boolean buy = "BUY".equals(direction);
        boolean aligned = buy || "SELL".equals(direction);
        aligned = aligned && direction.equals(m5.trendDirection())
                && direction.equals(m15.trendDirection())
                && direction.equals(h1.trendDirection());
        boolean momentum = buy
                ? m1.macdHistogram() > 0 && m5.macdHistogram() > 0
                    && m1.momentumPercent() > 0.03
                    && m1.rsi14() >= 55 && m1.rsi14() <= 72
                : m1.macdHistogram() < 0 && m5.macdHistogram() < 0
                    && m1.momentumPercent() < -0.03
                    && m1.rsi14() >= 28 && m1.rsi14() <= 45;
        if (!aligned || !momentum || m1.adx14() < 18 || context.spreadTicks().doubleValue() > 20) {
            return StrategySupport.noTrade(name(), context, "M1",
                    "M1/M5 momentum, M15/H1 trend, RSI, ADX and spread conditions do not all confirm");
        }
        double strength = Math.min(1, (m1.adx14() + m5.adx14()) / 100.0);
        return StrategySupport.proposal(name(), context, "M1", direction,
                "M1/M5 MACD and momentum align with M15/H1 trend",
                1.25, 1.7, strength,
                "Short-term momentum is aligned with the higher-timeframe trend and spread limit.");
    }
}
