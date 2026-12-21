package com.forexbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "forexbot.management")
public record ManagementProperties(
        boolean enabled,
        long scanDelayMs,
        int breakEvenTriggerTicks,
        int breakEvenOffsetTicks,
        int trailingStopTicks,
        long maxHoldingMinutes,
        double maxFloatingLossPercent,
        long commandLifetimeSeconds
) {
    public ManagementProperties {
        scanDelayMs = scanDelayMs <= 0 ? 30000 : scanDelayMs;
        breakEvenTriggerTicks = breakEvenTriggerTicks <= 0 ? 30 : breakEvenTriggerTicks;
        breakEvenOffsetTicks = breakEvenOffsetTicks < 0 ? 5 : breakEvenOffsetTicks;
        trailingStopTicks = trailingStopTicks <= 0 ? 60 : trailingStopTicks;
        maxHoldingMinutes = maxHoldingMinutes <= 0 ? 0 : maxHoldingMinutes;
        maxFloatingLossPercent = maxFloatingLossPercent <= 0 ? 0 : maxFloatingLossPercent;
        commandLifetimeSeconds = commandLifetimeSeconds <= 0 ? 60 : commandLifetimeSeconds;
    }
}
