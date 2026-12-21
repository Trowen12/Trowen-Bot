package com.forexbot.strategy;

import org.springframework.stereotype.Component;

@Component
public class RangeMeanReversionStrategy implements TradingStrategy {
    @Override
    public String name() { return "RANGE_MEAN_REVERSION"; }

    @Override
    public TradeProposal evaluate(MarketAnalysisContext context) {
        var m5 = context.timeframe("M5");
        var m15 = context.timeframe("M15");
        var h1 = context.timeframe("H1");
        if (m5 == null || m15 == null || h1 == null) {
            return StrategySupport.noTrade(name(), context, "M5", "Required confirmation timeframe is unavailable");
        }
        if (m15.adx14() >= 20 || h1.adx14() >= 20 || context.spreadTicks().doubleValue() > 15) {
            return StrategySupport.noTrade(name(), context, "M5",
                    "Mean reversion is disabled in strong trends or above the spread limit");
        }
        String direction = m5.close() < m5.bollingerLower() && m5.rsi14() < 30
                ? "BUY"
                : m5.close() > m5.bollingerUpper() && m5.rsi14() > 70
                ? "SELL" : "NO_TRADE";
        if ("NO_TRADE".equals(direction)) {
            return StrategySupport.noTrade(name(), context, "M5",
                    "M5 price has not reached a Bollinger extreme with RSI confirmation");
        }
        double strength = Math.min(1, (100.0 - Math.max(m15.adx14(), h1.adx14())) / 100.0
                + Math.abs(m5.rsi14() - 50.0) / 100.0);
        return StrategySupport.proposal(name(), context, "M5", direction,
                "M5 close outside the Bollinger band with RSI extreme in a low-ADX M15/H1 range",
                1.5, 1.6, strength,
                "Price is at a confirmed range extreme; the proposal is restricted to non-trending conditions.");
    }
}
