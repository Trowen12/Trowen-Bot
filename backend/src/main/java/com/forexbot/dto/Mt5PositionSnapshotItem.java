package com.forexbot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record Mt5PositionSnapshotItem(
        @Positive long positionTicket,
        @Positive long positionIdentifier,
        @NotBlank @Size(max = 100) String symbol,
        @NotBlank @Pattern(regexp = "BUY|SELL") String direction,
        @NotNull @Positive BigDecimal volume,
        @NotNull @Positive BigDecimal openPrice,
        @NotNull @PositiveOrZero BigDecimal stopLoss,
        @NotNull @PositiveOrZero BigDecimal takeProfit,
        @NotNull BigDecimal profit,
        @NotNull BigDecimal swap
) {}
