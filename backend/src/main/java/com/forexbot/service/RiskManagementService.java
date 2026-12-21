package com.forexbot.service;

import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.config.LiveRiskPolicyProperties;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.entity.Mt5ClosedTrade;
import com.forexbot.entity.Mt5PositionSnapshot;
import com.forexbot.entity.SymbolSpecification;
import com.forexbot.repository.AccountSnapshotRepository;
import com.forexbot.repository.Mt5ClosedTradeRepository;
import com.forexbot.repository.Mt5ClosedTradeSyncRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.SymbolSpecificationRepository;
import com.forexbot.repository.TradeCommandRepository;
import com.forexbot.strategy.MarketAnalysisContext;
import com.forexbot.strategy.TradeProposal;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
public class RiskManagementService {
    private static final BigDecimal MAX_RISK_PER_TRADE = new BigDecimal("0.0025");
    private static final BigDecimal MAX_LIVE_RISK_PER_TRADE = new BigDecimal("0.001");
    private static final BigDecimal MIN_CONFIGURABLE_RISK_USD = new BigDecimal("0.50");
    private static final BigDecimal MAX_CONFIGURABLE_RISK_USD = new BigDecimal("2.00");
    private static final BigDecimal EXCEPTIONAL_SETUP_STRENGTH = new BigDecimal("0.90");
    private static final int VALIDATED_STRATEGY_SAMPLE_SIZE = 20;
    private static final BigDecimal MINIMUM_VALIDATED_PROFIT_FACTOR = new BigDecimal("1.20");
    private static final Duration STRATEGY_VALIDATION_LOOKBACK = Duration.ofDays(180);
    private static final Set<String> SUPPORTED_SYMBOLS =
            Set.of("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "USDCAD",
                    "NZDUSD", "EURJPY", "GBPJPY", "EURGBP");
    private static final Set<String> ACTIVE_COMMAND_STATUSES =
            Set.of("PENDING", "DISPATCHED", "ACCEPTED", "PLACED", "UNKNOWN");

    private final RiskPolicyProperties policy;
    private final LiveRiskPolicyProperties livePolicy;
    private final AccountSnapshotRepository accountSnapshotRepository;
    private final SymbolSpecificationRepository specificationRepository;
    private final Mt5PositionSnapshotRepository positionRepository;
    private final Mt5ClosedTradeRepository closedTradeRepository;
    private final Mt5ClosedTradeSyncRepository closedTradeSyncRepository;
    private final TradeCommandRepository commandRepository;
    private final AdaptivePositionSizingService positionSizingService;
    private final UsdRiskCurrencyConverter usdRiskCurrencyConverter;
    private final BotControlService botControlService;

    public RiskManagementService(
            RiskPolicyProperties policy,
            LiveRiskPolicyProperties livePolicy,
            AccountSnapshotRepository accountSnapshotRepository,
            SymbolSpecificationRepository specificationRepository,
            Mt5PositionSnapshotRepository positionRepository,
            Mt5ClosedTradeRepository closedTradeRepository,
            Mt5ClosedTradeSyncRepository closedTradeSyncRepository,
            TradeCommandRepository commandRepository,
            AdaptivePositionSizingService positionSizingService,
            UsdRiskCurrencyConverter usdRiskCurrencyConverter,
            BotControlService botControlService) {
        this.policy = policy;
        this.livePolicy = livePolicy;
        this.accountSnapshotRepository = accountSnapshotRepository;
        this.specificationRepository = specificationRepository;
        this.positionRepository = positionRepository;
        this.closedTradeRepository = closedTradeRepository;
        this.closedTradeSyncRepository = closedTradeSyncRepository;
        this.commandRepository = commandRepository;
        this.positionSizingService = positionSizingService;
        this.usdRiskCurrencyConverter = usdRiskCurrencyConverter;
        this.botControlService = botControlService;
    }

    @PostConstruct
    void validatePolicy() {
        if (!validRiskLimits(
                    policy.riskPerTrade(), MAX_RISK_PER_TRADE,
                    policy.minimumRiskRewardRatio(), policy.maxDailyLoss(), policy.maxWeeklyLoss(),
                    policy.maxDrawdown(), policy.maxOpenPositions(), policy.maxAggregateOpenRisk(),
                    policy.maxCurrencyExposureLots(), policy.maxSpreadTicks(), policy.maxSlippageTicks(),
                    policy.minimumFreeMarginRatio(), policy.maxConsecutiveLosses())
                || !validRiskLimits(
                    livePolicy.riskPerTrade(), MAX_LIVE_RISK_PER_TRADE,
                    livePolicy.minimumRiskRewardRatio(), livePolicy.maxDailyLoss(),
                    livePolicy.maxWeeklyLoss(), livePolicy.maxDrawdown(), livePolicy.maxOpenPositions(),
                    livePolicy.maxAggregateOpenRisk(), livePolicy.maxCurrencyExposureLots(),
                    livePolicy.maxSpreadTicks(), livePolicy.maxSlippageTicks(),
                    livePolicy.minimumFreeMarginRatio(), livePolicy.maxConsecutiveLosses())
                || !validDollarRiskRange(policy.minimumRiskUsd(), policy.maximumRiskUsd())
                || !validDollarRiskRange(livePolicy.minimumRiskUsd(), livePolicy.maximumRiskUsd())
                || policy.closedHistoryMaxAgeSeconds() < 1
                || policy.accountMaxAgeSeconds() < 1
                || policy.marketTickMaxAgeSeconds() < 1
                || policy.positionSnapshotMaxAgeSeconds() < 1
                || policy.symbolSpecMaxAgeSeconds() < 1
                || policy.newsMaxAgeSeconds() < 1
                || policy.newsRestrictionBeforeMinutes() < 0
                || policy.newsRestrictionAfterMinutes() < 0) {
            throw new IllegalStateException("Configured risk policy contains an invalid or unsafe limit");
        }
    }

    private boolean validRiskLimits(
            BigDecimal riskPerTrade,
            BigDecimal maximumRiskPerTrade,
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
            int maxConsecutiveLosses) {
        return riskPerTrade != null && riskPerTrade.signum() > 0
                && riskPerTrade.compareTo(maximumRiskPerTrade) <= 0
                && minimumRiskRewardRatio != null && minimumRiskRewardRatio.signum() > 0
                && isFraction(maxDailyLoss) && isFraction(maxWeeklyLoss)
                && isFraction(maxDrawdown) && isFraction(maxAggregateOpenRisk)
                && maxOpenPositions >= 1
                && maxCurrencyExposureLots != null && maxCurrencyExposureLots.signum() > 0
                && maxSpreadTicks != null && maxSpreadTicks.signum() > 0
                && maxSlippageTicks != null && maxSlippageTicks.signum() > 0
                && minimumFreeMarginRatio != null && minimumFreeMarginRatio.signum() >= 0
                && minimumFreeMarginRatio.compareTo(BigDecimal.ONE) < 0
                && maxConsecutiveLosses >= 1;
    }

    public RiskAssessment assess(
            TradeProposal proposal,
            AccountProfile account,
            AccountSnapshot accountSnapshot,
            SymbolSpecification selectedSpecification,
            MarketAnalysisContext market,
            NewsAnalysisService.Assessment news,
            Instant now) {
        List<String> reasons = new ArrayList<>();
        if (proposal == null || !proposal.isTrade()) {
            return rejected("NO_TRADE", "There is no directional proposal to validate");
        }
        if (proposal.symbol() == null || !SUPPORTED_SYMBOLS.contains(proposal.symbol())
                || proposal.brokerSymbol() == null || proposal.brokerSymbol().isBlank()) {
            return rejected("RISK_REJECTED", "Proposal must identify a supported pair and broker symbol");
        }
        if (account == null || accountSnapshot == null || selectedSpecification == null || market == null) {
            return rejected("ACCOUNT_OR_INSTRUMENT_UNAVAILABLE", "Account or broker instrument data is unavailable");
        }
        RiskLimits limits = riskLimits(account);
        if (!Objects.equals(proposal.symbol(), market.symbol())
                || !Objects.equals(proposal.brokerSymbol(), market.brokerSymbol())
                || market.marketDataTime() == null
                || market.marketDataTime().isAfter(now)
                || isOlderThan(market.marketDataTime(), now, policy.marketTickMaxAgeSeconds())
                || proposal.timestamp() == null || proposal.timestamp().isAfter(now)
                || isOlderThan(proposal.timestamp(), now, policy.marketTickMaxAgeSeconds())) {
            reasons.add("QUOTE_INVALID: Proposal and market quote identity or freshness is invalid");
        }
        if (account.getAccountType() == null
                || !Set.of("DEMO", "LIVE").contains(account.getAccountType())
                || account.getAccountTradeMode() == null
                || !account.getId().equals(botControlService.getActiveAccountId())) {
            reasons.add("ACCOUNT_TYPE_MISMATCH: Only an MT5 metadata-verified DEMO or explicitly authorized LIVE account is eligible");
        }
        if (!accountModeAuthorized(account)) {
            reasons.add("ACCOUNT_MODE_NOT_AUTHORIZED: The account type is not authorized for the active trading mode");
        }
        if (!Boolean.TRUE.equals(account.getActive()) || !Boolean.TRUE.equals(account.getConnected())
                || !Boolean.TRUE.equals(account.getTradingAllowed())
                || !tradeModeMatches(account.getAccountType(), account.getAccountTradeMode())
                || account.getTerminalId() == null || account.getTerminalId().isBlank()
                || account.getLastSeenAt() == null
                || isOlderThan(account.getLastSeenAt(), now, policy.accountMaxAgeSeconds())) {
            reasons.add("ACCOUNT_HEARTBEAT_INVALID: The connected account heartbeat or trading permission is stale or disabled");
        }
        if (account.getLastPositionSnapshotAt() == null
                || isOlderThan(account.getLastPositionSnapshotAt(), now, policy.positionSnapshotMaxAgeSeconds())) {
            reasons.add("STALE_POSITION_SNAPSHOT: A fresh terminal position snapshot is required for open-risk validation");
        }
        if (accountSnapshot.getEquity() == null || accountSnapshot.getEquity().signum() <= 0
                || accountSnapshot.getFreeMargin() == null
                || accountSnapshot.getAccountCurrency() == null
                || !accountSnapshot.getAccountCurrency().equals(account.getAccountCurrency())
                || !account.getBrokerServer().equals(accountSnapshot.getBrokerServer())
                || !account.getAccountLogin().equals(accountSnapshot.getAccountLogin())
                || !account.getTerminalId().equals(accountSnapshot.getTerminalId())
                || !Boolean.TRUE.equals(accountSnapshot.getAccountConnected())
                || !Boolean.TRUE.equals(accountSnapshot.getTradingAllowed())
                || !Objects.equals(account.getAccountType(), accountSnapshot.getAccountType())
                || !Objects.equals(account.getAccountTradeMode(), accountSnapshot.getAccountTradeMode())
                || accountSnapshot.getCapturedAt() == null
                || isOlderThan(accountSnapshot.getCapturedAt(), now, policy.accountMaxAgeSeconds())) {
            reasons.add("ACCOUNT_SNAPSHOT_INVALID: Fresh positive equity, free margin, and matching account currency are required");
        }
        if (!selectedSpecification.isTradeAllowed()
                || !account.getId().equals(selectedSpecification.getAccountId())
                || !account.getBrokerServer().equals(selectedSpecification.getBrokerServer())
                || !proposal.symbol().equals(selectedSpecification.getCanonicalSymbol())
                || !proposal.brokerSymbol().equals(selectedSpecification.getSymbol())
                || selectedSpecification.getTickSize() == null
                || selectedSpecification.getTickValue() == null
                || selectedSpecification.getContractSize() == null
                || selectedSpecification.getMinimumVolume() == null
                || selectedSpecification.getMaximumVolume() == null
                || selectedSpecification.getVolumeStep() == null
                || selectedSpecification.getDigits() == null
                || selectedSpecification.getDigits() < 0
                || isOlderThan(selectedSpecification.getCapturedAt(), now, policy.symbolSpecMaxAgeSeconds())) {
            reasons.add("BROKER_SPEC_INVALID: Broker symbol specification is incomplete, stale, or not tradeable");
        }
        if (selectedSpecification.getTickSize() != null
                && selectedSpecification.getTickSize().signum() <= 0
                || selectedSpecification.getTickValue() != null
                && selectedSpecification.getTickValue().signum() <= 0
                || selectedSpecification.getContractSize() != null
                && selectedSpecification.getContractSize().signum() <= 0
                || selectedSpecification.getMinimumVolume() != null
                && selectedSpecification.getMinimumVolume().signum() <= 0
                || selectedSpecification.getMaximumVolume() != null
                && selectedSpecification.getMaximumVolume().signum() <= 0
                || selectedSpecification.getVolumeStep() != null
                && selectedSpecification.getVolumeStep().signum() <= 0) {
            reasons.add("INVALID_VOLUME_PARAMS: Broker instrument sizing parameters must all be positive");
        }
        if (market.spreadTicks() == null || market.spreadTicks().signum() < 0
                || market.spreadTicks().compareTo(limits.maxSpreadTicks()) > 0) {
            reasons.add("SPREAD_TOO_WIDE: Current spread exceeds the configured maximum");
        }
        if (proposal.proposedEntryPrice() == null || proposal.stopLoss() == null
                || proposal.takeProfit() == null || proposal.riskRewardRatio() == null
                || proposal.riskRewardRatio().compareTo(limits.minimumRiskRewardRatio()) < 0
                || !meetsConfiguredRiskReward(proposal, limits.minimumRiskRewardRatio())) {
            reasons.add("REWARD_RISK_BELOW_MINIMUM: Entry, protective stops, or configured minimum reward-to-risk is invalid");
        } else if (!validPriceAndStops(proposal, selectedSpecification, market, limits.maxSlippageTicks())) {
            reasons.add("STOP_DISTANCE_INVALID: Entry, stop-loss, or take-profit violates broker tick or stop-distance rules");
        }
        if (news == null || !news.permitsNewEntry()) {
            reasons.add(news == null ? "News risk assessment is unavailable" : news.explanation());
        }
        if (botEmergencyStopped()) {
            reasons.add("EMERGENCY_STOP_ACTIVE: Emergency stop is active");
        }
        if (!reasons.isEmpty()) {
            return rejected("RISK_REJECTED", reasons);
        }

        BigDecimal equity = accountSnapshot.getEquity();
        UsdRiskCurrencyConverter.Conversion conversion = usdRiskCurrencyConverter.conversion(
                account.getId(), account.getAccountCurrency(), now, policy.marketTickMaxAgeSeconds())
                .orElse(null);
        if (conversion == null) {
            return rejected("RISK_REJECTED",
                    "USD_ACCOUNT_CONVERSION_UNAVAILABLE: A fresh USD conversion quote for the account currency is required");
        }
        PerformanceWindow performance = performance(accountSnapshot, limits, now);
        if (!performance.available()) {
            reasons.add("EQUITY_BASELINE_UNAVAILABLE: Daily, weekly, or all-time equity baseline is unavailable");
        } else {
            if (performance.dailyLossRatio().compareTo(limits.maxDailyLoss()) >= 0) {
                reasons.add("DAILY_LOSS_LIMIT: Maximum daily equity loss reached");
            }
            if (performance.weeklyLossRatio().compareTo(limits.maxWeeklyLoss()) >= 0) {
                reasons.add("WEEKLY_LOSS_LIMIT: Maximum weekly equity loss reached");
            }
            if (performance.drawdownRatio().compareTo(limits.maxDrawdown()) >= 0) {
                reasons.add("DRAWDOWN_LIMIT: Maximum account drawdown reached");
            }
        }

        var sync = closedTradeSyncRepository.findByAccountIdAndBrokerServerAndTerminalId(
                account.getId(), account.getBrokerServer(), account.getTerminalId()).orElse(null);
        if (sync == null || isOlderThan(sync.getSyncedAt(), now, policy.closedHistoryMaxAgeSeconds())) {
            reasons.add("CLOSED_TRADE_HISTORY_UNAVAILABLE: Fresh MT5 closed-trade history is unavailable; loss-streak control cannot be evaluated");
        }
        List<Mt5ClosedTrade> closedTrades = closedTradeRepository
                .findTop100ByAccountIdAndBrokerServerAndTerminalIdOrderByClosedAtDesc(
                        account.getId(), account.getBrokerServer(), account.getTerminalId());
        int consecutiveLosses = countConsecutiveLosses(closedTrades);
        if (consecutiveLosses >= limits.maxConsecutiveLosses()) {
            reasons.add("CONSECUTIVE_LOSS_LIMIT: Consecutive-loss limit reached");
        }

        List<Mt5PositionSnapshot> positions =
                positionRepository.findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
                        account.getId(), account.getBrokerServer(), account.getTerminalId());
        long pendingEntries = commandRepository.countByAccountIdAndStatusIn(
                account.getId(), List.copyOf(ACTIVE_COMMAND_STATUSES));
        if (positions.size() + pendingEntries >= limits.maxOpenPositions()) {
            reasons.add("MAX_POSITIONS_REACHED: Maximum open and pending position count reached");
        }

        Map<String, BigDecimal> currencyExposure = new HashMap<>();
        BigDecimal aggregateOpenRisk = BigDecimal.ZERO;
        boolean openRiskAvailable = true;
        for (Mt5PositionSnapshot position : positions) {
            String pair;
            try {
                pair = canonicalSymbol(position.getSymbol());
            } catch (IllegalArgumentException ex) {
                openRiskAvailable = false;
                break;
            }
            SymbolSpecification spec = findSpecification(account.getId(), pair, position.getSymbol(), now);
            if (spec == null || position.getStopLoss() == null || position.getStopLoss().signum() <= 0
                    || position.getOpenPrice() == null || position.getOpenPrice().signum() <= 0
                    || position.getDirection() == null
                    || !Set.of("BUY", "SELL").contains(position.getDirection())
                    || !spec.isTradeAllowed()
                    || !Objects.equals(account.getBrokerServer(), spec.getBrokerServer())
                    || spec.getTickSize() == null || spec.getTickValue() == null
                    || spec.getTickSize().signum() <= 0 || spec.getTickValue().signum() <= 0
                    || position.getVolume() == null || position.getVolume().signum() <= 0) {
                openRiskAvailable = false;
                break;
            }
            BigDecimal stopDistance = position.getOpenPrice().subtract(position.getStopLoss()).abs();
            BigDecimal ticks = stopDistance.divide(spec.getTickSize(), 10, RoundingMode.CEILING);
            aggregateOpenRisk = aggregateOpenRisk.add(
                    ticks.multiply(spec.getTickValue()).multiply(position.getVolume()));
            addCurrencyExposure(currencyExposure, pair, position.getDirection(), position.getVolume());
        }
        if (!openRiskAvailable) {
            reasons.add("OPEN_RISK_UNMEASURABLE: Existing position risk cannot be measured from current stops and broker specifications");
        }
        if (!performance.available()) {
            return rejected("RISK_REJECTED", reasons, performance, aggregateOpenRisk,
                    positions.size(), consecutiveLosses, currencyExposure);
        }
        if (aggregateOpenRisk.compareTo(equity.multiply(limits.maxAggregateOpenRisk())) >= 0) {
            reasons.add("AGGREGATE_RISK_LIMIT: Aggregate open risk has reached its configured limit");
        }

        BigDecimal slippageAllowance = limits.maxSlippageTicks();
        BigDecimal exposureCap = exposureVolumeCap(
                currencyExposure, proposal.symbol(), proposal.direction(), limits.maxCurrencyExposureLots());
        BigDecimal aggregateRiskRemaining = equity.multiply(limits.maxAggregateOpenRisk())
                .subtract(aggregateOpenRisk).max(BigDecimal.ZERO);
        RiskSelection selection = selectRisk(
                proposal, account, equity, limits, conversion, consecutiveLosses, now);
        BigDecimal percentRiskLimit = equity.multiply(limits.riskPerTrade());
        BigDecimal permittedRiskAccount = selection.selectedRiskAccount().min(percentRiskLimit)
                .min(performance.remainingDailyLoss())
                .min(performance.remainingWeeklyLoss())
                .min(performance.remainingDrawdown())
                .min(aggregateRiskRemaining);
        if (!openRiskAvailable || !reasons.isEmpty()) {
            permittedRiskAccount = BigDecimal.ZERO;
        }
        BigDecimal permittedRiskUsd = conversion.toUsd(permittedRiskAccount);
        BigDecimal minimumRiskAccount = conversion.toAccountCurrency(limits.minimumRiskUsd());
        if (permittedRiskAccount.compareTo(minimumRiskAccount) < 0) {
            reasons.add("USD_RISK_CONFLICT: Existing safety limits permit only $"
                    + permittedRiskUsd.setScale(2, RoundingMode.DOWN).toPlainString()
                    + ", below the configured $"
                    + limits.minimumRiskUsd().setScale(2, RoundingMode.DOWN).toPlainString()
                    + " minimum; no trade will be sized above those limits");
        }
        DollarRiskDetails dollarRiskDetails = new DollarRiskDetails(
                limits.minimumRiskUsd(),
                limits.maximumRiskUsd(),
                selection.selectedRiskUsd(),
                permittedRiskUsd,
                null,
                null,
                selection.level(),
                selection.reason(),
                null,
                conversion.toUsd(performance.remainingDailyLoss()),
                conversion.toUsd(performance.remainingWeeklyLoss()));
        if (reasons.size() > 0) {
            return rejected("RISK_REJECTED", reasons, performance, aggregateOpenRisk,
                    positions.size(), consecutiveLosses, currencyExposure, dollarRiskDetails);
        }
        BigDecimal lossDistance = proposal.proposedEntryPrice().subtract(proposal.stopLoss()).abs();
        BigDecimal riskPerLot = lossDistance
                .divide(selectedSpecification.getTickSize(), 10, RoundingMode.CEILING)
                .multiply(selectedSpecification.getTickValue());
        if (riskPerLot.signum() <= 0) {
            reasons.add("INVALID_RISK_PER_LOT: Risk per lot is not positive");
            return rejected("RISK_REJECTED", reasons, performance, aggregateOpenRisk,
                    positions.size(), consecutiveLosses, currencyExposure, dollarRiskDetails);
        }
        BigDecimal aggregateVolumeCap = aggregateRiskRemaining.divide(riskPerLot, 10, RoundingMode.DOWN);
        exposureCap = exposureCap.min(aggregateVolumeCap);
        BigDecimal marginPerLot = marginPerLot(
                selectedSpecification, proposal, account, now);
        if (marginPerLot == null || marginPerLot.signum() <= 0) {
            reasons.add("MARGIN_UNVERIFIED: Broker margin per lot cannot be verified");
            return rejected("RISK_REJECTED", reasons, performance, aggregateOpenRisk,
                    positions.size(), consecutiveLosses, currencyExposure, dollarRiskDetails);
        }
        BigDecimal minimumFreeMargin = equity.multiply(limits.minimumFreeMarginRatio());
        BigDecimal usableMargin = accountSnapshot.getFreeMargin().subtract(minimumFreeMargin);
        if (usableMargin.signum() <= 0) {
            reasons.add("INSUFFICIENT_MARGIN: Free margin is below the configured safety reserve");
            return rejected("RISK_REJECTED", reasons, performance, aggregateOpenRisk,
                    positions.size(), consecutiveLosses, currencyExposure, dollarRiskDetails);
        }
        AdaptivePositionSizingService.PositionSizingResult sizing = positionSizingService.calculate(
                new AdaptivePositionSizingService.PositionSizingRequest(
                        equity,
                        limits.riskPerTrade(),
                        lossDistance,
                        selectedSpecification.getTickValue(),
                        selectedSpecification.getTickSize(),
                        selectedSpecification.getContractSize(),
                        selectedSpecification.getMinimumVolume(),
                        selectedSpecification.getMaximumVolume(),
                        selectedSpecification.getVolumeStep(),
                        exposureCap,
                        usableMargin,
                        marginPerLot),
                permittedRiskAccount);
        if (!sizing.approved()) {
            reasons.add(sizing.explanation());
            return rejected("RISK_REJECTED", reasons, performance, aggregateOpenRisk,
                    positions.size(), consecutiveLosses, currencyExposure, dollarRiskDetails);
        }
        BigDecimal actualRisk = riskPerLot.multiply(sizing.approvedVolume());
        BigDecimal actualRiskUsd = conversion.toUsd(actualRisk);
        permittedRiskUsd = conversion.toUsd(permittedRiskAccount.min(actualRisk));
        BigDecimal riskPercentOfEquity = actualRisk
                .multiply(BigDecimal.valueOf(100))
                .divide(equity, 8, RoundingMode.HALF_UP);
        BigDecimal rewardDistance = proposal.takeProfit().subtract(proposal.proposedEntryPrice()).abs();
        BigDecimal expectedProfitAccount = rewardDistance
                .divide(selectedSpecification.getTickSize(), 10, RoundingMode.DOWN)
                .multiply(selectedSpecification.getTickValue())
                .multiply(sizing.approvedVolume());
        BigDecimal expectedProfitUsd = conversion.toUsd(expectedProfitAccount);
        dollarRiskDetails = new DollarRiskDetails(
                limits.minimumRiskUsd(),
                limits.maximumRiskUsd(),
                selection.selectedRiskUsd(),
                permittedRiskUsd,
                actualRiskUsd,
                riskPercentOfEquity,
                selection.level(),
                selection.reason() + (actualRisk.compareTo(permittedRiskAccount) < 0
                        ? " Actual permitted risk was reduced further by broker volume-step, margin, or exposure limits."
                        : ""),
                expectedProfitUsd,
                conversion.toUsd(performance.remainingDailyLoss()),
                conversion.toUsd(performance.remainingWeeklyLoss()));
        BigDecimal requestedSpread = market.spreadTicks();
        if (requestedSpread.compareTo(limits.maxSpreadTicks()) > 0
                || slippageAllowance.signum() <= 0) {
            reasons.add("SPREAD_SLIPPAGE_INVALID: Spread or slippage configuration fails closed");
            return rejected("RISK_REJECTED", reasons, performance, aggregateOpenRisk,
                    positions.size(), consecutiveLosses, currencyExposure, dollarRiskDetails);
        }
        addCurrencyExposure(currencyExposure, proposal.symbol(), proposal.direction(), sizing.approvedVolume());

        return new RiskAssessment(
                true,
                "RISK_APPROVED",
                sizing.approvedVolume(),
                actualRisk.min(permittedRiskAccount),
                performance.dailyLossRatio(),
                performance.weeklyLossRatio(),
                performance.drawdownRatio(),
                aggregateOpenRisk,
                positions.size(),
                consecutiveLosses,
                Map.copyOf(currencyExposure),
                "Risk approved within the "
                        + limits.riskPerTrade().multiply(BigDecimal.valueOf(100))
                            .stripTrailingZeros().toPlainString()
                        + "% per-trade cap, equity-loss limits, open-risk, currency, spread, margin, and broker-volume constraints",
                dollarRiskDetails);
    }

    private PerformanceWindow performance(AccountSnapshot current, RiskLimits limits, Instant now) {
        Instant dayStart = LocalDate.ofInstant(now, ZoneOffset.UTC)
                .atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant weekStart = LocalDate.ofInstant(now, ZoneOffset.UTC)
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .atStartOfDay().toInstant(ZoneOffset.UTC);
        BigDecimal dayPeak = accountSnapshotRepository.findPeakEquity(
                current.getBrokerServer(), current.getAccountLogin(), dayStart, now);
        BigDecimal weekPeak = accountSnapshotRepository.findPeakEquity(
                current.getBrokerServer(), current.getAccountLogin(), weekStart, now);
        BigDecimal allTimePeak = accountSnapshotRepository.findAllTimePeakEquity(
                current.getBrokerServer(), current.getAccountLogin(), now);
        if (dayPeak == null || weekPeak == null || allTimePeak == null
                || dayPeak.signum() <= 0 || weekPeak.signum() <= 0 || allTimePeak.signum() <= 0) {
            return PerformanceWindow.unavailable();
        }
        BigDecimal dailyLossAllowance = remainingLossAllowance(
                dayPeak, current.getEquity(), limits.maxDailyLoss());
        BigDecimal weeklyLossAllowance = remainingLossAllowance(
                weekPeak, current.getEquity(), limits.maxWeeklyLoss());
        BigDecimal drawdownAllowance = remainingLossAllowance(
                allTimePeak, current.getEquity(), limits.maxDrawdown());
        return new PerformanceWindow(
                true,
                ratio(dayPeak.subtract(current.getEquity()).max(BigDecimal.ZERO), dayPeak),
                ratio(weekPeak.subtract(current.getEquity()).max(BigDecimal.ZERO), weekPeak),
                ratio(allTimePeak.subtract(current.getEquity()).max(BigDecimal.ZERO), allTimePeak),
                dailyLossAllowance,
                weeklyLossAllowance,
                drawdownAllowance);
    }

    private BigDecimal remainingLossAllowance(
            BigDecimal peakEquity, BigDecimal currentEquity, BigDecimal maximumLossRatio) {
        BigDecimal allowance = peakEquity.multiply(maximumLossRatio);
        BigDecimal lossSoFar = peakEquity.subtract(currentEquity).max(BigDecimal.ZERO);
        return allowance.subtract(lossSoFar).max(BigDecimal.ZERO);
    }

    private RiskSelection selectRisk(
            TradeProposal proposal,
            AccountProfile account,
            BigDecimal equity,
            RiskLimits limits,
            UsdRiskCurrencyConverter.Conversion conversion,
            int consecutiveLosses,
            Instant now) {
        BigDecimal minimumRiskUsd = limits.minimumRiskUsd();
        if (proposal.signalStrength() == null
                || proposal.signalStrength().compareTo(EXCEPTIONAL_SETUP_STRENGTH) < 0) {
            return baseRiskSelection(minimumRiskUsd, conversion,
                    "Base risk selected: setup strength is below 0.90.");
        }
        if (consecutiveLosses > 0) {
            return baseRiskSelection(minimumRiskUsd, conversion,
                    "Base risk retained: risk is never increased during a consecutive-loss streak.");
        }

        List<StrategyPerformanceSample> samples =
                closedTradeRepository.findStrategyPerformanceSamples(
                        account.getId(), account.getBrokerServer(), account.getTerminalId(),
                        now.minus(STRATEGY_VALIDATION_LOOKBACK), now)
                        .stream()
                        .filter(sample -> proposal.strategyName().equals(sample.strategyName()))
                        .toList();
        if (samples.size() < VALIDATED_STRATEGY_SAMPLE_SIZE) {
            return baseRiskSelection(minimumRiskUsd, conversion,
                    "Base risk selected: strategy needs at least "
                            + VALIDATED_STRATEGY_SAMPLE_SIZE
                            + " independently linked, closed MT5 positions before risk can increase.");
        }

        BigDecimal grossProfit = samples.stream()
                .map(StrategyPerformanceSample::realizedPnl)
                .filter(pnl -> pnl.signum() > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal grossLoss = samples.stream()
                .map(StrategyPerformanceSample::realizedPnl)
                .filter(pnl -> pnl.signum() < 0)
                .map(BigDecimal::abs)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal netProfit = grossProfit.subtract(grossLoss);
        BigDecimal profitFactor = grossLoss.signum() == 0
                ? (grossProfit.signum() > 0 ? new BigDecimal("999") : BigDecimal.ZERO)
                : grossProfit.divide(grossLoss, 8, RoundingMode.DOWN);
        if (netProfit.signum() <= 0
                || profitFactor.compareTo(MINIMUM_VALIDATED_PROFIT_FACTOR) < 0) {
            return baseRiskSelection(minimumRiskUsd, conversion,
                    "Base risk selected: recent linked MT5 results do not meet positive net profit and 1.20 profit-factor validation.");
        }

        BigDecimal equityUsd = conversion.toUsdFloor(equity);
        BigDecimal equityBasedRiskUsd = equityUsd.multiply(limits.riskPerTrade());
        BigDecimal selectedRiskUsd = equityBasedRiskUsd
                .max(minimumRiskUsd)
                .min(limits.maximumRiskUsd());
        return new RiskSelection(
                selectedRiskUsd,
                conversion.toAccountCurrency(selectedRiskUsd),
                "ENHANCED_VALIDATED",
                "Enhanced risk selected: setup strength is at least 0.90 and "
                        + samples.size() + " independently linked closed MT5 positions validate this strategy "
                        + "(profit factor " + profitFactor.stripTrailingZeros().toPlainString()
                        + "); equity-based selection is capped by the configured maximum and all existing limits.");
    }

    private RiskSelection baseRiskSelection(
            BigDecimal minimumRiskUsd,
            UsdRiskCurrencyConverter.Conversion conversion,
            String reason) {
        return new RiskSelection(
                minimumRiskUsd,
                conversion.toAccountCurrency(minimumRiskUsd),
                "BASE",
                reason);
    }

    private BigDecimal ratio(BigDecimal numerator, BigDecimal denominator) {
        return numerator.divide(denominator, 8, RoundingMode.HALF_UP);
    }

    private int countConsecutiveLosses(List<Mt5ClosedTrade> trades) {
        int losses = 0;
        for (Mt5ClosedTrade trade : trades) {
            if (trade.getRealizedPnl().signum() < 0) {
                losses++;
            } else {
                break;
            }
        }
        return losses;
    }

    private BigDecimal exposureVolumeCap(
            Map<String, BigDecimal> current,
            String pair,
            String direction,
            BigDecimal maximumPerCurrency) {
        String base = pair.substring(0, 3);
        String quote = pair.substring(3, 6);
        BigDecimal baseSign = "BUY".equals(direction) ? BigDecimal.ONE : BigDecimal.ONE.negate();
        BigDecimal quoteSign = baseSign.negate();
        BigDecimal baseCurrent = current.getOrDefault(base, BigDecimal.ZERO);
        BigDecimal quoteCurrent = current.getOrDefault(quote, BigDecimal.ZERO);
        return capacity(baseCurrent, baseSign, maximumPerCurrency)
                .min(capacity(quoteCurrent, quoteSign, maximumPerCurrency));
    }

    private BigDecimal capacity(BigDecimal current, BigDecimal additionSign, BigDecimal limit) {
        if (current.signum() == 0 || current.signum() == additionSign.signum()) {
            return limit.subtract(current.abs()).max(BigDecimal.ZERO);
        }
        return limit.add(current.abs()).max(BigDecimal.ZERO);
    }

    private void addCurrencyExposure(
            Map<String, BigDecimal> exposure, String pair, String direction, BigDecimal volume) {
        BigDecimal sign = "BUY".equals(direction) ? BigDecimal.ONE : BigDecimal.ONE.negate();
        exposure.merge(pair.substring(0, 3), volume.multiply(sign), BigDecimal::add);
        exposure.merge(pair.substring(3, 6), volume.multiply(sign.negate()), BigDecimal::add);
    }

    private SymbolSpecification findSpecification(
            String accountId, String canonicalSymbol, String brokerSymbol, Instant now) {
        return specificationRepository.findByAccountIdOrderByCapturedAtDesc(accountId).stream()
                .filter(spec -> canonicalSymbol.equals(spec.getCanonicalSymbol()))
                .filter(spec -> brokerSymbol.equals(spec.getSymbol()))
                .filter(spec -> spec.isTradeAllowed())
                .filter(spec -> spec.getTickSize() != null && spec.getTickSize().signum() > 0)
                .filter(spec -> spec.getTickValue() != null && spec.getTickValue().signum() > 0)
                .filter(spec -> spec.getCapturedAt() != null
                        && !isOlderThan(spec.getCapturedAt(), now, policy.symbolSpecMaxAgeSeconds()))
                .findFirst()
                .orElse(null);
    }

    private BigDecimal marginPerLot(
            SymbolSpecification specification,
            TradeProposal proposal,
            AccountProfile account,
            Instant now) {
        if (specification.getMarginInitial() != null && specification.getMarginInitial().signum() > 0) {
            return specification.getMarginInitial();
        }
        if (specification.getMarginMaintenance() != null
                && specification.getMarginMaintenance().signum() > 0) {
            return specification.getMarginMaintenance();
        }
        String pair = proposal.symbol();
        String accountCurrency = account.getAccountCurrency().toUpperCase(Locale.ROOT);
        BigDecimal contract = specification.getContractSize();
        long leverage = account.getLeverage() == null ? 0 : account.getLeverage();
        if (contract == null || contract.signum() <= 0 || leverage <= 0) {
            return null;
        }
        BigDecimal notional;
        if (pair.substring(3, 6).equals(accountCurrency)) {
            notional = contract.multiply(proposal.proposedEntryPrice());
        } else if (pair.substring(0, 3).equals(accountCurrency)) {
            notional = contract;
        } else if ("USD".equals(accountCurrency)) {
            String baseCurrency = pair.substring(0, 3);
            Optional<UsdRiskCurrencyConverter.Conversion> baseConversion =
                    usdRiskCurrencyConverter.conversion(
                            account.getId(), baseCurrency, now,
                            policy.marketTickMaxAgeSeconds());
            if (baseConversion.isEmpty()) {
                return null;
            }
            return baseConversion.get().toUsd(contract.divide(
                    BigDecimal.valueOf(leverage), 10, RoundingMode.CEILING));
        } else {
            return null;
        }
        return notional.divide(BigDecimal.valueOf(leverage), 10, RoundingMode.CEILING);
    }

    private String canonicalSymbol(String brokerSymbol) {
        if (brokerSymbol == null || brokerSymbol.isBlank()) {
            throw new IllegalArgumentException("Broker symbol is missing");
        }
        String normalized = brokerSymbol.toUpperCase(Locale.ROOT);
        String found = null;
        for (String pair : SUPPORTED_SYMBOLS) {
            int match = normalized.indexOf(pair);
            if (match >= 0) {
                if (normalized.indexOf(pair, match + 1) >= 0 || found != null) {
                    throw new IllegalArgumentException("Ambiguous broker symbol cannot be risk-assessed");
                }
                found = pair;
            }
        }
        if (found == null) {
            throw new IllegalArgumentException("Unsupported broker symbol cannot be risk-assessed");
        }
        return found;
    }

    private boolean isOlderThan(Instant timestamp, Instant now, long maximumAgeSeconds) {
        if (timestamp == null) {
            return true;
        }
        Duration age = Duration.between(timestamp, now);
        return age.isNegative() || age.toSeconds() > maximumAgeSeconds;
    }

    private boolean isFraction(BigDecimal value) {
        return value != null && value.signum() > 0 && value.compareTo(BigDecimal.ONE) < 0;
    }

    private boolean validDollarRiskRange(BigDecimal minimum, BigDecimal maximum) {
        return minimum != null && maximum != null
                && minimum.compareTo(MIN_CONFIGURABLE_RISK_USD) >= 0
                && minimum.compareTo(MAX_CONFIGURABLE_RISK_USD) <= 0
                && maximum.compareTo(MIN_CONFIGURABLE_RISK_USD) >= 0
                && maximum.compareTo(MAX_CONFIGURABLE_RISK_USD) <= 0
                && minimum.compareTo(maximum) <= 0;
    }

    private boolean validPriceAndStops(
            TradeProposal proposal,
            SymbolSpecification specification,
            MarketAnalysisContext market,
            BigDecimal maxSlippageTicks) {
        BigDecimal entry = proposal.proposedEntryPrice();
        BigDecimal stopLoss = proposal.stopLoss();
        BigDecimal takeProfit = proposal.takeProfit();
        BigDecimal tickSize = specification.getTickSize();
        if (entry.signum() <= 0 || stopLoss.signum() <= 0 || takeProfit.signum() <= 0
                || tickSize == null || tickSize.signum() <= 0
                || market.bid() == null || market.ask() == null
                || market.bid().signum() <= 0 || market.ask().compareTo(market.bid()) < 0
                || !isTickAligned(entry, tickSize)
                || !isTickAligned(stopLoss, tickSize)
                || !isTickAligned(takeProfit, tickSize)) {
            return false;
        }
        boolean buy = "BUY".equals(proposal.direction());
        if (!buy && !"SELL".equals(proposal.direction())) {
            return false;
        }
        BigDecimal expectedEntry = buy ? market.ask() : market.bid();
        BigDecimal maximumPriceDrift = tickSize.multiply(maxSlippageTicks);
        BigDecimal minimumStopDistance = BigDecimal.ZERO;
        if (specification.getStopLevelPoints() != null
                && specification.getDigits() != null && specification.getStopLevelPoints() > 0) {
            minimumStopDistance = BigDecimal.valueOf(specification.getStopLevelPoints())
                    .movePointLeft(specification.getDigits());
        }
        return entry.subtract(expectedEntry).abs().compareTo(maximumPriceDrift) <= 0
                && (buy
                    ? stopLoss.compareTo(market.bid().subtract(minimumStopDistance)) <= 0
                        && takeProfit.compareTo(market.ask().add(minimumStopDistance)) >= 0
                    : stopLoss.compareTo(market.ask().add(minimumStopDistance)) >= 0
                        && takeProfit.compareTo(market.bid().subtract(minimumStopDistance)) <= 0);
    }

    private boolean meetsConfiguredRiskReward(
            TradeProposal proposal, BigDecimal minimumRiskRewardRatio) {
        BigDecimal riskDistance = proposal.proposedEntryPrice()
                .subtract(proposal.stopLoss()).abs();
        BigDecimal rewardDistance = proposal.takeProfit()
                .subtract(proposal.proposedEntryPrice()).abs();
        if (riskDistance.signum() <= 0 || rewardDistance.signum() <= 0) {
            return false;
        }
        BigDecimal actualRatio = rewardDistance.divide(riskDistance, 10, RoundingMode.DOWN);
        return actualRatio.compareTo(minimumRiskRewardRatio) >= 0;
    }

    private boolean isTickAligned(BigDecimal price, BigDecimal tickSize) {
        return price.remainder(tickSize).signum() == 0;
    }

    private boolean botEmergencyStopped() {
        return botControlService.getStatus() == BotControlService.BotStatus.EMERGENCY_STOPPED;
    }

    private boolean accountModeAuthorized(AccountProfile account) {
        if (account.getAccountType() == null) {
            return false;
        }
        if ("DEMO".equals(account.getAccountType())) {
            return Integer.valueOf(0).equals(account.getAccountTradeMode())
                    && botControlService.getTradingMode()
                    == BotControlService.TradingMode.DEMO_AUTOMATED;
        }
        return "LIVE".equals(account.getAccountType())
                && Integer.valueOf(2).equals(account.getAccountTradeMode())
                && botControlService.isLiveAuthorizedFor(account.getId(), account.getTerminalId());
    }

    private RiskLimits riskLimits(AccountProfile account) {
        if ("LIVE".equals(account.getAccountType())) {
            return new RiskLimits(
                    livePolicy.riskPerTrade(), livePolicy.minimumRiskRewardRatio(),
                    livePolicy.maxDailyLoss(), livePolicy.maxWeeklyLoss(), livePolicy.maxDrawdown(),
                    livePolicy.maxOpenPositions(), livePolicy.maxAggregateOpenRisk(),
                    livePolicy.maxCurrencyExposureLots(), livePolicy.maxSpreadTicks(),
                    livePolicy.maxSlippageTicks(), livePolicy.minimumFreeMarginRatio(),
                    livePolicy.maxConsecutiveLosses(),
                    livePolicy.minimumRiskUsd(), livePolicy.maximumRiskUsd());
        }
        return new RiskLimits(
                policy.riskPerTrade(), policy.minimumRiskRewardRatio(),
                policy.maxDailyLoss(), policy.maxWeeklyLoss(), policy.maxDrawdown(),
                policy.maxOpenPositions(), policy.maxAggregateOpenRisk(),
                policy.maxCurrencyExposureLots(), policy.maxSpreadTicks(),
                policy.maxSlippageTicks(), policy.minimumFreeMarginRatio(),
                policy.maxConsecutiveLosses(),
                policy.minimumRiskUsd(), policy.maximumRiskUsd());
    }

    private boolean tradeModeMatches(String accountType, Integer tradeMode) {
        if (accountType == null) {
            return false;
        }
        return switch (accountType) {
            case "DEMO" -> Integer.valueOf(0).equals(tradeMode);
            case "LIVE" -> Integer.valueOf(2).equals(tradeMode);
            default -> false;
        };
    }

    private RiskAssessment rejected(String status, String explanation) {
        return rejected(status, List.of(explanation));
    }

    private RiskAssessment rejected(String status, List<String> reasons) {
        return new RiskAssessment(
                false, status, BigDecimal.ZERO, BigDecimal.ZERO,
                null, null, null, null, 0, 0, Map.of(), String.join("; ", reasons), null);
    }

    private RiskAssessment rejected(
            String status,
            List<String> reasons,
            PerformanceWindow performance,
            BigDecimal aggregateRisk,
            int openPositions,
            int consecutiveLosses,
            Map<String, BigDecimal> currencyExposure) {
        return rejected(status, reasons, performance, aggregateRisk, openPositions,
                consecutiveLosses, currencyExposure, null);
    }

    private RiskAssessment rejected(
            String status,
            List<String> reasons,
            PerformanceWindow performance,
            BigDecimal aggregateRisk,
            int openPositions,
            int consecutiveLosses,
            Map<String, BigDecimal> currencyExposure,
            DollarRiskDetails dollarRiskDetails) {
        return new RiskAssessment(
                false,
                status,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                performance == null ? null : performance.dailyLossRatio(),
                performance == null ? null : performance.weeklyLossRatio(),
                performance == null ? null : performance.drawdownRatio(),
                aggregateRisk,
                openPositions,
                consecutiveLosses,
                Map.copyOf(currencyExposure),
                String.join("; ", reasons),
                dollarRiskDetails);
    }

    private record PerformanceWindow(
            boolean available,
            BigDecimal dailyLossRatio,
            BigDecimal weeklyLossRatio,
            BigDecimal drawdownRatio,
            BigDecimal remainingDailyLoss,
            BigDecimal remainingWeeklyLoss,
            BigDecimal remainingDrawdown) {
        static PerformanceWindow unavailable() {
            return new PerformanceWindow(false, null, null, null, null, null, null);
        }
    }

    private record RiskSelection(
            BigDecimal selectedRiskUsd,
            BigDecimal selectedRiskAccount,
            String level,
            String reason) {}

    private record RiskLimits(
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
            BigDecimal maximumRiskUsd) {}
}
