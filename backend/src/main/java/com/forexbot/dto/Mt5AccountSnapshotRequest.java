
package com.forexbot.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

import java.time.Instant;

public record Mt5AccountSnapshotRequest(
        @Positive long accountLogin,
        String brokerName,
        @NotBlank String brokerServer,
        @NotBlank String currency,
        @PositiveOrZero double balance,
        @PositiveOrZero double equity,
        @PositiveOrZero double margin,
        @PositiveOrZero double freeMargin,
        @Min(1) long leverage,
        Boolean tradingAllowed,
        Boolean tradeAllowed,
        String accountType,
        Integer accountTradeMode,
        Integer stopOutMode,
        Double stopOutLevel,
        String terminalId,
        Instant capturedAt,
        Integer serverUtcOffsetSeconds,
        String serverTimeLocal
) {
    public Mt5AccountSnapshotRequest(long accountLogin, String brokerName,
                                     String brokerServer, String currency,
                                     double balance, double equity, double margin,
                                     double freeMargin, long leverage,
                                     Boolean tradingAllowed, Boolean tradeAllowed,
                                     String accountType, Integer accountTradeMode,
                                     Integer stopOutMode, Double stopOutLevel,
                                     String terminalId, Instant capturedAt) {
        this(accountLogin, brokerName, brokerServer, currency, balance, equity,
                margin, freeMargin, leverage, tradingAllowed, tradeAllowed,
                accountType, accountTradeMode, stopOutMode, stopOutLevel,
                terminalId, capturedAt, null, null);
    }
}
