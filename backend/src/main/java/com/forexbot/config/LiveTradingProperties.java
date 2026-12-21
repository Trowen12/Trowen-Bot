package com.forexbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "forexbot.execution")
public record LiveTradingProperties(boolean liveEnabled) {}
