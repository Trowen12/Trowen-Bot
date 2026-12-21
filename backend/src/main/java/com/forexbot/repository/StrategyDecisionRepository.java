package com.forexbot.repository;

import com.forexbot.entity.StrategyDecision;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StrategyDecisionRepository extends JpaRepository<StrategyDecision, UUID> {
    Optional<StrategyDecision> findByAccountIdAndTerminalIdAndSymbolAndStrategyNameAndSourceCandleTime(
            String accountId, String terminalId, String symbol, String strategyName, Instant sourceCandleTime);

    List<StrategyDecision> findTop100ByAccountIdAndTerminalIdOrderByEvaluatedAtDesc(
            String accountId, String terminalId);
}
