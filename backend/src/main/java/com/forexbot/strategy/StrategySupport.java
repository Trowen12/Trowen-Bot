package com.forexbot.strategy;

import com.forexbot.service.TechnicalIndicatorService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;

final class StrategySupport {
    private StrategySupport() {}

    static TradeProposal noTrade(
            String strategy,
            MarketAnalysisContext context,
            String timeframe,
            String reason) {
        return new TradeProposal(
                strategy,
                context.symbol(),
                context.brokerSymbol(),
                timeframe,
                "NO_TRADE",
                "No entry conditions satisfied",
                null,
                null,
                null,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                indicatorValues(context),
                reason,
                context.evaluatedAt(),
                context.signalCandleTime(timeframe));
    }

    static TradeProposal proposal(
            String strategy,
            MarketAnalysisContext context,
            String timeframe,
            String direction,
            String conditions,
            double stopAtrMultiple,
            double rewardRisk,
            double strength,
            String explanation) {
        TechnicalIndicatorService.Analysis primary = context.timeframe(timeframe);
        double entry = "BUY".equals(direction)
                ? context.ask().doubleValue() : context.bid().doubleValue();
        double distance = primary.atr14() * stopAtrMultiple;
        double stop = "BUY".equals(direction) ? entry - distance : entry + distance;
        double reward = distance * rewardRisk;
        double target = "BUY".equals(direction) ? entry + reward : entry - reward;
        BigDecimal entryPrice = roundToTick(entry, context.tickSize(), context.digits(), RoundingMode.HALF_UP);
        BigDecimal stopLoss = roundToTick(
                stop, context.tickSize(), context.digits(),
                "BUY".equals(direction) ? RoundingMode.DOWN : RoundingMode.UP);
        BigDecimal takeProfit = roundToTick(
                target, context.tickSize(), context.digits(),
                "BUY".equals(direction) ? RoundingMode.UP : RoundingMode.DOWN);
        BigDecimal actualRisk = entryPrice.subtract(stopLoss).abs();
        BigDecimal actualReward = takeProfit.subtract(entryPrice).abs();
        BigDecimal rr = actualRisk.signum() == 0
                ? BigDecimal.ZERO
                : actualReward.divide(actualRisk, 6, RoundingMode.DOWN);
        return new TradeProposal(
                strategy,
                context.symbol(),
                context.brokerSymbol(),
                timeframe,
                direction,
                conditions,
                entryPrice,
                stopLoss,
                takeProfit,
                rr,
                BigDecimal.valueOf(Math.max(0, Math.min(1, strength))),
                indicatorValues(context),
                explanation,
                context.evaluatedAt(),
                primary.candleTime());
    }

    static Map<String, Double> indicatorValues(MarketAnalysisContext context) {
        Map<String, Double> values = new LinkedHashMap<>();
        values.put("bid", context.bid().doubleValue());
        values.put("ask", context.ask().doubleValue());
        values.put("spreadTicks", context.spreadTicks().doubleValue());
        context.timeframes().forEach((timeframe, analysis) -> {
            values.put(timeframe + ".close", analysis.close());
            values.put(timeframe + ".ema9", analysis.ema9());
            values.put(timeframe + ".ema21", analysis.ema21());
            values.put(timeframe + ".ema50", analysis.ema50());
            values.put(timeframe + ".rsi14", analysis.rsi14());
            values.put(timeframe + ".atr14", analysis.atr14());
            values.put(timeframe + ".macd", analysis.macd());
            values.put(timeframe + ".macdSignal", analysis.macdSignal());
            values.put(timeframe + ".adx14", analysis.adx14());
            values.put(timeframe + ".bollingerUpper", analysis.bollingerUpper());
            values.put(timeframe + ".bollingerLower", analysis.bollingerLower());
            values.put(timeframe + ".momentumPercent", analysis.momentumPercent());
            values.put(timeframe + ".support", analysis.support());
            values.put(timeframe + ".resistance", analysis.resistance());
            values.put(timeframe + ".bullishEngulfing", analysis.bullishEngulfing() ? 1.0 : 0.0);
            values.put(timeframe + ".bearishEngulfing", analysis.bearishEngulfing() ? 1.0 : 0.0);
        });
        return Map.copyOf(values);
    }

    static BigDecimal roundToTick(double price, BigDecimal tickSize, int digits, RoundingMode mode) {
        BigDecimal raw = BigDecimal.valueOf(price);
        BigDecimal ticks = raw.divide(tickSize, 0, mode);
        return ticks.multiply(tickSize).setScale(digits, RoundingMode.HALF_UP);
    }
}
