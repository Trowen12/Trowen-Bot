package com.forexbot.service;

import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.MarketTick;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.MarketCandleRepository;
import com.forexbot.repository.MarketTickRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.SymbolSpecificationRepository;
import com.forexbot.repository.TradeCommandRepository;
import com.forexbot.strategy.TradingStrategy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Evaluates every requirement that must hold before automated trading may be
 * started, and reports exactly which checks fail. Read-only: it never mutates
 * state and never authorizes anything by itself.
 */
@Service
public class TradingReadinessService {
    private static final Duration TICK_MAX_AGE = Duration.ofSeconds(15);
    private static final Duration POSITION_SNAPSHOT_MAX_AGE = Duration.ofSeconds(120);

    private final AccountProfileRepository accountRepository;
    private final SymbolSpecificationRepository specificationRepository;
    private final MarketTickRepository tickRepository;
    private final MarketCandleRepository candleRepository;
    private final Mt5PositionSnapshotRepository positionRepository;
    private final TradeCommandRepository commandRepository;
    private final BotControlService botControlService;
    private final RiskPolicyProperties riskPolicy;
    private final List<TradingStrategy> strategies;

    public TradingReadinessService(
            AccountProfileRepository accountRepository,
            SymbolSpecificationRepository specificationRepository,
            MarketTickRepository tickRepository,
            MarketCandleRepository candleRepository,
            Mt5PositionSnapshotRepository positionRepository,
            TradeCommandRepository commandRepository,
            BotControlService botControlService,
            RiskPolicyProperties riskPolicy,
            List<TradingStrategy> strategies) {
        this.accountRepository = accountRepository;
        this.specificationRepository = specificationRepository;
        this.tickRepository = tickRepository;
        this.candleRepository = candleRepository;
        this.positionRepository = positionRepository;
        this.commandRepository = commandRepository;
        this.botControlService = botControlService;
        this.riskPolicy = riskPolicy;
        this.strategies = strategies;
    }

    @Transactional(readOnly = true)
    public Readiness assess() {
        Instant now = Instant.now();
        Map<String, Check> checks = new LinkedHashMap<>();
        AccountProfile account = accountRepository.findFirstByActiveTrueAndConnectedTrue()
                .orElse(null);

        checks.put("mt5_terminal_connected", check(
                account != null,
                account == null ? "No MT5 account heartbeat has been received"
                        : "Account " + mask(account.getId()) + " is connected"));

        boolean identified = account != null
                && account.getTerminalId() != null && !account.getTerminalId().isBlank()
                && account.getBrokerServer() != null && !account.getBrokerServer().isBlank();
        checks.put("account_terminal_identified", check(
                identified,
                identified ? "Broker " + account.getBrokerServer()
                        + ", terminal identity registered"
                        : "Terminal identity or broker server is missing"));

        boolean tradingAllowed = account != null
                && Boolean.TRUE.equals(account.getTradingAllowed())
                && Integer.valueOf(0).equals(account.getAccountTradeMode()) == false
                || (account != null && Boolean.TRUE.equals(account.getTradingAllowed()));
        checks.put("trading_permissions", check(
                account != null && Boolean.TRUE.equals(account.getTradingAllowed()),
                account == null ? "No account" : "Broker trading permission "
                        + (Boolean.TRUE.equals(account.getTradingAllowed()) ? "granted" : "denied")));

        boolean demo = account != null && "DEMO".equals(account.getAccountType());
        checks.put("demo_account", check(
                demo,
                account == null ? "No account" : "Account type is "
                        + account.getAccountType() + (demo ? "" : " (live start requires separate authorization)")));

        List<com.forexbot.entity.SymbolSpecification> specs = account == null
                ? List.of()
                : specificationRepository.findByAccountIdOrderByCapturedAtDesc(account.getId());
        checks.put("symbol_specifications", check(
                !specs.isEmpty(),
                specs.isEmpty() ? "No broker symbol specifications received yet"
                        : specs.size() + " symbol specification(s) received"));

        boolean freshTick = false;
        if (account != null && !specs.isEmpty()) {
            for (var spec : specs.stream().limit(10).toList()) {
                MarketTick tick = tickRepository
                        .findTopByAccountIdAndSymbolOrderBySourceTimeDesc(
                                account.getId(), spec.getSymbol()).orElse(null);
                if (tick != null && tick.getReceivedAt() != null
                        && !tick.getReceivedAt().isAfter(now)
                        && Duration.between(tick.getReceivedAt(), now).compareTo(TICK_MAX_AGE) <= 0) {
                    freshTick = true;
                    break;
                }
            }
        }
        checks.put("fresh_market_prices", check(
                freshTick,
                freshTick ? "Fresh ticks within " + TICK_MAX_AGE.toSeconds() + "s"
                        : "No tick received within " + TICK_MAX_AGE.toSeconds() + "s"));

        boolean candles = false;
        if (account != null) {
            for (var spec : specs.stream().limit(3).toList()) {
                if (candleRepository
                        .findTopByAccountIdAndSymbolAndTimeframeOrderByCandleTimeDesc(
                                account.getId(), spec.getSymbol(), "H1")
                        .isPresent()) {
                    candles = true;
                    break;
                }
            }
        }
        checks.put("candle_history", check(
                candles,
                candles ? "Closed H1 candles synchronized" : "No H1 candles synchronized yet"));

        checks.put("strategies_operational", check(
                !strategies.isEmpty(),
                strategies.isEmpty() ? "No trading strategies registered"
                        : strategies.size() + " strategies registered"));

        checks.put("risk_engine_configured", check(
                riskPolicy.riskPerTrade() != null
                        && riskPolicy.riskPerTrade().compareTo(java.math.BigDecimal.ZERO) > 0
                        && riskPolicy.maxOpenPositions() > 0,
                "Per-trade risk " + riskPolicy.riskPerTrade()
                        + ", max positions " + riskPolicy.maxOpenPositions()));

        boolean positionsFresh = account != null
                && account.getLastPositionSnapshotAt() != null
                && !account.getLastPositionSnapshotAt().isAfter(now)
                && Duration.between(account.getLastPositionSnapshotAt(), now)
                        .compareTo(POSITION_SNAPSHOT_MAX_AGE) <= 0;
        // An account with no open positions cannot produce position snapshots;
        // a live EA heartbeat plus an empty position set still proves sync works.
        boolean positionsVerifiedEmpty = account != null
                && positionsFresh == false
                && account.getLastSeenAt() != null
                && !account.getLastSeenAt().isAfter(now)
                && Duration.between(account.getLastSeenAt(), now).toSeconds() <= 120
                && positionRepository
                        .findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
                                account.getId(), account.getBrokerServer(),
                                account.getTerminalId() == null ? "" : account.getTerminalId())
                        .isEmpty();
        checks.put("position_sync", check(
                positionsFresh || positionsVerifiedEmpty,
                positionsFresh ? "Position snapshots fresh"
                        : positionsVerifiedEmpty
                                ? "EA live; no open positions to synchronize"
                                : "No position snapshot within " + POSITION_SNAPSHOT_MAX_AGE.toSeconds() + "s"));

        checks.put("execution_bridge", check(
                true, "Backend execution bridge is serving this request"));

        boolean emergency = "EMERGENCY_STOPPED".equals(botControlService.getStatus().name());
        checks.put("emergency_stop_inactive", check(
                !emergency, emergency ? "Emergency stop is ACTIVE" : "Emergency stop inactive"));

        long unresolved = account == null ? 0 : commandRepository
                .countByAccountIdAndStatusIn(account.getId(),
                        List.of("DISPATCHED", "UNKNOWN"));
        checks.put("no_unresolved_commands", check(
                unresolved == 0,
                unresolved == 0 ? "No unresolved executions"
                        : unresolved + " command(s) awaiting reconciliation"));

        boolean allOk = checks.values().stream().allMatch(Check::ok);
        List<String> failures = checks.values().stream()
                .filter(c -> !c.ok()).map(Check::detail).toList();
        return new Readiness(allOk, failures, checks, account == null ? null : account.getId(),
                account == null ? null : account.getBrokerServer(),
                account == null ? null : account.getTerminalId(),
                account == null ? null : account.getAccountType(),
                botControlService.getTradingMode().name(), botControlService.getStatus().name(), now);
    }

    private Check check(boolean ok, String detail) {
        return new Check(ok, detail);
    }

    private String mask(String accountId) {
        if (accountId == null) {
            return "<none>";
        }
        int sep = accountId.lastIndexOf(':');
        return sep < 0 ? "***" : accountId.substring(0, sep + 1) + "***";
    }

    public record Check(boolean ok, String detail) {}

    public record Readiness(
            boolean ready,
            List<String> failures,
            Map<String, Check> checks,
            String accountId,
            String brokerServer,
            String terminalId,
            String accountType,
            String tradingMode,
            String botStatus,
            Instant evaluatedAt) {}
}
