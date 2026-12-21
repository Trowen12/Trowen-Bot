package com.forexbot.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.math.BigDecimal;

@ConfigurationProperties(prefix = "forexbot.risk")
public record RiskPolicyProperties(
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
        long closedHistoryMaxAgeSeconds,
        long accountMaxAgeSeconds,
        long marketTickMaxAgeSeconds,
        long positionSnapshotMaxAgeSeconds,
        long symbolSpecMaxAgeSeconds,
        long newsMaxAgeSeconds,
        long newsRestrictionBeforeMinutes,
        long newsRestrictionAfterMinutes,
        boolean blockWhenNewsUnavailable,
        BigDecimal minimumRiskUsd,
        BigDecimal maximumRiskUsd
) {}
