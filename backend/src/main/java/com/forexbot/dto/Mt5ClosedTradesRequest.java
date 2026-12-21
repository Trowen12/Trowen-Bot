package com.forexbot.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record Mt5ClosedTradesRequest(
        @NotBlank String accountId,
        @NotBlank String brokerServer,
        @NotBlank String terminalId,
        Integer serverUtcOffsetSeconds,
        @NotNull @Size(max = 100) List<@Valid Mt5ClosedTradeItem> trades
) {
    public Mt5ClosedTradesRequest(String accountId, String brokerServer,
                                  String terminalId, List<Mt5ClosedTradeItem> trades) {
        this(accountId, brokerServer, terminalId, null, trades);
    }
}
