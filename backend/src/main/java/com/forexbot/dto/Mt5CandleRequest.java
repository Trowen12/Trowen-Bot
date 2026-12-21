package com.forexbot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record Mt5CandleRequest(
        @NotBlank String accountId,
        @NotBlank String brokerServer,
        @NotBlank String symbol,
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
    public Mt5CandleRequest(String accountId, String brokerServer, String symbol,
                            String timeframe, Long candleTimeEpochSeconds,
                            String sourceTimeLocal, String sourceTimeZone,
                            double open, double high, double low, double close,
                            long tickVolume, long realVolume) {
        this(accountId, brokerServer, symbol, timeframe, candleTimeEpochSeconds,
                sourceTimeLocal, sourceTimeZone, open, high, low, close,
                tickVolume, realVolume, null);
    }
}
