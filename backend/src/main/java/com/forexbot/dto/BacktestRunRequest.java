package com.forexbot.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;

public record BacktestRunRequest(
        String accountId,
        @NotBlank String symbol,
        String timeframe,
        @Min(60) @Max(500) Integer limit,
        @Positive Double spreadTicks,
        @Positive Double slippageTicks,
        @Positive Double tickSize,
        @Min(0) @Max(10) Integer digits,
        String strategy
) {}
