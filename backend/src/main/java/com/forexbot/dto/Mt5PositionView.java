package com.forexbot.dto;

import java.math.BigDecimal;
import java.time.Instant;

public record Mt5PositionView(
        long positionTicket,
        long positionIdentifier,
        String symbol,
        String direction,
        BigDecimal volume,
        BigDecimal openPrice,
        BigDecimal stopLoss,
        BigDecimal takeProfit,
        BigDecimal profit,
        BigDecimal swap,
        Instant observedAt
) {}
