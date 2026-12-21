package com.forexbot.dto;

public record LiveAuthorizationRequest(
        String accountId,
        String brokerServer,
        String terminalId,
        String riskAcknowledgement
) {}
