package com.forexbot.dto;

import com.forexbot.entity.Mt5PositionSnapshot;
import com.forexbot.entity.StrategyDecision;
import com.forexbot.service.AiAdvisoryProvider;
import com.forexbot.service.NewsAnalysisService;
import com.forexbot.dto.NewsFeedStatus;

import java.time.Instant;
import java.math.BigDecimal;
import java.util.List;

public record StrategyDashboardResponse(
        String accountId,
        String brokerServer,
        String terminalId,
        String tradingMode,
        String botStatus,
        boolean emergencyStopped,
        String riskPolicy,
        NewsFeedStatus newsStatus,
        NewsAnalysisService.Assessment newsAssessment,
        AiAdvisoryProvider.Advisory aiAdvisory,
        String performanceStatus,
        String performanceCurrency,
        String dailyRealizedPnl,
        String weeklyRealizedPnl,
        BigDecimal latestApprovedRiskAmount,
        BigDecimal riskBudgetUtilisationPercent,
        int maximumOpenPositions,
        BigDecimal maximumAggregateOpenRisk,
        List<Mt5PositionSnapshot> openPositions,
        List<StrategyDecision> decisions,
        Instant generatedAt
) {}
