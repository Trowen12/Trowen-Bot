package com.forexbot.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record Mt5PositionSnapshotRequest(
        @NotBlank String accountId,
        @NotBlank String brokerServer,
        @NotBlank String terminalId,
        @NotNull List<@Valid Mt5PositionSnapshotItem> positions
) {}
