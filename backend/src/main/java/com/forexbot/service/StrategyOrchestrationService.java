package com.forexbot.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.config.LiveRiskPolicyProperties;
import com.forexbot.config.StrategyProperties;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.entity.MarketCandle;
import com.forexbot.entity.MarketTick;
import com.forexbot.entity.StrategyDecision;
import com.forexbot.entity.SymbolSpecification;
import com.forexbot.entity.TradeCommand;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.AccountSnapshotRepository;
import com.forexbot.repository.MarketCandleRepository;
import com.forexbot.repository.MarketTickRepository;
import com.forexbot.repository.Mt5ExecutionAuditRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.NewsEventRepository;
import com.forexbot.repository.StrategyDecisionRepository;
import com.forexbot.repository.SymbolSpecificationRepository;
import com.forexbot.repository.TradeCommandRepository;
import com.forexbot.strategy.MarketAnalysisContext;
import com.forexbot.strategy.TradeProposal;
import com.forexbot.strategy.TradingStrategy;
import com.forexbot.strategy.StrategySignalResolver;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class StrategyOrchestrationService {
    private static final List<String> TIMEFRAMES =
            List.of("M1", "M5", "M15", "M30", "H1", "H4", "D1");
    private static final Set<String> SUPPORTED_PAIRS =
            Set.of("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "USDCAD",
                    "NZDUSD", "EURJPY", "GBPJPY", "EURGBP");
    private static final Duration COMMAND_LIFETIME = Duration.ofSeconds(60);
    private final StrategyProperties strategyProperties;
    private final RiskPolicyProperties riskPolicy;
    private final LiveRiskPolicyProperties liveRiskPolicy;
    private final AccountProfileRepository accountRepository;
    private final AccountSnapshotRepository accountSnapshotRepository;
    private final SymbolSpecificationRepository specificationRepository;
    private final MarketTickRepository tickRepository;
    private final MarketCandleRepository candleRepository;
    private final StrategyDecisionRepository decisionRepository;
    private final TradeCommandRepository commandRepository;
    private final Mt5PositionSnapshotRepository positionRepository;
    private final Mt5ExecutionAuditRepository executionAuditRepository;
    private final TechnicalIndicatorService indicatorService;
    private final NewsAnalysisService newsAnalysisService;
    private final AiAdvisoryProvider advisoryProvider;
    private final RiskManagementService riskManagementService;
    private final BotControlService botControlService;
    private final List<TradingStrategy> strategies;
    private final StrategySignalResolver signalResolver;
    private final ObjectMapper objectMapper;

    public StrategyOrchestrationService(
            StrategyProperties strategyProperties,
            RiskPolicyProperties riskPolicy,
            LiveRiskPolicyProperties liveRiskPolicy,
            AccountProfileRepository accountRepository,
            AccountSnapshotRepository accountSnapshotRepository,
            SymbolSpecificationRepository specificationRepository,
            MarketTickRepository tickRepository,
            MarketCandleRepository candleRepository,
            StrategyDecisionRepository decisionRepository,
            TradeCommandRepository commandRepository,
            Mt5PositionSnapshotRepository positionRepository,
            Mt5ExecutionAuditRepository executionAuditRepository,
            TechnicalIndicatorService indicatorService,
            NewsAnalysisService newsAnalysisService,
            AiAdvisoryProvider advisoryProvider,
            RiskManagementService riskManagementService,
            BotControlService botControlService,
            List<TradingStrategy> strategies,
            StrategySignalResolver signalResolver,
            ObjectMapper objectMapper) {
        this.strategyProperties = strategyProperties;
        this.riskPolicy = riskPolicy;
        this.liveRiskPolicy = liveRiskPolicy;
        this.accountRepository = accountRepository;
        this.accountSnapshotRepository = accountSnapshotRepository;
        this.specificationRepository = specificationRepository;
        this.tickRepository = tickRepository;
        this.candleRepository = candleRepository;
        this.decisionRepository = decisionRepository;
        this.commandRepository = commandRepository;
        this.positionRepository = positionRepository;
        this.executionAuditRepository = executionAuditRepository;
        this.indicatorService = indicatorService;
        this.newsAnalysisService = newsAnalysisService;
        this.advisoryProvider = advisoryProvider;
        this.riskManagementService = riskManagementService;
        this.botControlService = botControlService;
        this.strategies = strategies.stream()
                .sorted(Comparator.comparing(TradingStrategy::name))
                .toList();
        this.signalResolver = signalResolver;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public ScanSummary scanActiveAccount() {
        if (!strategyProperties.enabled()) {
            return new ScanSummary(null, 0, 0, 0, 0, "STRATEGY_DISABLED");
        }
        Instant now = Instant.now();
        AccountProfile account = accountRepository.findFirstByActiveTrueAndConnectedTrue().orElse(null);
        if (account == null) {
            return new ScanSummary(null, 0, 0, 0, 0, "NO_ACTIVE_ACCOUNT");
        }
        if (account.getLastSeenAt() == null || account.getLastSeenAt().isAfter(now)
                || Duration.between(account.getLastSeenAt(), now).toSeconds()
                > riskPolicy.accountMaxAgeSeconds()) {
            return new ScanSummary(account.getId(), 0, 0, 0, 0, "STALE_ACCOUNT");
        }
        AccountSnapshot accountSnapshot = accountSnapshotRepository
                .findTopByBrokerServerAndAccountLoginOrderByCapturedAtDesc(
                        account.getBrokerServer(), account.getAccountLogin())
                .orElse(null);
        List<SymbolSpecification> specifications = specificationRepository
                .findByAccountIdOrderByCapturedAtDesc(account.getId()).stream()
                .filter(spec -> account.getBrokerServer().equals(spec.getBrokerServer()))
                .filter(spec -> SUPPORTED_PAIRS.contains(spec.getCanonicalSymbol()))
                .toList();

        int analyzed = 0;
        int unreliable = 0;
        int proposals = 0;
        int commands = 0;
        Map<String, List<SymbolSpecification>> byPair = new HashMap<>();
        for (SymbolSpecification specification : specifications) {
            byPair.computeIfAbsent(specification.getCanonicalSymbol(), ignored -> new ArrayList<>())
                    .add(specification);
        }
        for (Map.Entry<String, List<SymbolSpecification>> entry : byPair.entrySet().stream()
                .sorted(Map.Entry.comparingByKey()).toList()) {
            List<SymbolSpecification> candidates = entry.getValue();
            if (candidates.size() != 1) {
                unreliable++;
                continue;
            }
            SymbolSpecification specification = candidates.get(0);
            MarketTick tick = tickRepository
                    .findTopByAccountIdAndSymbolOrderBySourceTimeDesc(account.getId(), specification.getSymbol())
                    .orElse(null);
            if (!usableMarketInputs(specification, tick, now)) {
                unreliable++;
                continue;
            }
            Map<String, TechnicalIndicatorService.Analysis> analyses;
            try {
                analyses = analyzeTimeframes(account.getId(), specification, now);
            } catch (IllegalArgumentException ex) {
                unreliable++;
                continue;
            }
            MarketAnalysisContext context = marketContext(specification, tick, analyses, now);
            List<TradeProposal> symbolProposals = strategies.stream()
                    .map(strategy -> strategy.evaluate(context))
                    .toList();
            analyzed++;
            proposals += (int) symbolProposals.stream().filter(TradeProposal::isTrade).count();
            NewsAnalysisService.Assessment news = newsAnalysisService.assess(entry.getKey(), now);
            AiAdvisoryProvider.Advisory advisory = advisoryProvider.assess(entry.getKey(), analyses);
            for (TradeProposal proposal : symbolProposals) {
                if (!proposal.isTrade()) {
                    persistDecision(account, proposal, analyses, "NO_TRADE",
                            "NO_TRADE", null, null, null, advisory);
                }
            }
            StrategySignalResolver.Resolution resolution = signalResolver.resolve(symbolProposals);
            if (resolution.selected() == null && !resolution.conflicting()) {
                continue;
            }
            if (resolution.conflicting()) {
                for (TradeProposal proposal : resolution.corroborating()) {
                    if (hasExistingDecision(account, proposal)) {
                        continue;
                    }
                    persistDecision(account, proposal, analyses, "CONFLICT",
                            "CONFLICTING_STRATEGY_SIGNALS",
                            "Opposing strategies detected; no command was created",
                            null, null, advisory);
                }
                continue;
            }
            TradeProposal selected = resolution.selected();
            for (TradeProposal proposal : resolution.corroborating()) {
                if (!hasExistingDecision(account, proposal)) {
                    persistDecision(account, proposal, analyses, "CORROBORATING",
                            "NOT_SELECTED",
                            "Same-direction signal recorded as corroboration; one proposal per symbol is risk-assessed",
                            null, null, advisory);
                }
            }
            if (hasExistingDecision(account, selected)) {
                continue;
            }
            RiskAssessment risk = riskManagementService.assess(
                    selected,
                    account,
                    accountSnapshot,
                    specification,
                    context,
                    news,
                    now);
            String decisionStatus;
            UUID commandId = null;
            if (!risk.approved()) {
                decisionStatus = "RISK_REJECTED";
            } else if (accountModeAuthorized(account)
                    && commandProductionAllowed(account)
                    && botControlService.canSubmitNewEntry()) {
                persistDecision(account, selected, analyses, "COMMAND_CREATING",
                        "COMMAND_CREATING", risk.explanation(), risk, null, advisory);
                commandId = createCommand(account, selected, risk, advisory, now);
                decisionStatus = "COMMAND_CREATED";
                commands++;
            } else if (botControlService.getTradingMode() == BotControlService.TradingMode.MONITOR_ONLY) {
                decisionStatus = "APPROVED_MONITOR_ONLY";
            } else {
                decisionStatus = "APPROVED_NOT_AUTHORIZED";
            }
            persistDecision(account, selected, analyses, decisionStatus,
                    decisionStatus, risk.explanation(), risk, commandId, advisory);
        }
        return new ScanSummary(
                account.getId(), analyzed, unreliable, proposals, commands,
                botControlService.getTradingMode().name());
    }

    private Map<String, TechnicalIndicatorService.Analysis> analyzeTimeframes(
            String accountId, SymbolSpecification specification, Instant now) {
        Map<String, TechnicalIndicatorService.Analysis> analyses = new HashMap<>();
        for (String timeframe : TIMEFRAMES) {
            List<MarketCandle> candles = candleRepository
                    .findTop500ByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                            accountId, specification.getSymbol(), timeframe);
            analyses.put(timeframe, indicatorService.analyze(
                    candles, timeframe, now, strategyProperties.minimumCandles()));
        }
        return Map.copyOf(analyses);
    }

    private boolean usableMarketInputs(SymbolSpecification specification, MarketTick tick, Instant now) {
        return tick != null
                && tick.getBid() != null && tick.getAsk() != null
                && tick.getBid().signum() > 0 && tick.getAsk().compareTo(tick.getBid()) >= 0
                && tick.getReceivedAt() != null && !tick.getReceivedAt().isAfter(now)
                && Duration.between(tick.getReceivedAt(), now).toSeconds()
                <= riskPolicy.marketTickMaxAgeSeconds()
                && specification.getTickSize() != null && specification.getTickSize().signum() > 0
                && specification.getDigits() != null && specification.getDigits() >= 0
                && specification.getCapturedAt() != null && !specification.getCapturedAt().isAfter(now)
                && Duration.between(specification.getCapturedAt(), now).toSeconds()
                <= riskPolicy.symbolSpecMaxAgeSeconds();
    }

    private MarketAnalysisContext marketContext(
            SymbolSpecification specification,
            MarketTick tick,
            Map<String, TechnicalIndicatorService.Analysis> analyses,
            Instant now) {
        BigDecimal spread = tick.getAsk().subtract(tick.getBid());
        BigDecimal spreadTicks = spread.divide(specification.getTickSize(), 8, RoundingMode.CEILING);
        return new MarketAnalysisContext(
                specification.getCanonicalSymbol(),
                specification.getSymbol(),
                tick.getBid(),
                tick.getAsk(),
                specification.getTickSize(),
                specification.getDigits(),
                spreadTicks,
                analyses,
                now,
                tick.getReceivedAt());
    }

    private boolean accountModeAuthorized(AccountProfile account) {
        if ("DEMO".equals(account.getAccountType())) {
            return Integer.valueOf(0).equals(account.getAccountTradeMode())
                    && botControlService.getTradingMode()
                    == BotControlService.TradingMode.DEMO_AUTOMATED;
        }
        return "LIVE".equals(account.getAccountType())
                && Integer.valueOf(2).equals(account.getAccountTradeMode())
                && botControlService.isLiveAuthorizedFor(account.getId(), account.getTerminalId());
    }

    /**
     * Command production is allowed when the static flag is enabled, or when
     * the operator has explicitly authorized DEMO_AUTOMATED for this account
     * via the dashboard approval flow. LIVE_AUTOMATED always additionally
     * requires the static flag as a second deliberate gate.
     */
    private boolean commandProductionAllowed(AccountProfile account) {
        if (strategyProperties.commandProductionEnabled()) {
            return true;
        }
        return "DEMO".equals(account.getAccountType())
                && botControlService.getTradingMode()
                == BotControlService.TradingMode.DEMO_AUTOMATED;
    }

    private String executionMode(AccountProfile account) {
        if (!accountModeAuthorized(account)) {
            throw new IllegalArgumentException("The account is not authorized for automated execution");
        }
        return "LIVE".equals(account.getAccountType()) ? "LIVE_AUTOMATED" : "DEMO_AUTOMATED";
    }

    private UUID createCommand(
            AccountProfile account,
            TradeProposal proposal,
            RiskAssessment risk,
            AiAdvisoryProvider.Advisory advisory,
            Instant now) {
        String executionMode = executionMode(account);
        String identity = account.getId() + "|" + account.getTerminalId() + "|"
                + executionMode + "|" + proposal.symbol() + "|" + proposal.strategyName() + "|"
                + proposal.signalCandleTime();
        String idempotencyKey = "strategy:" + UUID.nameUUIDFromBytes(
                identity.getBytes(StandardCharsets.UTF_8));
        TradeCommand existing = commandRepository.findByIdempotencyKey(idempotencyKey).orElse(null);
        if (existing != null) {
            return existing.getId();
        }
        TradeCommand command = new TradeCommand();
        command.setId(UUID.nameUUIDFromBytes(idempotencyKey.getBytes(StandardCharsets.UTF_8)));
        command.setSignalId(decisionId(account, proposal));
        command.setAccountId(account.getId());
        command.setBrokerServer(account.getBrokerServer());
        command.setTerminalId(account.getTerminalId());
        command.setExecutionMode(executionMode);
        command.setIdempotencyKey(idempotencyKey);
        command.setCommandType("OPEN_MARKET");
        command.setSymbol(proposal.brokerSymbol());
        command.setDirection(proposal.direction());
        command.setVolume(risk.approvedVolume());
        command.setStopLoss(proposal.stopLoss());
        command.setTakeProfit(proposal.takeProfit());
        command.setReferencePrice(proposal.proposedEntryPrice());
        command.setMaxSlippageTicks(("LIVE".equals(account.getAccountType())
                ? liveRiskPolicy.maxSlippageTicks()
                : riskPolicy.maxSlippageTicks()).intValueExact());
        command.setExpiresAt(now.plus(COMMAND_LIFETIME));
        command.setStatus("PENDING");
        command.setRiskExplanation(risk.explanation()
                + "; AI advisory status: " + advisory.status());
        command.setCreatedAt(now);
        commandRepository.save(command);
        return command.getId();
    }

    private boolean hasExistingDecision(AccountProfile account, TradeProposal proposal) {
        return decisionRepository
                .findByAccountIdAndTerminalIdAndSymbolAndStrategyNameAndSourceCandleTime(
                        account.getId(), account.getTerminalId(), proposal.symbol(),
                        proposal.strategyName(), proposal.signalCandleTime())
                .isPresent();
    }

    private void persistDecision(
            AccountProfile account,
            TradeProposal proposal,
            Map<String, TechnicalIndicatorService.Analysis> analyses,
            String dataStatus,
            String decisionStatus,
            String riskExplanation,
            RiskAssessment risk,
            UUID commandId,
            AiAdvisoryProvider.Advisory advisory) {
        StrategyDecision decision = decisionRepository
                .findByAccountIdAndTerminalIdAndSymbolAndStrategyNameAndSourceCandleTime(
                        account.getId(), account.getTerminalId(), proposal.symbol(),
                        proposal.strategyName(), proposal.signalCandleTime())
                .orElseGet(StrategyDecision::new);
        if (decision.getId() == null) {
            decision.setId(decisionId(account, proposal));
        }
        decision.setAccountId(account.getId());
        decision.setBrokerServer(account.getBrokerServer());
        decision.setTerminalId(account.getTerminalId());
        decision.setSymbol(proposal.symbol());
        decision.setBrokerSymbol(proposal.brokerSymbol());
        decision.setTimeframe(proposal.timeframe());
        decision.setStrategyName(proposal.strategyName());
        decision.setDirection(proposal.direction());
        decision.setEntryPrice(proposal.proposedEntryPrice());
        decision.setStopLoss(proposal.stopLoss());
        decision.setTakeProfit(proposal.takeProfit());
        decision.setRiskRewardRatio(proposal.riskRewardRatio());
        decision.setSignalStrength(proposal.signalStrength());
        decision.setSupportingIndicators(serializeIndicators(proposal, analyses, advisory));
        decision.setEntryConditions(proposal.entryConditions());
        decision.setExplanation(proposal.explanation());
        decision.setDataStatus(dataStatus);
        decision.setDecisionStatus(decisionStatus);
        decision.setRiskExplanation(riskExplanation);
        if ("LIVE".equals(account.getAccountType())) {
            decision.setMinimumRiskUsd(liveRiskPolicy.minimumRiskUsd());
            decision.setMaximumRiskUsd(liveRiskPolicy.maximumRiskUsd());
        } else {
            decision.setMinimumRiskUsd(riskPolicy.minimumRiskUsd());
            decision.setMaximumRiskUsd(riskPolicy.maximumRiskUsd());
        }
        decision.setSelectedRiskUsd(null);
        decision.setPermittedRiskUsd(null);
        decision.setActualRiskUsd(null);
        decision.setRiskPercentOfEquity(null);
        decision.setSelectedRiskLevel(proposal.isTrade() ? "NOT_EVALUATED" : "NOT_SELECTED");
        decision.setRiskSelectionReason(proposal.isTrade()
                ? riskExplanation : "No directional proposal; dollar risk was not selected.");
        decision.setExpectedProfitUsd(null);
        decision.setRemainingDailyLossUsd(null);
        decision.setRemainingWeeklyLossUsd(null);
        if (risk != null) {
            decision.setRiskAmount(risk.estimatedRiskAmount());
            decision.setApprovedVolume(risk.approvedVolume());
            DollarRiskDetails details = risk.dollarRiskDetails();
            if (details != null) {
                decision.setMinimumRiskUsd(details.minimumRiskUsd());
                decision.setMaximumRiskUsd(details.maximumRiskUsd());
                decision.setSelectedRiskUsd(details.selectedRiskUsd());
                decision.setPermittedRiskUsd(details.permittedRiskUsd());
                decision.setActualRiskUsd(details.actualRiskUsd());
                decision.setRiskPercentOfEquity(details.riskPercentOfEquity());
                decision.setSelectedRiskLevel(details.selectedRiskLevel());
                decision.setRiskSelectionReason(details.selectionReason());
                decision.setExpectedProfitUsd(details.expectedProfitUsd());
                decision.setRemainingDailyLossUsd(details.remainingDailyLossUsd());
                decision.setRemainingWeeklyLossUsd(details.remainingWeeklyLossUsd());
            }
        }
        if (commandId != null) {
            decision.setCommandId(commandId);
        }
        decision.setSourceCandleTime(proposal.signalCandleTime());
        decision.setEvaluatedAt(proposal.timestamp());
        if ("COMMAND_CREATING".equals(decisionStatus)) {
            decisionRepository.saveAndFlush(decision);
        } else {
            decisionRepository.save(decision);
        }
    }

    private UUID decisionId(AccountProfile account, TradeProposal proposal) {
        String identity = account.getId() + "|" + account.getTerminalId() + "|"
                + proposal.symbol() + "|" + proposal.strategyName() + "|"
                + proposal.signalCandleTime();
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    private String serializeIndicators(
            TradeProposal proposal,
            Map<String, TechnicalIndicatorService.Analysis> analyses,
            AiAdvisoryProvider.Advisory advisory) {
        Map<String, Object> values = new HashMap<>();
        values.put("strategy", proposal.supportingIndicators());
        values.put("timeframes", analyses);
        values.put("aiAdvisoryStatus", advisory.status());
        values.put("aiAdvisory", advisory.summary());
        try {
            return objectMapper.writeValueAsString(values);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Could not serialize strategy analysis", ex);
        }
    }

    public record ScanSummary(
            String accountId,
            int analyzedSymbols,
            int unreliableSymbols,
            int directionalProposals,
            int commandsCreated,
            String mode
    ) {}
}
