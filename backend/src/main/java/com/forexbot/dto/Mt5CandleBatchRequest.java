package com.forexbot.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

public record Mt5CandleBatchRequest(
        @NotBlank String accountId,
        @NotBlank String brokerServer,
        Long serverUtcOffsetSeconds,
        @NotEmpty @Size(max = 200) List<@Valid Mt5CandleItem> candles
) {
    public Mt5CandleBatchRequest(String accountId, String brokerServer,
                                 List<Mt5CandleItem> candles) {
        this(accountId, brokerServer, null, candles);
    }
}
