package com.forexbot.strategy;

import com.forexbot.service.TechnicalIndicatorService.Analysis;
import org.springframework.stereotype.Component;

@Component
public class SupportResistanceReversalStrategy implements TradingStrategy {
    private static final double MAX_HIGHER_TIMEFRAME_ADX = 25.0;
    private static final double LEVEL_TOLERANCE_ATR = 0.25;

    @Override
    public String name() {
        return "SUPPORT_RESISTANCE_REVERSAL";
    }

    @Override
    public TradeProposal evaluate(MarketAnalysisContext context) {
        Analysis h1 = context.timeframe("H1");
        Analysis m15 = context.timeframe("M15");
        Analysis m5 = context.timeframe("M5");
        if (h1 == null || m15 == null || m5 == null
                || !Double.isFinite(m15.atr14()) || m15.atr14() <= 0
                || !Double.isFinite(m15.support()) || !Double.isFinite(m15.resistance())) {
            return StrategySupport.noTrade(
                    name(), context, "M15", "H1, M15, or M5 reversal inputs are unavailable");
        }
        if (h1.adx14() > MAX_HIGHER_TIMEFRAME_ADX) {
            return StrategySupport.noTrade(
                    name(), context, "M15", "Higher-timeframe trend strength is too high for a reversal entry");
        }

        double tolerance = m15.atr14() * LEVEL_TOLERANCE_ATR;
        double distanceToSupport = Math.abs(m15.close() - m15.support());
        double distanceToResistance = Math.abs(m15.close() - m15.resistance());
        boolean buy = distanceToSupport <= tolerance
                && m15.rsi14() <= 35
                && m5.bullishEngulfing();
        boolean sell = distanceToResistance <= tolerance
                && m15.rsi14() >= 65
                && m5.bearishEngulfing();
        if (buy == sell) {
            return StrategySupport.noTrade(
                    name(), context, "M15",
                    "A single support/resistance extreme, RSI condition, and closed M5 engulfing confirmation are required");
        }

        boolean bullish = buy;
        double levelDistance = bullish ? distanceToSupport : distanceToResistance;
        double levelScore = Math.max(0, 1.0 - levelDistance / tolerance);
        double rsiScore = bullish
                ? Math.max(0, Math.min(1, (35.0 - m15.rsi14()) / 20.0))
                : Math.max(0, Math.min(1, (m15.rsi14() - 65.0) / 20.0));
        double higherTimeframeScore = Math.max(
                0, 1.0 - h1.adx14() / MAX_HIGHER_TIMEFRAME_ADX);
        double strength = 0.45 * levelScore + 0.35 * rsiScore + 0.20 * higherTimeframeScore;
        String direction = bullish ? "BUY" : "SELL";
        String pattern = bullish ? "bullish" : "bearish";
        return StrategySupport.proposal(
                name(), context, "M15", direction,
                "M15 " + (bullish ? "support" : "resistance")
                        + " proximity and RSI extreme confirmed by a closed M5 " + pattern + " engulfing candle",
                1.5, 2.0, strength,
                "Reversal requires a measured M15 level touch, RSI extreme, closed-candle price-action confirmation, "
                        + "and H1 ADX no higher than " + MAX_HIGHER_TIMEFRAME_ADX + ".");
    }
}
