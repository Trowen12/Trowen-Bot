package com.forexbot.dto;

import java.time.Instant;

public record Mt5ExecutionStateResponse(
        String accountId,
        String brokerServer,
        String terminalId,
        String tradingMode,
        String botStatus,
        boolean verifiedDemo,
        boolean verifiedLive,
        boolean liveAuthorized,
        boolean allowNewEntries,
        boolean allowPositionManagement,
        boolean emergencyStopped,
        Instant checkedAt
) {}
