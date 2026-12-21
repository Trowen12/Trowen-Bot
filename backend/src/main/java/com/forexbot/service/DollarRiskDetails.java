package com.forexbot.service;

import java.math.BigDecimal;

public record DollarRiskDetails(
        BigDecimal minimumRiskUsd,
        BigDecimal maximumRiskUsd,
        BigDecimal selectedRiskUsd,
        BigDecimal permittedRiskUsd,
        BigDecimal actualRiskUsd,
        BigDecimal riskPercentOfEquity,
        String selectedRiskLevel,
        String selectionReason,
        BigDecimal expectedProfitUsd,
        BigDecimal remainingDailyLossUsd,
        BigDecimal remainingWeeklyLossUsd
) {}
