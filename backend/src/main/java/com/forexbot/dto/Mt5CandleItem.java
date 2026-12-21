package com.forexbot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record Mt5CandleItem(
        @NotBlank String symbol,
        @NotBlank String canonicalSymbol,
        @NotBlank String timeframe,
        @Positive Long candleTimeEpochSeconds,
        String sourceTimeLocal,
        String sourceTimeZone,
        @Positive double open,
        @Positive double high,
        @Positive double low,
        @Positive double close,
        @PositiveOrZero long tickVolume,
        @PositiveOrZero long realVolume,
        Long serverUtcOffsetSeconds
) {
    public Mt5CandleItem(String symbol, String canonicalSymbol, String timeframe,
                         Long candleTimeEpochSeconds, String sourceTimeLocal,
                         String sourceTimeZone, double open, double high, double low,
                         double close, long tickVolume, long realVolume) {
        this(symbol, canonicalSymbol, timeframe, candleTimeEpochSeconds, sourceTimeLocal,
                sourceTimeZone, open, high, low, close, tickVolume, realVolume, null);
    }
}
