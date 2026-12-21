package com.forexbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties(prefix = "forexbot.risk.live")
public record LiveRiskPolicyProperties(
        BigDecimal riskPerTrade,
        BigDecimal minimumRiskRewardRatio,
        BigDecimal maxDailyLoss,
        BigDecimal maxWeeklyLoss,
        BigDecimal maxDrawdown,
        int maxOpenPositions,
        BigDecimal maxAggregateOpenRisk,
        BigDecimal maxCurrencyExposureLots,
        BigDecimal maxSpreadTicks,
        BigDecimal maxSlippageTicks,
        BigDecimal minimumFreeMarginRatio,
        int maxConsecutiveLosses,
        BigDecimal minimumRiskUsd,
        BigDecimal maximumRiskUsd
) {}
