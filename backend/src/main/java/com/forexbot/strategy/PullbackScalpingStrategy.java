package com.forexbot.strategy;

import org.springframework.stereotype.Component;

@Component
public class PullbackScalpingStrategy implements TradingStrategy {
    @Override
    public String name() { return "PULLBACK_SCALPING"; }

    @Override
    public TradeProposal evaluate(MarketAnalysisContext context) {
        var m5 = context.timeframe("M5");
        var m15 = context.timeframe("M15");
        var h1 = context.timeframe("H1");
        var h4 = context.timeframe("H4");
        if (m5 == null || m15 == null || h1 == null || h4 == null) {
            return StrategySupport.noTrade(name(), context, "M5", "Required confirmation timeframe is unavailable");
        }
        String direction = h1.trendDirection();
        boolean buy = "BUY".equals(direction);
        boolean higherTrend = (buy || "SELL".equals(direction))
                && direction.equals(h4.trendDirection())
                && direction.equals(m15.trendDirection())
                && direction.equals(m5.trendDirection());
        double pullbackDistance = Math.abs(m5.close() - m5.ema21());
        boolean reclaimed = buy ? m5.close() > m5.ema9() : m5.close() < m5.ema9();
        boolean rsiReady = buy
                ? m5.rsi14() >= 45 && m5.rsi14() <= 62
                : m5.rsi14() >= 38 && m5.rsi14() <= 55;
        if (!higherTrend || !reclaimed || !rsiReady
                || pullbackDistance > m5.atr14() * 0.55
                || context.spreadTicks().doubleValue() > 20) {
            return StrategySupport.noTrade(name(), context, "M5",
                    "Trend alignment, EMA21 pullback, EMA9 reclaim, RSI or spread confirmation failed");
        }
        double strength = Math.min(1, h1.adx14() / 45.0);
        return StrategySupport.proposal(name(), context, "M5", direction,
                "H4/H1/M15/M5 trend alignment with an M5 EMA21 pullback and EMA9 reclaim",
                1.35, 1.7, strength,
                "A controlled M5 pullback has resumed in the aligned higher-timeframe direction.");
    }
}
