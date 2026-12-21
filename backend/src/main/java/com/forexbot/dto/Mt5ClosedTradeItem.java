package com.forexbot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record Mt5ClosedTradeItem(
        @Positive long dealTicket,
        @Positive long positionIdentifier,
        @NotBlank @Size(max = 100) String symbol,
        @NotNull BigDecimal realizedPnl,
        @NotBlank String sourceTimeLocal,
        @NotBlank String sourceTimeZone
) {}
