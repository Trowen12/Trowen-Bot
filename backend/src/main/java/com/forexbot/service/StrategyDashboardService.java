package com.forexbot.service;

import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.dto.StrategyDashboardResponse;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.entity.StrategyDecision;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.AccountSnapshotRepository;
import com.forexbot.repository.Mt5ClosedTradeRepository;
import com.forexbot.repository.Mt5ClosedTradeSyncRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.StrategyDecisionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;

@Service
public class StrategyDashboardService {
    private final AccountProfileRepository accountRepository;
    private final AccountSnapshotRepository accountSnapshotRepository;
    private final StrategyDecisionRepository decisionRepository;
    private final Mt5PositionSnapshotRepository positionRepository;
    private final Mt5ClosedTradeRepository closedTradeRepository;
    private final Mt5ClosedTradeSyncRepository closedTradeSyncRepository;
    private final NewsEventService newsEventService;
    private final NewsAnalysisService newsAnalysisService;
    private final RiskPolicyProperties riskPolicy;
    private final BotControlService botControlService;

    public StrategyDashboardService(
            AccountProfileRepository accountRepository,
            AccountSnapshotRepository accountSnapshotRepository,
            StrategyDecisionRepository decisionRepository,
            Mt5PositionSnapshotRepository positionRepository,
            Mt5ClosedTradeRepository closedTradeRepository,
            Mt5ClosedTradeSyncRepository closedTradeSyncRepository,
            NewsEventService newsEventService,
            NewsAnalysisService newsAnalysisService,
            RiskPolicyProperties riskPolicy,
            BotControlService botControlService) {
        this.accountRepository = accountRepository;
        this.accountSnapshotRepository = accountSnapshotRepository;
        this.decisionRepository = decisionRepository;
        this.positionRepository = positionRepository;
        this.closedTradeRepository = closedTradeRepository;
        this.closedTradeSyncRepository = closedTradeSyncRepository;
        this.newsEventService = newsEventService;
        this.newsAnalysisService = newsAnalysisService;
        this.riskPolicy = riskPolicy;
        this.botControlService = botControlService;
    }

    @Transactional(readOnly = true)
    public StrategyDashboardResponse dashboard() {
        Instant now = Instant.now();
        var account = accountRepository.findFirstByActiveTrueAndConnectedTrue().orElse(null);
        if (account != null && (account.getLastSeenAt() == null
                || account.getLastSeenAt().isAfter(now)
                || java.time.Duration.between(account.getLastSeenAt(), now).toSeconds()
                > riskPolicy.accountMaxAgeSeconds())) {
            account = null;
        }
        if (account == null) {
            return new StrategyDashboardResponse(
                    null, null, null,
                    botControlService.getTradingMode().name(),
                    botControlService.getStatus().name(),
                    botControlService.getStatus() == BotControlService.BotStatus.EMERGENCY_STOPPED,
                    riskPolicyName(),
                    newsEventService.status(),
                    null,
                    new AiAdvisoryProvider.Advisory("UNAVAILABLE", "No active account market context"),
                    "UNAVAILABLE", null, null, null,
                    null, null, riskPolicy.maxOpenPositions(),
                    riskPolicy.maxAggregateOpenRisk(), List.of(), List.of(), now);
        }

        List<StrategyDecision> decisions = decisionRepository
                .findTop100ByAccountIdAndTerminalIdOrderByEvaluatedAtDesc(
                        account.getId(), account.getTerminalId());
        var newsAssessment = decisions.isEmpty()
                ? null
                : newsAnalysisService.assess(decisions.get(0).getSymbol(), now);
        var advisory = new AiAdvisoryProvider.Advisory(
                "UNAVAILABLE",
                "No AI model provider is configured; AI does not approve or override risk decisions");
        List<com.forexbot.entity.Mt5PositionSnapshot> positions =
                positionRepository.findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
                        account.getId(), account.getBrokerServer(), account.getTerminalId());

        var sync = closedTradeSyncRepository.findByAccountIdAndBrokerServerAndTerminalId(
                account.getId(), account.getBrokerServer(), account.getTerminalId()).orElse(null);
        boolean historyFresh = sync != null && !sync.getSyncedAt().isAfter(now.plusSeconds(30))
                && java.time.Duration.between(sync.getSyncedAt(), now).toSeconds()
                <= riskPolicy.closedHistoryMaxAgeSeconds();
        String performanceStatus = historyFresh ? "AVAILABLE" : "UNAVAILABLE";
        String currency = account.getAccountCurrency();
        String dailyPnl = null;
        String weeklyPnl = null;
        if (historyFresh) {
            Instant dayStart = LocalDate.ofInstant(now, ZoneOffset.UTC)
                    .atStartOfDay().toInstant(ZoneOffset.UTC);
            Instant weekStart = LocalDate.ofInstant(now, ZoneOffset.UTC)
                    .with(java.time.temporal.TemporalAdjusters.previousOrSame(
                            java.time.DayOfWeek.MONDAY))
                    .atStartOfDay().toInstant(ZoneOffset.UTC);
            dailyPnl = closedTradeRepository.sumRealizedPnlSince(
                    account.getId(), account.getBrokerServer(), account.getTerminalId(), dayStart)
                    .toPlainString();
            weeklyPnl = closedTradeRepository.sumRealizedPnlSince(
                    account.getId(), account.getBrokerServer(), account.getTerminalId(), weekStart)
                    .toPlainString();
        }
        AccountSnapshot snapshot = accountSnapshotRepository
                .findTopByBrokerServerAndAccountLoginOrderByCapturedAtDesc(
                        account.getBrokerServer(), account.getAccountLogin())
                .orElse(null);
        if (snapshot == null || snapshot.getCapturedAt() == null
                || java.time.Duration.between(snapshot.getCapturedAt(), now).toSeconds()
                > riskPolicy.accountMaxAgeSeconds()) {
            performanceStatus = "UNAVAILABLE";
            dailyPnl = null;
            weeklyPnl = null;
        }
        BigDecimal latestApprovedRisk = decisions.stream()
                .filter(decision -> decision.getRiskAmount() != null
                        && decision.getApprovedVolume() != null
                        && decision.getApprovedVolume().signum() > 0)
                .map(com.forexbot.entity.StrategyDecision::getRiskAmount)
                .findFirst()
                .orElse(null);
        BigDecimal riskUtilisation = latestApprovedRisk == null || snapshot == null
                || snapshot.getEquity() == null || snapshot.getEquity().signum() <= 0
                ? null
                : latestApprovedRisk.multiply(BigDecimal.valueOf(100))
                    .divide(snapshot.getEquity().multiply(riskPolicy.riskPerTrade()),
                            4, java.math.RoundingMode.HALF_UP);

        return new StrategyDashboardResponse(
                account.getId(),
                account.getBrokerServer(),
                account.getTerminalId(),
                botControlService.getTradingMode().name(),
                botControlService.getStatus().name(),
                botControlService.getStatus() == BotControlService.BotStatus.EMERGENCY_STOPPED,
                riskPolicyName(),
                newsEventService.status(),
                newsAssessment,
                advisory,
                performanceStatus,
                currency,
                dailyPnl,
                weeklyPnl,
                latestApprovedRisk,
                riskUtilisation,
                riskPolicy.maxOpenPositions(),
                riskPolicy.maxAggregateOpenRisk(),
                positions,
                decisions,
                now);
    }

    private String riskPolicyName() {
        return "RISK_PER_TRADE_MAX_"
                + riskPolicy.riskPerTrade().multiply(BigDecimal.valueOf(100))
                    .stripTrailingZeros().toPlainString()
                + "_PERCENT";
    }
}
