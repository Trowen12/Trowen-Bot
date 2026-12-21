package com.forexbot.strategy;

import org.springframework.stereotype.Component;

@Component
public class BreakoutStrategy implements TradingStrategy {
    @Override
    public String name() { return "BREAKOUT"; }

    @Override
    public TradeProposal evaluate(MarketAnalysisContext context) {
        var m5 = context.timeframe("M5");
        var m15 = context.timeframe("M15");
        var h1 = context.timeframe("H1");
        if (m5 == null || m15 == null || h1 == null) {
            return StrategySupport.noTrade(name(), context, "M15", "Required confirmation timeframe is unavailable");
        }
        double breakoutBuffer = m15.atr14() * 0.1;
        String direction = m15.close() > m15.resistance() + breakoutBuffer
                ? "BUY"
                : m15.close() < m15.support() - breakoutBuffer
                ? "SELL" : "NO_TRADE";
        boolean confirmation = "BUY".equals(direction)
                ? m5.trendDirection().equals("BUY") && m5.macdHistogram() > 0
                : "SELL".equals(direction)
                && m5.trendDirection().equals("SELL") && m5.macdHistogram() < 0;
        boolean higherTrend = h1.trendDirection().equals(direction)
                || h1.adx14() < 18;
        if ("NO_TRADE".equals(direction) || !confirmation || !higherTrend
                || context.spreadTicks().doubleValue() > 20) {
            return StrategySupport.noTrade(name(), context, "M15",
                    "M15 close must break prior 20-candle structure with M5 and H1 confirmation");
        }
        double strength = Math.min(1, (m15.adx14() + m5.adx14()) / 100.0);
        return StrategySupport.proposal(name(), context, "M15", direction,
                "M15 close beyond prior 20-candle support/resistance with ATR buffer and M5 confirmation",
                1.5, 1.8, strength,
                "A closed M15 candle broke prior structure; M5 momentum and H1 context confirm.");
    }
}
