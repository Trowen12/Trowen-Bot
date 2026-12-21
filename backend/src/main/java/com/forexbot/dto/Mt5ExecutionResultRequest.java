package com.forexbot.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

public record Mt5ExecutionResultRequest(
        @NotBlank String accountId,
        @NotBlank String brokerServer,
        @NotBlank String terminalId,
        @NotBlank String resultStatus,
        @Min(0) int brokerRetcode,
        @PositiveOrZero long brokerOrderId,
        @PositiveOrZero long brokerDealId,
        @PositiveOrZero long brokerPositionId,
        @NotNull @PositiveOrZero Double submittedVolume,
        @NotNull @PositiveOrZero Double executedVolume,
        @NotNull @PositiveOrZero Double executedPrice,
        String brokerComment
) {}
