package com.forexbot.dto;

import jakarta.validation.constraints.NotBlank;

import java.time.Instant;

public record NewsEventRequest(
        @NotBlank String source,
        @NotBlank String externalId,
        @NotBlank String headline,
        String body,
        String affectedCurrencies,
        String country,
        String eventName,
        String eventCategory,
        String impactLevel,
        String previousValue,
        String forecastValue,
        String actualValue,
        String revisedPreviousValue,
        Instant publishedAt,
        Instant dataAsOf,
        String sourceUrl
) {}
