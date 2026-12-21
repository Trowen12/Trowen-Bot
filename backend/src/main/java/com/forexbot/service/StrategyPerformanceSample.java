package com.forexbot.service;

import java.math.BigDecimal;

public record StrategyPerformanceSample(
        String strategyName,
        long positionIdentifier,
        BigDecimal realizedPnl
) {}
