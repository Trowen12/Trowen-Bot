package com.forexbot.dto;

import java.time.Instant;

public record NewsFeedStatus(
        String status,
        String provider,
        String message,
        Instant checkedAt,
        Instant providerLastPollAt,
        String providerLastPollStatus,
        String providerLastPollError
) {}
