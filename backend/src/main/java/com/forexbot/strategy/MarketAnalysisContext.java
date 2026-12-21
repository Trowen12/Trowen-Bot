package com.forexbot.strategy;

import com.forexbot.service.TechnicalIndicatorService;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public record MarketAnalysisContext(
        String symbol,
        String brokerSymbol,
        BigDecimal bid,
        BigDecimal ask,
        BigDecimal tickSize,
        int digits,
        BigDecimal spreadTicks,
        Map<String, TechnicalIndicatorService.Analysis> timeframes,
        Instant evaluatedAt,
        Instant marketDataTime
) {
    public MarketAnalysisContext {
        timeframes = Map.copyOf(timeframes);
    }

    public TechnicalIndicatorService.Analysis timeframe(String name) {
        return timeframes.get(name);
    }

    public Instant signalCandleTime(String timeframe) {
        var analysis = timeframes.get(timeframe);
        return analysis == null ? evaluatedAt : analysis.candleTime();
    }
}
