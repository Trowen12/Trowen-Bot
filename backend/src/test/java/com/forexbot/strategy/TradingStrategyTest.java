package com.forexbot.strategy;

import com.forexbot.service.TechnicalIndicatorService.Analysis;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TradingStrategyTest {
    private final Instant candleTime = Instant.parse("2026-12-09T08:00:00Z");
    private final Instant now = Instant.parse("2026-12-09T08:05:00Z");

    @Test
    void trendFollowingRequiresAllFourTimeframesToAgree() {
        var strategy = new TrendFollowingStrategy();
        var aligned = strategy.evaluate(context(Map.of(
                "H4", analysis("H4", "BUY", 26, 60),
                "H1", analysis("H1", "BUY", 25, 58),
                "M15", analysis("M15", "BUY", 24, 57),
                "M5", analysis("M5", "BUY", 22, 56))));
        assertEquals("BUY", aligned.direction());

        var conflict = strategy.evaluate(context(Map.of(
                "H4", analysis("H4", "BUY", 26, 60),
                "H1", analysis("H1", "SELL", 25, 58),
                "M15", analysis("M15", "BUY", 24, 57),
                "M5", analysis("M5", "BUY", 22, 56))));
        assertEquals("NO_TRADE", conflict.direction());
    }

    @Test
    void momentumScalpingNeedsAlignedMomentumAndSpread() {
        var strategy = new MomentumScalpingStrategy();
        var valid = strategy.evaluate(context(Map.of(
                "M1", analysis("M1", "BUY", 28, 62),
                "M5", analysis("M5", "BUY", 25, 60),
                "M15", analysis("M15", "BUY", 24, 58),
                "H1", analysis("H1", "BUY", 22, 57))));
        assertEquals("BUY", valid.direction());

        var wideSpread = strategy.evaluate(contextWithSpread(Map.of(
                "M1", analysis("M1", "BUY", 28, 62),
                "M5", analysis("M5", "BUY", 25, 60),
                "M15", analysis("M15", "BUY", 24, 58),
                "H1", analysis("H1", "BUY", 22, 57)), "21"));
        assertEquals("NO_TRADE", wideSpread.direction());
    }

    @Test
    void highFrequencyMomentumUsesM1WithoutHigherTimeframeAlignment() {
        var strategy = new HighFrequencyMomentumStrategy();
        var valid = strategy.evaluate(context(Map.of(
                "M1", analysis("M1", "BUY", 28, 62),
                "M5", analysis("M5", "BUY", 25, 60))));
        assertEquals("BUY", valid.direction());

        var range = strategy.evaluate(context(Map.of(
                "M1", analysis("M1", "RANGE", 28, 62),
                "M5", analysis("M5", "BUY", 25, 60))));
        assertEquals("NO_TRADE", range.direction());
    }

    @Test
    void pullbackRequiresHigherTimeframeAlignmentAndReclaim() {
        var strategy = new PullbackScalpingStrategy();
        var valid = strategy.evaluate(context(Map.of(
                "M5", analysis("M5", "BUY", 20, 50),
                "M15", analysis("M15", "BUY", 24, 55),
                "H1", analysis("H1", "BUY", 25, 58),
                "H4", analysis("H4", "BUY", 26, 59))));
        assertEquals("BUY", valid.direction());

        var withoutReclaim = strategy.evaluate(context(Map.of(
                "M5", analysis("M5", "BUY", 20, 50, 1.099, 1.100, 1.101),
                "M15", analysis("M15", "BUY", 24, 55),
                "H1", analysis("H1", "BUY", 25, 58),
                "H4", analysis("H4", "BUY", 26, 59))));
        assertEquals("NO_TRADE", withoutReclaim.direction());
    }

    @Test
    void rangeStrategyOnlyTradesConfirmedBandExtremeInLowAdx() {
        var strategy = new RangeMeanReversionStrategy();
        var valid = strategy.evaluate(context(Map.of(
                "M5", analysis("M5", "RANGE", 12, 20, 1.0, 1.01, 1.03),
                "M15", analysis("M15", "RANGE", 14, 50),
                "H1", analysis("H1", "RANGE", 15, 50))));
        assertEquals("BUY", valid.direction());

        var trending = strategy.evaluate(context(Map.of(
                "M5", analysis("M5", "BUY", 12, 20, 1.0, 1.01, 1.03),
                "M15", analysis("M15", "BUY", 25, 50),
                "H1", analysis("H1", "BUY", 22, 50))));
        assertEquals("NO_TRADE", trending.direction());
    }

    @Test
    void breakoutNeedsClosedStructureBreakAndM5Confirmation() {
        var strategy = new BreakoutStrategy();
        var valid = strategy.evaluate(context(Map.of(
                "M5", analysis("M5", "BUY", 24, 60),
                "M15", analysis("M15", "BUY", 28, 65, 1.20, 1.19, 1.10),
                "H1", analysis("H1", "BUY", 25, 60))));
        assertEquals("BUY", valid.direction());

        var noConfirmation = strategy.evaluate(context(Map.of(
                "M5", analysis("M5", "SELL", 24, 60),
                "M15", analysis("M15", "BUY", 28, 65, 1.20, 1.19, 1.10),
                "H1", analysis("H1", "BUY", 25, 60))));
        assertEquals("NO_TRADE", noConfirmation.direction());
    }

    @Test
    void supportResistanceReversalRequiresLevelRsiAndClosedCandleConfirmation() {
        var strategy = new SupportResistanceReversalStrategy();
        var buy = strategy.evaluate(context(Map.of(
                "H1", reversalAnalysis("H1", 1.1000, 50, 20, 1.0900, 1.1100, false, false),
                "M15", reversalAnalysis("M15", 1.0995, 30, 20, 1.0990, 1.1100, false, false),
                "M5", reversalAnalysis("M5", 1.1000, 45, 18, 1.0900, 1.1100, true, false))));
        assertEquals("BUY", buy.direction());

        var withoutPriceAction = strategy.evaluate(context(Map.of(
                "H1", reversalAnalysis("H1", 1.1000, 50, 20, 1.0900, 1.1100, false, false),
                "M15", reversalAnalysis("M15", 1.0995, 30, 20, 1.0990, 1.1100, false, false),
                "M5", reversalAnalysis("M5", 1.1000, 45, 18, 1.0900, 1.1100, false, false))));
        assertEquals("NO_TRADE", withoutPriceAction.direction());
    }

    @Test
    void opposingStrategySignalsAreNeverSelected() {
        var buy = proposal("BUY", "TREND", "0.8");
        var sell = proposal("SELL", "BREAKOUT", "0.9");

        var resolution = new StrategySignalResolver().resolve(java.util.List.of(buy, sell));

        assertTrue(resolution.conflicting());
        assertNull(resolution.selected());
        assertEquals(2, resolution.corroborating().size());
    }

    private MarketAnalysisContext context(Map<String, Analysis> analyses) {
        return contextWithSpread(analyses, "2");
    }

    private MarketAnalysisContext contextWithSpread(Map<String, Analysis> analyses, String spread) {
        return new MarketAnalysisContext(
                "EURUSD", "EURUSD.a",
                new BigDecimal("1.10000"), new BigDecimal("1.10002"),
                new BigDecimal("0.00001"), 5, new BigDecimal(spread),
                analyses, now, now);
    }

    private Analysis analysis(String timeframe, String trend, double adx, double rsi) {
        return analysis(timeframe, trend, adx, rsi, 1.1003, 1.0990, 1.1010);
    }

    private Analysis analysis(
            String timeframe, String trend, double adx, double rsi,
            double close, double bollingerLower, double resistance) {
        return new Analysis(
                timeframe, candleTime, close,
                "BUY".equals(trend) ? 1.1002 : 1.0998,
                "BUY".equals(trend) ? 1.1001 : 1.0999,
                "BUY".equals(trend) ? 1.1000 : 1.1000,
                rsi, 0.01,
                "BUY".equals(trend) ? 0.02 : -0.02,
                0.0, "BUY".equals(trend) ? 0.02 : -0.02,
                adx, 1.1000, 1.1100, bollingerLower,
                "BUY".equals(trend) ? 0.1 : -0.1,
                1.0900, resistance, resistance, 1.0900,
                0.001, trend, "NORMAL", 100, false, false);
    }

    private Analysis reversalAnalysis(
            String timeframe,
            double close,
            double rsi,
            double adx,
            double support,
            double resistance,
            boolean bullishEngulfing,
            boolean bearishEngulfing) {
        return new Analysis(
                timeframe, candleTime, close,
                1.1002, 1.1001, 1.1000,
                rsi, 0.01, 0.0, 0.0, 0.0, adx,
                1.1000, 1.1100, 1.0900,
                0.0, support, resistance, resistance, support,
                0.001, "RANGE", "NORMAL", 100, bullishEngulfing, bearishEngulfing);
    }

    private TradeProposal proposal(String direction, String name, String strength) {
        return new TradeProposal(
                name, "EURUSD", "EURUSD.a", "M5", direction,
                "test conditions", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE,
                BigDecimal.ONE, new BigDecimal(strength), Map.of(), "test",
                now, candleTime);
    }
}
