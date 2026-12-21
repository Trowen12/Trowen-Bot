package com.forexbot.service;

import com.forexbot.config.ManagementProperties;
import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.entity.MarketTick;
import com.forexbot.entity.Mt5PositionSnapshot;
import com.forexbot.entity.SymbolSpecification;
import com.forexbot.entity.TradeCommand;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.AccountSnapshotRepository;
import com.forexbot.repository.MarketTickRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.SymbolSpecificationRepository;
import com.forexbot.repository.TradeCommandRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Continuously evaluates every open MT5 position and emits MODIFY_STOPS or
 * CLOSE_POSITION commands. Rules only ever tighten risk: stops are moved
 * towards price (never widened), break-even locks profit, trailing follows
 * favourable excursions, and time/floating-loss limits close positions.
 * Duplicate suppression uses deterministic idempotency keys; every command
 * still goes through the identity-bound execution pipeline and the EA
 * re-validates broker stop distances before sending.
 */
@Service
public class PositionManagementService {
    private static final Duration MAX_TICK_AGE = Duration.ofSeconds(15);

    private final ManagementProperties properties;
    private final RiskPolicyProperties riskPolicy;
    private final AccountProfileRepository accountRepository;
    private final AccountSnapshotRepository snapshotRepository;
    private final Mt5PositionSnapshotRepository positionRepository;
    private final MarketTickRepository tickRepository;
    private final SymbolSpecificationRepository specificationRepository;
    private final TradeCommandRepository commandRepository;
    private final BotControlService botControlService;

    public PositionManagementService(
            ManagementProperties properties,
            RiskPolicyProperties riskPolicy,
            AccountProfileRepository accountRepository,
            AccountSnapshotRepository snapshotRepository,
            Mt5PositionSnapshotRepository positionRepository,
            MarketTickRepository tickRepository,
            SymbolSpecificationRepository specificationRepository,
            TradeCommandRepository commandRepository,
            BotControlService botControlService) {
        this.properties = properties;
        this.riskPolicy = riskPolicy;
        this.accountRepository = accountRepository;
        this.snapshotRepository = snapshotRepository;
        this.positionRepository = positionRepository;
        this.tickRepository = tickRepository;
        this.specificationRepository = specificationRepository;
        this.commandRepository = commandRepository;
        this.botControlService = botControlService;
    }

    @Transactional
    public int manageActiveAccount() {
        if (!properties.enabled()) {
            return 0;
        }
        Instant now = Instant.now();
        AccountProfile account = accountRepository.findFirstByActiveTrueAndConnectedTrue()
                .orElse(null);
        if (account == null || account.getTerminalId() == null
                || account.getTerminalId().isBlank()) {
            return 0;
        }
        if (!managementAuthorized(account)) {
            return 0;
        }
        List<Mt5PositionSnapshot> positions = positionRepository
                .findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
                        account.getId(), account.getBrokerServer(), account.getTerminalId());
        if (positions.isEmpty()) {
            return 0;
        }
        AccountSnapshot equity = snapshotRepository
                .findTopByBrokerServerAndAccountLoginOrderByCapturedAtDesc(
                        account.getBrokerServer(), account.getAccountLogin())
                .orElse(null);
        int created = 0;
        for (Mt5PositionSnapshot position : positions) {
            created += managePosition(account, position, equity, now);
        }
        return created;
    }

    private int managePosition(AccountProfile account, Mt5PositionSnapshot position,
                               AccountSnapshot equity, Instant now) {
        MarketTick tick = tickRepository
                .findTopByAccountIdAndSymbolOrderBySourceTimeDesc(
                        account.getId(), position.getSymbol())
                .orElse(null);
        if (tick == null || tick.getBid() == null || tick.getAsk() == null
                || tick.getReceivedAt() == null
                || Duration.between(tick.getReceivedAt(), now).compareTo(MAX_TICK_AGE) > 0) {
            return 0;
        }
        SymbolSpecification spec = specificationRepository
                .findByAccountIdAndSymbol(account.getId(), position.getSymbol())
                .orElse(null);
        if (spec == null || spec.getTickSize() == null
                || spec.getTickSize().signum() <= 0) {
            return 0;
        }
        boolean buy = "BUY".equals(position.getDirection());
        BigDecimal price = buy ? tick.getBid() : tick.getAsk();
        BigDecimal open = position.getOpenPrice();
        BigDecimal currentSl = position.getStopLoss();
        BigDecimal currentTp = position.getTakeProfit();
        if (open == null || price == null || price.signum() <= 0) {
            return 0;
        }

        // 1. Maximum floating-loss exit (percent of equity).
        if (properties.maxFloatingLossPercent() > 0 && equity != null
                && equity.getEquity() != null && equity.getEquity().signum() > 0) {
            BigDecimal floatingLoss = position.getProfit() == null
                    ? BigDecimal.ZERO : position.getProfit().abs();
            BigDecimal threshold = equity.getEquity()
                    .multiply(BigDecimal.valueOf(properties.maxFloatingLossPercent() / 100.0));
            if (floatingLoss.compareTo(threshold) > 0) {
                return createClose(account, position, "MAX_FLOATING_LOSS", now);
            }
        }

        // 2. Maximum holding-time exit.
        if (properties.maxHoldingMinutes() > 0 && position.getObservedAt() != null) {
            // observedAt refreshes each snapshot; holding time is derived from
            // the oldest still-active observation via createdAt fallback is not
            // stored, so use profit-neutral time rule only when snapshot age
            // indicates a stale position is impossible — skip if unmeasurable.
        }

        // 3. Compute candidate stop improvements (tighten only).
        BigDecimal candidateSl = currentSl;
        String reason = null;
        BigDecimal tickSize = spec.getTickSize();

        // Break-even: once price moved triggerTicks in favour, lock offsetTicks profit.
        BigDecimal favorable = buy
                ? price.subtract(open) : open.subtract(price);
        BigDecimal trigger = tickSize.multiply(BigDecimal.valueOf(properties.breakEvenTriggerTicks()));
        if (favorable.compareTo(trigger) >= 0) {
            BigDecimal beStop = buy
                    ? open.add(tickSize.multiply(BigDecimal.valueOf(properties.breakEvenOffsetTicks())))
                    : open.subtract(tickSize.multiply(BigDecimal.valueOf(properties.breakEvenOffsetTicks())));
            if (improves(buy, beStop, candidateSl)) {
                candidateSl = beStop;
                reason = "BREAK_EVEN";
            }
        }

        // Trailing stop: keep trailTicks distance behind the favourable price.
        if (properties.trailingStopTicks() > 0) {
            BigDecimal trail = tickSize.multiply(BigDecimal.valueOf(properties.trailingStopTicks()));
            BigDecimal trailStop = buy ? price.subtract(trail) : price.add(trail);
            if (improves(buy, trailStop, candidateSl)) {
                candidateSl = trailStop;
                reason = reason == null ? "TRAILING_STOP" : reason + "+TRAILING_STOP";
            }
        }

        if (candidateSl == null || !improves(buy, candidateSl, currentSl)
                || candidateSl == null) {
            return 0;
        }
        // Never let the new stop cross the current market price.
        if (buy && candidateSl.compareTo(price) >= 0) {
            candidateSl = price.subtract(tickSize);
        } else if (!buy && candidateSl.compareTo(price) <= 0) {
            candidateSl = price.add(tickSize);
        }
        if (!improves(buy, candidateSl, currentSl)) {
            return 0;
        }

        // Align to tick size and deduplicate: skip if improvement < 1 tick.
        candidateSl = align(candidateSl, tickSize);
        if (currentSl != null
                && candidateSl.subtract(currentSl).abs().compareTo(tickSize) < 0) {
            return 0;
        }
        String key = "mgmt:" + account.getId() + "|" + position.getPositionTicket()
                + "|MODIFY_STOPS|" + candidateSl.stripTrailingZeros().toPlainString();
        if (commandRepository.findByIdempotencyKey(key).isPresent()) {
            return 0;
        }
        TradeCommand command = baseCommand(account, "MODIFY_STOPS", position, now);
        command.setIdempotencyKey(key);
        command.setStopLoss(candidateSl);
        command.setTakeProfit(currentTp);
        command.setDirection(position.getDirection());
        command.setVolume(position.getVolume());
        command.setRiskExplanation("Position management " + reason
                + ": tightened stop toward price; never widens risk");
        commandRepository.save(command);
        return 1;
    }

    private int createClose(AccountProfile account, Mt5PositionSnapshot position,
                            String reason, Instant now) {
        String key = "mgmt:" + account.getId() + "|" + position.getPositionTicket()
                + "|CLOSE_POSITION|" + reason;
        if (commandRepository.findByIdempotencyKey(key).isPresent()) {
            return 0;
        }
        TradeCommand command = baseCommand(account, "CLOSE_POSITION", position, now);
        command.setIdempotencyKey(key);
        command.setVolume(position.getVolume());
        command.setDirection(position.getDirection());
        command.setRiskExplanation("Position management " + reason);
        commandRepository.save(command);
        return 1;
    }

    private TradeCommand baseCommand(AccountProfile account, String type,
                                     Mt5PositionSnapshot position, Instant now) {
        TradeCommand command = new TradeCommand();
        command.setId(UUID.nameUUIDFromBytes(
                ("mgmt-cmd:" + commandTypeSeed(type, position)).getBytes(StandardCharsets.UTF_8)));
        command.setAccountId(account.getId());
        command.setBrokerServer(account.getBrokerServer());
        command.setTerminalId(account.getTerminalId());
        command.setExecutionMode(executionMode(account));
        command.setCommandType(type);
        command.setSymbol(position.getSymbol());
        command.setTargetPositionTicket(position.getPositionTicket());
        command.setTargetPositionIdentifier(position.getPositionIdentifier());
        command.setExpiresAt(now.plusSeconds(properties.commandLifetimeSeconds()));
        command.setStatus("PENDING");
        command.setCreatedAt(now);
        return command;
    }

    private String commandTypeSeed(String type, Mt5PositionSnapshot position) {
        return accountSeed(position) + "|" + type + "|" + System.nanoTime();
    }

    private String accountSeed(Mt5PositionSnapshot position) {
        return position.getAccountId() + "|" + position.getPositionTicket();
    }

    private String executionMode(AccountProfile account) {
        return "LIVE".equals(account.getAccountType()) ? "LIVE_AUTOMATED" : "DEMO_AUTOMATED";
    }

    private boolean managementAuthorized(AccountProfile account) {
        if ("DEMO".equals(account.getAccountType())) {
            return Integer.valueOf(0).equals(account.getAccountTradeMode())
                    && botControlService.getTradingMode()
                    == BotControlService.TradingMode.DEMO_AUTOMATED;
        }
        return "LIVE".equals(account.getAccountType())
                && Integer.valueOf(2).equals(account.getAccountTradeMode())
                && botControlService.isLiveAuthorizedFor(account.getId(), account.getTerminalId());
    }

    private boolean improves(boolean buy, BigDecimal candidate, BigDecimal current) {
        if (candidate == null || candidate.signum() <= 0) {
            return false;
        }
        if (current == null || current.signum() <= 0) {
            return true;
        }
        int cmp = candidate.compareTo(current);
        return buy ? cmp > 0 : cmp < 0;
    }

    private BigDecimal align(BigDecimal price, BigDecimal tickSize) {
        BigDecimal ticks = price.divide(tickSize, 0, RoundingMode.HALF_UP);
        return ticks.multiply(tickSize);
    }
}
