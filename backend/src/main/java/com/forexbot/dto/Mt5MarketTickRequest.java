package com.forexbot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record Mt5MarketTickRequest(
        @NotBlank String accountId,
        @NotBlank String brokerServer,
        @NotBlank String symbol,
        @NotBlank String canonicalSymbol,
        @Positive double bid,
        @Positive double ask,
        @Positive long sourceTimeEpochMillis
) {}
