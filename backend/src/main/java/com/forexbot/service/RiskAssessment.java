package com.forexbot.service;

import java.math.BigDecimal;
import java.util.Map;

public record RiskAssessment(
        boolean approved,
        String status,
        BigDecimal approvedVolume,
        BigDecimal estimatedRiskAmount,
        BigDecimal dailyLossRatio,
        BigDecimal weeklyLossRatio,
        BigDecimal drawdownRatio,
        BigDecimal aggregateOpenRiskAmount,
        int openPositionCount,
        int consecutiveLosses,
        Map<String, BigDecimal> currencyExposureLots,
        String explanation,
        DollarRiskDetails dollarRiskDetails
) {}
