package com.forexbot.service;

import com.forexbot.entity.MarketCandle;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Service
public class TechnicalIndicatorService {
    public Analysis analyze(
            List<MarketCandle> source,
            String timeframe,
            Instant now,
            int minimumCandles) {
        long periodSeconds = timeframeSeconds(timeframe);
        if (source == null || source.size() < minimumCandles || minimumCandles < 60) {
            throw new IllegalArgumentException("Insufficient closed-candle history");
        }

        List<MarketCandle> candles = new ArrayList<>(source);
        candles.sort((left, right) -> left.getCandleTime().compareTo(right.getCandleTime()));
        for (int i = 0; i < candles.size(); i++) {
            MarketCandle candle = candles.get(i);
            if (candle.getCandleTime() == null || candle.getCandleTime().isAfter(now)
                    || candle.getCandleTime().plusSeconds(periodSeconds).isAfter(now)) {
                throw new IllegalArgumentException("Future or still-open candle in analysis history");
            }
            if (i > 0 && !candle.getCandleTime().isAfter(candles.get(i - 1).getCandleTime())) {
                throw new IllegalArgumentException("Candle timestamps must be unique and strictly increasing");
            }
            double open = candle.getOpen().doubleValue();
            double high = candle.getHigh().doubleValue();
            double low = candle.getLow().doubleValue();
            double close = candle.getClose().doubleValue();
            if (!Double.isFinite(open) || !Double.isFinite(high) || !Double.isFinite(low)
                    || !Double.isFinite(close) || open <= 0 || low <= 0
                    || high < Math.max(open, close) || low > Math.min(open, close)) {
                throw new IllegalArgumentException("Invalid OHLC values in analysis history");
            }
        }

        MarketCandle latest = candles.get(candles.size() - 1);
        Instant latestClosedAt = latest.getCandleTime().plusSeconds(periodSeconds);
        long ageSeconds = Duration.between(latestClosedAt, now).toSeconds();
        if (ageSeconds < 0 || ageSeconds > periodSeconds * 3) {
            throw new IllegalArgumentException("Latest closed candle is stale");
        }
        if (candles.size() > 1) {
            long latestGap = Duration.between(
                    candles.get(candles.size() - 2).getCandleTime(), latest.getCandleTime()).toSeconds();
            if (latestGap > periodSeconds * 3) {
                throw new IllegalArgumentException("Latest candle sequence has a data gap");
            }
        }

        int size = candles.size();
        double[] open = new double[size];
        double[] close = new double[size];
        double[] high = new double[size];
        double[] low = new double[size];
        for (int i = 0; i < size; i++) {
            open[i] = candles.get(i).getOpen().doubleValue();
            close[i] = candles.get(i).getClose().doubleValue();
            high[i] = candles.get(i).getHigh().doubleValue();
            low[i] = candles.get(i).getLow().doubleValue();
        }

        double ema9 = last(ema(close, 9));
        double ema21 = last(ema(close, 21));
        double ema50 = last(ema(close, 50));
        Double ema20 = lastIfFinite(ema(close, 20));
        Double ema100 = lastIfFinite(ema(close, 100));
        Double ema200 = lastIfFinite(ema(close, 200));
        double atr = last(atr(high, low, close, 14));
        double rsi = rsi(close, 14);
        double[] macd = subtract(ema(close, 12), ema(close, 26));
        double macdValue = last(macd);
        double macdSignal = last(ema(macd, 9));
        double adx = last(adx(high, low, close, 14));
        double bbMiddle = mean(close, size - 20, size);
        double bbDeviation = standardDeviation(close, size - 20, size, bbMiddle);
        double momentum = (close[size - 1] / close[size - 11] - 1.0) * 100.0;
        double support = minimum(low, Math.max(0, size - 21), size - 1);
        double resistance = maximum(high, Math.max(0, size - 21), size - 1);
        double recentLow = minimum(low, size - 20, size);
        double recentHigh = maximum(high, size - 20, size);
        double[] stochastic = stochastic(high, low, close, 14);
        double stochasticK = last(stochastic);
        double stochasticD = mean(stochastic, size - 3, size);
        Double currentTickVolume = latest.getTickVolume() == null
                ? null : latest.getTickVolume().doubleValue();
        Double averageTickVolume20 = averageTickVolume(candles, size - 20, size);
        Double tickVolumeRatio20 = averageTickVolume20 == null
                || averageTickVolume20 <= 0 || currentTickVolume == null
                ? null : currentTickVolume / averageTickVolume20;
        double atrPercent = atr / close[size - 1];
        String trend = close[size - 1] > ema21 && ema9 > ema21 && ema21 > ema50
                ? "BUY"
                : close[size - 1] < ema21 && ema9 < ema21 && ema21 < ema50
                ? "SELL" : "RANGE";
        String volatility = atrPercent < 0.0004 ? "LOW"
                : atrPercent > 0.0040 ? "HIGH" : "NORMAL";
        boolean bullishEngulfing = close[size - 2] < open[size - 2]
                && close[size - 1] > open[size - 1]
                && open[size - 1] <= close[size - 2]
                && close[size - 1] >= open[size - 2];
        boolean bearishEngulfing = close[size - 2] > open[size - 2]
                && close[size - 1] < open[size - 1]
                && open[size - 1] >= close[size - 2]
                && close[size - 1] <= open[size - 2];

        return new Analysis(
                timeframe,
                latest.getCandleTime(),
                close[size - 1],
                ema9,
                ema21,
                ema50,
                rsi,
                atr,
                macdValue,
                macdSignal,
                macdValue - macdSignal,
                adx,
                bbMiddle,
                bbMiddle + bbDeviation * 2.0,
                bbMiddle - bbDeviation * 2.0,
                momentum,
                support,
                resistance,
                recentHigh,
                recentLow,
                atrPercent,
                trend,
                volatility,
                size,
                bullishEngulfing,
                bearishEngulfing,
                ema20,
                ema100,
                ema200,
                stochasticK,
                stochasticD,
                currentTickVolume,
                averageTickVolume20,
                tickVolumeRatio20);
    }

    private double[] ema(double[] values, int period) {
        double[] result = new double[values.length];
        Arrays.fill(result, Double.NaN);
        int first = -1;
        double seed = 0;
        for (int i = 0; i < values.length; i++) {
            if (Double.isFinite(values[i])) {
                first = i;
                break;
            }
        }
        if (first < 0 || values.length - first < period) {
            return result;
        }
        double sum = 0;
        for (int i = first; i < first + period; i++) {
            sum += values[i];
        }
        int seedIndex = first + period - 1;
        result[seedIndex] = sum / period;
        double alpha = 2.0 / (period + 1.0);
        for (int i = seedIndex + 1; i < values.length; i++) {
            if (!Double.isFinite(values[i])) {
                continue;
            }
            result[i] = result[i - 1] + alpha * (values[i] - result[i - 1]);
        }
        return result;
    }

    private double[] atr(double[] high, double[] low, double[] close, int period) {
        double[] trueRange = new double[close.length];
        Arrays.fill(trueRange, Double.NaN);
        for (int i = 1; i < close.length; i++) {
            trueRange[i] = Math.max(high[i] - low[i],
                    Math.max(Math.abs(high[i] - close[i - 1]),
                            Math.abs(low[i] - close[i - 1])));
        }
        return wilderAverage(trueRange, period);
    }

    private double[] adx(double[] high, double[] low, double[] close, int period) {
        int size = close.length;
        double[] tr = new double[size];
        double[] plusDm = new double[size];
        double[] minusDm = new double[size];
        Arrays.fill(tr, Double.NaN);
        Arrays.fill(plusDm, Double.NaN);
        Arrays.fill(minusDm, Double.NaN);
        for (int i = 1; i < size; i++) {
            double up = high[i] - high[i - 1];
            double down = low[i - 1] - low[i];
            tr[i] = Math.max(high[i] - low[i],
                    Math.max(Math.abs(high[i] - close[i - 1]),
                            Math.abs(low[i] - close[i - 1])));
            plusDm[i] = up > down && up > 0 ? up : 0;
            minusDm[i] = down > up && down > 0 ? down : 0;
        }
        double[] smoothedTr = wilderAverage(tr, period);
        double[] smoothedPlus = wilderAverage(plusDm, period);
        double[] smoothedMinus = wilderAverage(minusDm, period);
        double[] dx = new double[size];
        Arrays.fill(dx, Double.NaN);
        for (int i = 0; i < size; i++) {
            if (smoothedTr[i] > 0) {
                double plus = 100.0 * smoothedPlus[i] / smoothedTr[i];
                double minus = 100.0 * smoothedMinus[i] / smoothedTr[i];
                double total = plus + minus;
                dx[i] = total == 0 ? 0 : 100.0 * Math.abs(plus - minus) / total;
            }
        }
        return wilderAverage(dx, period);
    }

    private double[] wilderAverage(double[] values, int period) {
        double[] result = new double[values.length];
        Arrays.fill(result, Double.NaN);
        int first = -1;
        for (int i = 0; i < values.length; i++) {
            if (Double.isFinite(values[i])) {
                first = i;
                break;
            }
        }
        if (first < 0 || values.length - first < period) {
            return result;
        }
        double sum = 0;
        for (int i = first; i < first + period; i++) {
            sum += values[i];
        }
        int seedIndex = first + period - 1;
        result[seedIndex] = sum / period;
        for (int i = seedIndex + 1; i < values.length; i++) {
            if (Double.isFinite(values[i])) {
                result[i] = (result[i - 1] * (period - 1) + values[i]) / period;
            }
        }
        return result;
    }

    private double rsi(double[] close, int period) {
        double gain = 0;
        double loss = 0;
        for (int i = 1; i <= period; i++) {
            double change = close[i] - close[i - 1];
            gain += Math.max(change, 0);
            loss += Math.max(-change, 0);
        }
        double averageGain = gain / period;
        double averageLoss = loss / period;
        for (int i = period + 1; i < close.length; i++) {
            double change = close[i] - close[i - 1];
            averageGain = (averageGain * (period - 1) + Math.max(change, 0)) / period;
            averageLoss = (averageLoss * (period - 1) + Math.max(-change, 0)) / period;
        }
        if (averageLoss == 0) {
            return averageGain == 0 ? 50 : 100;
        }
        return 100.0 - 100.0 / (1.0 + averageGain / averageLoss);
    }

    private double[] subtract(double[] first, double[] second) {
        double[] result = new double[first.length];
        Arrays.fill(result, Double.NaN);
        for (int i = 0; i < first.length; i++) {
            if (Double.isFinite(first[i]) && Double.isFinite(second[i])) {
                result[i] = first[i] - second[i];
            }
        }
        return result;
    }

    private double[] stochastic(double[] high, double[] low, double[] close, int period) {
        double[] result = new double[close.length];
        Arrays.fill(result, Double.NaN);
        for (int i = period - 1; i < close.length; i++) {
            double lowest = minimum(low, i + 1 - period, i + 1);
            double highest = maximum(high, i + 1 - period, i + 1);
            result[i] = highest == lowest
                    ? 50.0 : 100.0 * (close[i] - lowest) / (highest - lowest);
        }
        return result;
    }

    private Double averageTickVolume(List<MarketCandle> candles, int from, int to) {
        double total = 0;
        for (int i = from; i < to; i++) {
            Long volume = candles.get(i).getTickVolume();
            if (volume == null) {
                return null;
            }
            total += volume;
        }
        return total / (to - from);
    }

    private Double lastIfFinite(double[] values) {
        return values.length == 0 || !Double.isFinite(values[values.length - 1])
                ? null : values[values.length - 1];
    }

    private double last(double[] values) {
        if (values.length == 0 || !Double.isFinite(values[values.length - 1])) {
            throw new IllegalArgumentException("Insufficient candle history for requested indicator");
        }
        return values[values.length - 1];
    }

    private double mean(double[] values, int from, int to) {
        double sum = 0;
        for (int i = from; i < to; i++) {
            sum += values[i];
        }
        return sum / (to - from);
    }

    private double standardDeviation(double[] values, int from, int to, double mean) {
        double squares = 0;
        for (int i = from; i < to; i++) {
            double delta = values[i] - mean;
            squares += delta * delta;
        }
        return Math.sqrt(squares / (to - from));
    }

    private double minimum(double[] values, int from, int to) {
        double result = Double.POSITIVE_INFINITY;
        for (int i = from; i < to; i++) {
            result = Math.min(result, values[i]);
        }
        return result;
    }

    private double maximum(double[] values, int from, int to) {
        double result = Double.NEGATIVE_INFINITY;
        for (int i = from; i < to; i++) {
            result = Math.max(result, values[i]);
        }
        return result;
    }

    private long timeframeSeconds(String timeframe) {
        return switch (timeframe) {
            case "M1" -> 60;
            case "M5" -> 300;
            case "M15" -> 900;
            case "M30" -> 1800;
            case "H1" -> 3600;
            case "H4" -> 14400;
            case "D1" -> 86400;
            default -> throw new IllegalArgumentException("Unsupported timeframe");
        };
    }

    public record Analysis(
            String timeframe,
            Instant candleTime,
            double close,
            double ema9,
            double ema21,
            double ema50,
            double rsi14,
            double atr14,
            double macd,
            double macdSignal,
            double macdHistogram,
            double adx14,
            double bollingerMiddle,
            double bollingerUpper,
            double bollingerLower,
            double momentumPercent,
            double support,
            double resistance,
            double recentHigh,
            double recentLow,
            double atrPercent,
            String trendDirection,
            String volatility,
            int candleCount,
            boolean bullishEngulfing,
            boolean bearishEngulfing,
            Double ema20,
            Double ema100,
            Double ema200,
            Double stochasticK14,
            Double stochasticD3,
            Double currentTickVolume,
            Double averageTickVolume20,
            Double tickVolumeRatio20
    ) {
        public Analysis(
                String timeframe,
                Instant candleTime,
                double close,
                double ema9,
                double ema21,
                double ema50,
                double rsi14,
                double atr14,
                double macd,
                double macdSignal,
                double macdHistogram,
                double adx14,
                double bollingerMiddle,
                double bollingerUpper,
                double bollingerLower,
                double momentumPercent,
                double support,
                double resistance,
                double recentHigh,
                double recentLow,
                double atrPercent,
                String trendDirection,
                String volatility,
                int candleCount,
                boolean bullishEngulfing,
                boolean bearishEngulfing) {
            this(timeframe, candleTime, close, ema9, ema21, ema50, rsi14, atr14, macd,
                    macdSignal, macdHistogram, adx14, bollingerMiddle, bollingerUpper,
                    bollingerLower, momentumPercent, support, resistance, recentHigh,
                    recentLow, atrPercent, trendDirection, volatility, candleCount,
                    bullishEngulfing, bearishEngulfing, null, null, null, null,
                    null, null, null, null);
        }
    }
}
