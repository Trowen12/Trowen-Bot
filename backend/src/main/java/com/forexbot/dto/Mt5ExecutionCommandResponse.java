package com.forexbot.dto;

import java.math.BigDecimal;
import java.util.UUID;

public record Mt5ExecutionCommandResponse(
        UUID id,
        String commandType,
        String accountId,
        String brokerServer,
        String terminalId,
        String executionMode,
        String symbol,
        String direction,
        BigDecimal volume,
        BigDecimal stopLoss,
        BigDecimal takeProfit,
        Long targetPositionTicket,
        Long targetPositionIdentifier,
        BigDecimal referencePrice,
        Integer maxSlippageTicks,
        long expiresAtEpochMillis
) {}
