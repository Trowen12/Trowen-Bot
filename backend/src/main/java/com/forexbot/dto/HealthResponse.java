package com.forexbot.dto;

import java.time.Instant;

public record HealthResponse(
        String status,
        String service,
        String mode,
        Instant timestamp,
        boolean operatorAuthenticationRequired,
        boolean operatorAuthenticationConfigured
) {}
