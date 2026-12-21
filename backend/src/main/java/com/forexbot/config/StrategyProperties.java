package com.forexbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "forexbot.strategy")
public record StrategyProperties(
        boolean enabled,
        boolean commandProductionEnabled,
        long scanDelayMs,
        int minimumCandles
) {}
