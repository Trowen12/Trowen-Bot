package com.forexbot.strategy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record TradeProposal(
        String strategyName,
        String symbol,
        String brokerSymbol,
        String timeframe,
        String direction,
        String entryConditions,
        BigDecimal proposedEntryPrice,
        BigDecimal stopLoss,
        BigDecimal takeProfit,
        BigDecimal riskRewardRatio,
        BigDecimal signalStrength,
        Map<String, Double> supportingIndicators,
        String explanation,
        Instant timestamp,
        Instant signalCandleTime
) {
    public boolean isTrade() {
        return "BUY".equals(direction) || "SELL".equals(direction);
    }
}
