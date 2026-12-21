package com.forexbot.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record Mt5SymbolSnapshotRequest(
        @NotBlank String accountId,
        @NotBlank String brokerServer,
        @NotBlank String symbol,
        @NotBlank String canonicalSymbol,
        Integer digits,
        @PositiveOrZero Double tickSize,
        @PositiveOrZero Double tickValue,
        @PositiveOrZero Double contractSize,
        @PositiveOrZero Double minimumVolume,
        @PositiveOrZero Double maximumVolume,
        @PositiveOrZero Double volumeStep,
        @PositiveOrZero Long stopLevelPoints,
        @PositiveOrZero Long freezeLevelPoints,
        @PositiveOrZero Double spread,
        boolean tradeAllowed,
        Integer fillingMode,
        Integer orderMode,
        @PositiveOrZero Double marginInitial,
        @PositiveOrZero Double marginMaintenance,
        @PositiveOrZero Double bid,
        @PositiveOrZero Double ask
) {}
