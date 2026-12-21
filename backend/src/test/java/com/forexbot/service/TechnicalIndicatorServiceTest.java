package com.forexbot.service;

import com.forexbot.entity.MarketCandle;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TechnicalIndicatorServiceTest {
    private final TechnicalIndicatorService service = new TechnicalIndicatorService();

    @Test
    void calculatesIndicatorsOnlyFromClosedCandles() {
        Instant now = Instant.now();
        var result = service.analyze(trendingCandles(now, 100, 60), "M1", now, 60);

        assertTrue(result.ema9() > result.ema21());
        assertTrue(result.ema21() > result.ema50());
        assertTrue(result.atr14() > 0);
        assertTrue(result.rsi14() >= 0 && result.rsi14() <= 100);
        assertTrue(result.bollingerUpper() > result.bollingerMiddle());
        assertTrue(result.bollingerLower() < result.bollingerMiddle());
        assertTrue(result.adx14() >= 0 && result.adx14() <= 100);
        assertNotNull(result.ema20());
        assertNotNull(result.stochasticK14());
        assertTrue(result.stochasticK14() >= 0 && result.stochasticK14() <= 100);
        assertEquals(100.0, result.averageTickVolume20());
        assertEquals(1.0, result.tickVolumeRatio20());
        assertEquals(trendingCandles(now, 100, 60).get(99).getCandleTime(),
                result.candleTime());
    }

    @Test
    void longEmaValuesRemainUnavailableUntilEnoughClosedCandlesExist() {
        Instant now = Instant.now();

        var shortHistory = service.analyze(trendingCandles(now, 100, 60), "M1", now, 60);
        var longHistory = service.analyze(trendingCandles(now, 240, 60), "M1", now, 60);

        assertNotNull(shortHistory.ema100());
        assertNull(shortHistory.ema200());
        assertNotNull(longHistory.ema200());
    }

    @Test
    void acceptsM30AndD1ClosedCandleHistories() {
        Instant now = Instant.now();

        assertEquals("M30", service.analyze(
                trendingCandles(now, 60, 1800), "M30", now, 60).timeframe());
        assertEquals("D1", service.analyze(
                trendingCandles(now, 60, 86400), "D1", now, 60).timeframe());
    }

    @Test
    void detectsEngulfingPatternsFromTheLastTwoClosedCandles() {
        Instant now = Instant.now();
        List<MarketCandle> candles = trendingCandles(now, 100, 60);
        candles.set(98, candle(candles.get(98).getCandleTime(), 1.1005, 1.1006, 1.0998, 1.1000));
        candles.set(99, candle(candles.get(99).getCandleTime(), 1.0999, 1.1007, 1.0998, 1.1006));

        var result = service.analyze(candles, "M1", now, 60);

        assertTrue(result.bullishEngulfing());
        assertFalse(result.bearishEngulfing());
    }

    @Test
    void rejectsInsufficientHistory() {
        Instant now = Instant.now();
        assertThrows(IllegalArgumentException.class,
                () -> service.analyze(trendingCandles(now, 59, 60), "M1", now, 60));
    }

    @Test
    void rejectsStaleAndFutureCandles() {
        Instant now = Instant.now();
        assertThrows(IllegalArgumentException.class,
                () -> service.analyze(trendingCandles(now, 60, 240), "M1", now, 60));

        List<MarketCandle> future = trendingCandles(now, 60, 60);
        future.set(future.size() - 1, candle(now.plusSeconds(60), 1.2, 1.2002, 1.1998, 1.2001));
        assertThrows(IllegalArgumentException.class,
                () -> service.analyze(future, "M1", now, 60));
    }

    private List<MarketCandle> trendingCandles(Instant now, int count, long timeframeSeconds) {
        List<MarketCandle> candles = new ArrayList<>();
        Instant first = now.minusSeconds((count + 2L) * timeframeSeconds);
        for (int i = 0; i < count; i++) {
            double close = 1.1 + i * 0.00002 + (i % 3 - 1) * 0.00001;
            candles.add(candle(first.plusSeconds(i * timeframeSeconds),
                    close, close + 0.00008, close - 0.00008, close + 0.00001));
        }
        return candles;
    }

    private MarketCandle candle(Instant time, double open, double high, double low, double close) {
        MarketCandle candle = new MarketCandle();
        candle.setCandleTime(time);
        candle.setOpen(BigDecimal.valueOf(open));
        candle.setHigh(BigDecimal.valueOf(high));
        candle.setLow(BigDecimal.valueOf(low));
        candle.setClose(BigDecimal.valueOf(close));
        candle.setTickVolume(100L);
        return candle;
    }
}
