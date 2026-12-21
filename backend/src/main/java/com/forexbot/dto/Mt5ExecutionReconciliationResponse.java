package com.forexbot.dto;

import com.forexbot.entity.Mt5ExecutionReport;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Mt5ExecutionReconciliationResponse(
        UUID commandId,
        String commandStatus,
        String commandType,
        String symbol,
        String direction,
        BigDecimal requestedVolume,
        String reportedResultStatus,
        Mt5ExecutionReport result,
        Instant checkedAt
) {}
