package com.forexbot.service;

import com.forexbot.dto.Mt5ExecutionCommandResponse;
import com.forexbot.dto.Mt5ExecutionResultRequest;
import com.forexbot.dto.Mt5ExecutionReconciliationResponse;
import com.forexbot.dto.Mt5ExecutionStateResponse;
import com.forexbot.dto.Mt5PositionSnapshotItem;
import com.forexbot.dto.Mt5PositionSnapshotRequest;
import com.forexbot.dto.Mt5PositionSnapshotResponse;
import com.forexbot.dto.Mt5PositionView;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.Mt5ExecutionReport;
import com.forexbot.entity.Mt5ExecutionAuditEvent;
import com.forexbot.entity.Mt5PositionSnapshot;
import com.forexbot.entity.TradeCommand;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.Mt5ExecutionReportRepository;
import com.forexbot.repository.Mt5ExecutionAuditRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.TradeCommandRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class Mt5ExecutionBridgeService {
    private static final Duration MAX_HEARTBEAT_AGE = Duration.ofSeconds(30);
    private static final Duration UNCERTAIN_AFTER = Duration.ofSeconds(30);
    private static final Set<String> RESULT_STATUSES =
            Set.of("ACCEPTED", "PLACED", "FILLED", "PARTIALLY_FILLED", "REJECTED", "UNKNOWN");
    private static final Set<String> SUPPORTED_SYMBOLS =
            Set.of("EURUSD", "GBPUSD", "USDJPY", "USDCHF", "AUDUSD", "USDCAD",
                    "NZDUSD", "EURJPY", "GBPJPY", "EURGBP");

    private final AccountProfileRepository accountRepository;
    private final TradeCommandRepository commandRepository;
    private final Mt5ExecutionReportRepository reportRepository;
    private final Mt5ExecutionAuditRepository auditRepository;
    private final Mt5PositionSnapshotRepository positionRepository;
    private final BotControlService botControlService;

    public Mt5ExecutionBridgeService(
            AccountProfileRepository accountRepository,
            TradeCommandRepository commandRepository,
            Mt5ExecutionReportRepository reportRepository,
            Mt5ExecutionAuditRepository auditRepository,
            Mt5PositionSnapshotRepository positionRepository,
            BotControlService botControlService) {
        this.accountRepository = accountRepository;
        this.commandRepository = commandRepository;
        this.reportRepository = reportRepository;
        this.auditRepository = auditRepository;
        this.positionRepository = positionRepository;
        this.botControlService = botControlService;
    }

    @Transactional
    public Mt5PositionSnapshotResponse reportPositions(Mt5PositionSnapshotRequest request) {
        Instant observedAt = Instant.now();
        AccountProfile profile = accountRepository.findById(request.accountId())
                .filter(value -> isVerifiedTradingAccount(value, request.terminalId(), observedAt))
                .filter(value -> request.brokerServer().equals(value.getBrokerServer()))
                .filter(value -> request.accountId().equals(botControlService.getActiveAccountId()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Position snapshot requires the active, fresh, verified trading account"));
        profile.setLastPositionSnapshotAt(observedAt);
        accountRepository.save(profile);

        Set<Long> reportedTickets = new HashSet<>();
        for (Mt5PositionSnapshotItem item : request.positions()) {
            if (!reportedTickets.add(item.positionTicket())) {
                throw new IllegalArgumentException("Position snapshot contains a duplicate position ticket");
            }
        }

        positionRepository.deactivateForTerminal(
                profile.getId(), request.brokerServer(), request.terminalId());

        for (Mt5PositionSnapshotItem item : request.positions()) {
            Mt5PositionSnapshot snapshot = positionRepository
                    .findByAccountIdAndBrokerServerAndTerminalIdAndPositionTicket(
                            profile.getId(), request.brokerServer(), request.terminalId(),
                            item.positionTicket())
                    .orElseGet(Mt5PositionSnapshot::new);
            snapshot.setId(snapshot.getId() == null ? UUID.randomUUID() : snapshot.getId());
            snapshot.setAccountId(profile.getId());
            snapshot.setBrokerServer(request.brokerServer());
            snapshot.setTerminalId(request.terminalId());
            snapshot.setPositionTicket(item.positionTicket());
            snapshot.setPositionIdentifier(item.positionIdentifier());
            snapshot.setSymbol(item.symbol());
            snapshot.setDirection(item.direction());
            snapshot.setVolume(item.volume());
            snapshot.setOpenPrice(item.openPrice());
            snapshot.setStopLoss(item.stopLoss());
            snapshot.setTakeProfit(item.takeProfit());
            snapshot.setProfit(item.profit());
            snapshot.setSwap(item.swap());
            snapshot.setActive(true);
            snapshot.setObservedAt(observedAt);
            positionRepository.save(snapshot);
        }

        return new Mt5PositionSnapshotResponse(request.positions().size(), observedAt);
    }

    @Transactional(readOnly = true)
    public List<Mt5PositionView> positions(
            String accountId, String brokerServer, String terminalId) {
        Instant now = Instant.now();
        AccountProfile profile = accountRepository.findById(accountId)
                .filter(value -> isVerifiedTradingAccount(value, terminalId, now))
                .filter(value -> brokerServer.equals(value.getBrokerServer()))
                .filter(value -> accountId.equals(botControlService.getActiveAccountId()))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Position query requires the active, fresh, verified trading account"));
        return positionRepository
                .findByAccountIdAndBrokerServerAndTerminalIdAndActiveTrueOrderByPositionTicketAsc(
                        profile.getId(), brokerServer, terminalId)
                .stream()
                .map(position -> new Mt5PositionView(
                        position.getPositionTicket(),
                        position.getPositionIdentifier(),
                        position.getSymbol(),
                        position.getDirection(),
                        position.getVolume(),
                        position.getOpenPrice(),
                        position.getStopLoss(),
                        position.getTakeProfit(),
                        position.getProfit(),
                        position.getSwap(),
                        position.getObservedAt()))
                .toList();
    }

    @Transactional
    public Mt5ExecutionStateResponse state(String accountId, String brokerServer, String terminalId) {
        Instant now = Instant.now();
        Optional<AccountProfile> profile = accountRepository.findById(accountId);
        profile.filter(value -> accountId.equals(botControlService.getActiveAccountId()))
                .filter(value -> brokerServer.equals(value.getBrokerServer())
                        && terminalId.equals(value.getTerminalId()))
                .filter(value -> !isVerifiedTradingAccount(value, terminalId, now))
                .ifPresent(value -> {
                    botControlService.deauthorizeActiveAccount(accountId);
                    commandRepository.cancelForAccount(accountId);
                });
        boolean verifiedAccount = profile.filter(value -> isVerifiedTradingAccount(value, terminalId, now))
                .filter(value -> brokerServer.equals(value.getBrokerServer())).isPresent()
                && accountId.equals(botControlService.getActiveAccountId());
        BotControlService.TradingMode mode = botControlService.getTradingMode();
        BotControlService.BotStatus status = botControlService.getStatus();
        boolean accountModeMatches = accountModeMatches(profile.orElse(null), mode, status);
        boolean verifiedDemo = profile.filter(value ->
                        "DEMO".equals(value.getAccountType())
                                && isVerifiedTradingAccount(value, terminalId, now))
                .filter(value -> brokerServer.equals(value.getBrokerServer())).isPresent()
                && accountId.equals(botControlService.getActiveAccountId());
        boolean verifiedLive = profile.filter(value ->
                        "LIVE".equals(value.getAccountType())
                                && isVerifiedTradingAccount(value, terminalId, now))
                .filter(value -> brokerServer.equals(value.getBrokerServer())).isPresent()
                && accountId.equals(botControlService.getActiveAccountId());
        boolean liveAuthorized = verifiedLive
                && botControlService.isLiveAuthorizedFor(accountId, terminalId);
        boolean allowEntries = (verifiedDemo && mode == BotControlService.TradingMode.DEMO_AUTOMATED
                || liveAuthorized && mode == BotControlService.TradingMode.LIVE_AUTOMATED)
                && status == BotControlService.BotStatus.RUNNING
                && accountModeMatches;
        boolean allowManagement = verifiedAccount && accountModeMatches
                && status != BotControlService.BotStatus.STOPPED;

        return new Mt5ExecutionStateResponse(
                accountId,
                brokerServer,
                terminalId,
                mode.name(),
                status.name(),
                verifiedDemo,
                verifiedLive,
                liveAuthorized,
                allowEntries,
                allowManagement,
                status == BotControlService.BotStatus.EMERGENCY_STOPPED,
                now
        );
    }

    @Transactional
    public Optional<Mt5ExecutionCommandResponse> claimNext(
            String accountId, String brokerServer, String terminalId) {
        Mt5ExecutionStateResponse state = state(accountId, brokerServer, terminalId);
        if (!(state.verifiedDemo() || state.verifiedLive()) || !state.allowPositionManagement()) {
            return Optional.empty();
        }

        int expired = commandRepository.expirePending(
                accountId, brokerServer, terminalId, Instant.now());
        if (expired > 0) {
            audit(null, "COMMANDS_EXPIRED", accountId, brokerServer, terminalId,
                    "EXPIRED", "Expired pending commands: " + expired);
        }
        TradeCommand command = commandRepository.lockNextForTerminal(
                        accountId,
                        brokerServer,
                        terminalId,
                        state.allowNewEntries(),
                        state.tradingMode(),
                        state.emergencyStopped(),
                        Instant.now())
                .orElse(null);
        if (command == null) {
            return Optional.empty();
        }
        validateCommand(command, state.tradingMode());
        command.setStatus("DISPATCHED");
        command.setClaimedAt(Instant.now());
        commandRepository.save(command);
        audit(command.getId(), "COMMAND_CLAIMED", accountId, brokerServer, terminalId,
                "DISPATCHED", "Claimed by the identity-bound MT5 terminal");
        return Optional.of(toResponse(command));
    }

    @Transactional
    public Mt5ExecutionReconciliationResponse reconcile(
            UUID commandId, String accountId, String brokerServer, String terminalId) {
        TradeCommand command = commandRepository.findByIdForUpdate(commandId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown execution command"));
        if (!command.getAccountId().equals(accountId)
                || !command.getBrokerServer().equals(brokerServer)
                || !command.getTerminalId().equals(terminalId)) {
            throw new IllegalArgumentException("Reconciliation identity does not match the command");
        }
        Instant now = Instant.now();
        Mt5ExecutionReport report = reportRepository.findById(commandId).orElse(null);
        Instant outcomeTime = report == null ? command.getClaimedAt() : report.getReportedAt();
        boolean pendingBrokerOutcome = report == null
                || Set.of("ACCEPTED", "PLACED").contains(report.getResultStatus());
        if (pendingBrokerOutcome && Set.of("DISPATCHED", "ACCEPTED", "PLACED")
                .contains(command.getStatus())
                && outcomeTime != null && !outcomeTime.plus(UNCERTAIN_AFTER).isAfter(now)) {
            command.setStatus("UNKNOWN");
            commandRepository.save(command);
            audit(commandId, "EXECUTION_UNCERTAIN", accountId, brokerServer, terminalId,
                    "UNKNOWN", "Broker outcome remains unresolved; command was not requeued");
        }
        return new Mt5ExecutionReconciliationResponse(
                commandId, command.getStatus(), command.getCommandType(),
                command.getSymbol(), command.getDirection(), command.getVolume(),
                report == null ? null : report.getResultStatus(),
                report, now);
    }

    @Transactional
    public Mt5ExecutionReport report(UUID commandId, Mt5ExecutionResultRequest request) {
        TradeCommand command = commandRepository.findByIdForUpdate(commandId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown execution command"));
        validateIdentity(command, request);

        Mt5ExecutionReport existing = reportRepository.findById(commandId).orElse(null);
        String resultStatus = request.resultStatus().toUpperCase(Locale.ROOT);
        validateResult(command, request, resultStatus);

        if (existing != null && matches(existing, request)) {
            return existing;
        }
        if (existing != null && !canAdvance(existing.getResultStatus(), resultStatus)) {
            throw new IllegalStateException("Conflicting or regressive execution result for command");
        }
        if (existing == null && !Set.of("DISPATCHED", "UNKNOWN").contains(command.getStatus())) {
            throw new IllegalStateException("Execution command was not dispatched to this terminal");
        }

        BigDecimal submittedVolume = BigDecimal.valueOf(request.submittedVolume());
        BigDecimal executedVolume = BigDecimal.valueOf(request.executedVolume());
        Mt5ExecutionReport report = existing == null ? new Mt5ExecutionReport() : existing;
        report.setCommandId(commandId);
        report.setAccountId(request.accountId());
        report.setBrokerServer(request.brokerServer());
        report.setTerminalId(request.terminalId());
        report.setResultStatus(resultStatus);
        report.setBrokerRetcode(request.brokerRetcode());
        report.setBrokerOrderId(request.brokerOrderId());
        report.setBrokerDealId(request.brokerDealId());
        report.setBrokerPositionId(request.brokerPositionId());
        report.setRequestedVolume(submittedVolume);
        report.setExecutedVolume(executedVolume);
        report.setExecutedPrice(BigDecimal.valueOf(request.executedPrice()));
        report.setBrokerComment(request.brokerComment());
        report.setReportedAt(Instant.now());
        command.setStatus(resultStatus);
        reportRepository.save(report);
        commandRepository.save(command);
        audit(commandId, existing == null ? "RESULT_REPORTED" : "RESULT_RECONCILED",
                request.accountId(), request.brokerServer(), request.terminalId(),
                resultStatus, "Broker result recorded");
        return report;
    }

    private void validateResult(
            TradeCommand command, Mt5ExecutionResultRequest request, String resultStatus) {
        if (!RESULT_STATUSES.contains(resultStatus)) {
            throw new IllegalArgumentException("Unsupported execution result status");
        }
        BigDecimal submittedVolume = BigDecimal.valueOf(request.submittedVolume());
        BigDecimal executedVolume = BigDecimal.valueOf(request.executedVolume());
        if (submittedVolume.compareTo(command.getVolume()) > 0) {
            throw new IllegalArgumentException("Submitted volume exceeds the backend-approved command volume");
        }
        if (executedVolume.compareTo(submittedVolume) > 0) {
            throw new IllegalArgumentException("Executed volume exceeds the broker-submitted volume");
        }
        if (request.brokerComment() != null && request.brokerComment().length() > 2000) {
            throw new IllegalArgumentException("Broker comment exceeds 2000 characters");
        }
        if (executedVolume.signum() > 0 && request.executedPrice() <= 0) {
            throw new IllegalArgumentException("A positive execution price is required for a fill");
        }
        if ("FILLED".equals(resultStatus)
                && !"MODIFY_STOPS".equals(command.getCommandType())
                && (submittedVolume.signum() <= 0
                || executedVolume.compareTo(submittedVolume) != 0)) {
            throw new IllegalArgumentException("FILLED result volume must match the submitted volume");
        }
        if ("PARTIALLY_FILLED".equals(resultStatus)
                && (executedVolume.signum() <= 0
                || submittedVolume.signum() <= 0
                || executedVolume.compareTo(submittedVolume) >= 0)) {
            throw new IllegalArgumentException("PARTIALLY_FILLED must report a positive partial fill");
        }
        if (Set.of("ACCEPTED", "PLACED", "REJECTED").contains(resultStatus)
                && executedVolume.signum() > 0) {
            throw new IllegalArgumentException(resultStatus + " result cannot report executed volume");
        }
    }

    private boolean canAdvance(String previous, String next) {
        if (previous.equals(next)) {
            return false;
        }
        if ("ACCEPTED".equals(previous)) {
            return Set.of("PLACED", "FILLED", "PARTIALLY_FILLED", "REJECTED", "UNKNOWN")
                    .contains(next);
        }
        if ("PLACED".equals(previous)) {
            return Set.of("FILLED", "PARTIALLY_FILLED", "REJECTED", "UNKNOWN").contains(next);
        }
        return "UNKNOWN".equals(previous)
                && Set.of("ACCEPTED", "PLACED", "FILLED", "PARTIALLY_FILLED", "REJECTED")
                .contains(next);
    }

    private boolean isVerifiedDemo(AccountProfile profile, String terminalId, Instant now) {
        return isVerifiedTradingAccount(profile, terminalId, now)
                && "DEMO".equals(profile.getAccountType())
                && Integer.valueOf(0).equals(profile.getAccountTradeMode());
    }

    private boolean isVerifiedTradingAccount(AccountProfile profile, String terminalId, Instant now) {
        Integer tradeMode = profile.getAccountTradeMode();
        Duration heartbeatAge = profile.getLastSeenAt() == null
                ? null : Duration.between(profile.getLastSeenAt(), now);
        return Boolean.TRUE.equals(profile.getActive())
                && Boolean.TRUE.equals(profile.getConnected())
                && Boolean.TRUE.equals(profile.getTradingAllowed())
                && Set.of("DEMO", "LIVE", "CONTEST").contains(profile.getAccountType())
                && tradeModeMatches(profile.getAccountType(), tradeMode)
                && terminalId != null && !terminalId.isBlank()
                && terminalId.equals(profile.getTerminalId())
                && heartbeatAge != null && !heartbeatAge.isNegative()
                && heartbeatAge.compareTo(MAX_HEARTBEAT_AGE) <= 0;
    }

    private boolean tradeModeMatches(String accountType, Integer tradeMode) {
        return switch (accountType) {
            case "DEMO" -> Integer.valueOf(0).equals(tradeMode);
            case "CONTEST" -> Integer.valueOf(1).equals(tradeMode);
            case "LIVE" -> Integer.valueOf(2).equals(tradeMode);
            default -> false;
        };
    }

    private boolean accountModeMatches(
            AccountProfile profile, BotControlService.TradingMode mode, BotControlService.BotStatus status) {
        if (profile == null) {
            return false;
        }
        if ("DEMO".equals(profile.getAccountType())) {
            return Integer.valueOf(0).equals(profile.getAccountTradeMode())
                    && mode == BotControlService.TradingMode.DEMO_AUTOMATED;
        }
        return "LIVE".equals(profile.getAccountType())
                && Integer.valueOf(2).equals(profile.getAccountTradeMode())
                && mode == BotControlService.TradingMode.LIVE_AUTOMATED
                && (botControlService.isLiveAuthorizedFor(profile.getId(), profile.getTerminalId())
                        || status == BotControlService.BotStatus.EMERGENCY_STOPPED);
    }

    private void validateCommand(TradeCommand command, String activeExecutionMode) {
        if (!Set.of("DEMO_AUTOMATED", "LIVE_AUTOMATED").contains(command.getExecutionMode())
                || !activeExecutionMode.equals(command.getExecutionMode())) {
            throw new IllegalStateException("Command execution mode does not match the authorized account mode");
        }
        if (!Instant.now().isBefore(command.getExpiresAt())) {
            throw new IllegalStateException("Execution command has expired");
        }
        if (command.getVolume() == null || command.getVolume().signum() <= 0
                || command.getSymbol() == null || !isSupportedSymbol(command.getSymbol())) {
            throw new IllegalStateException("Execution command contains invalid instrument sizing");
        }
        switch (command.getCommandType()) {
            case "OPEN_MARKET" -> {
                if (!Set.of("BUY", "SELL").contains(command.getDirection())
                        || command.getStopLoss() == null || command.getTakeProfit() == null
                        || command.getStopLoss().signum() <= 0 || command.getTakeProfit().signum() <= 0
                        || command.getReferencePrice() == null || command.getReferencePrice().signum() <= 0
                        || command.getMaxSlippageTicks() == null || command.getMaxSlippageTicks() <= 0
                        || command.getMaxSlippageTicks() > 100) {
                    throw new IllegalStateException("Entry command requires BUY/SELL and mandatory protective stops");
                }
            }
            case "MODIFY_STOPS", "CLOSE_POSITION" -> {
                if (command.getTargetPositionTicket() == null
                        || command.getTargetPositionTicket() <= 0
                        || command.getTargetPositionIdentifier() == null
                        || command.getTargetPositionIdentifier() <= 0) {
                    throw new IllegalStateException(
                            "Position-management command requires a ticket and stable position identifier");
                }
                if ("MODIFY_STOPS".equals(command.getCommandType())
                        && (command.getStopLoss() == null || command.getStopLoss().signum() <= 0)) {
                    throw new IllegalStateException("Stop modification requires a positive stop-loss");
                }
            }
            default -> throw new IllegalStateException("Unsupported execution command type");
        }
    }

    private void validateIdentity(TradeCommand command, Mt5ExecutionResultRequest request) {
        if (!command.getAccountId().equals(request.accountId())
                || !command.getBrokerServer().equals(request.brokerServer())
                || !command.getTerminalId().equals(request.terminalId())) {
            throw new IllegalArgumentException("Execution result identity does not match the command");
        }
    }

    private boolean matches(Mt5ExecutionReport existing, Mt5ExecutionResultRequest request) {
        return existing.getAccountId().equals(request.accountId())
                && existing.getBrokerServer().equals(request.brokerServer())
                && existing.getTerminalId().equals(request.terminalId())
                && existing.getResultStatus().equals(request.resultStatus().toUpperCase(Locale.ROOT))
                && existing.getBrokerRetcode() == request.brokerRetcode()
                && existing.getBrokerOrderId() == request.brokerOrderId()
                && existing.getBrokerDealId() == request.brokerDealId()
                && existing.getBrokerPositionId() == request.brokerPositionId()
                && existing.getRequestedVolume().compareTo(BigDecimal.valueOf(request.submittedVolume())) == 0
                && existing.getExecutedVolume().compareTo(BigDecimal.valueOf(request.executedVolume())) == 0
                && existing.getExecutedPrice().compareTo(BigDecimal.valueOf(request.executedPrice())) == 0
                && java.util.Objects.equals(existing.getBrokerComment(), request.brokerComment());
    }

    private Mt5ExecutionCommandResponse toResponse(TradeCommand command) {
        return new Mt5ExecutionCommandResponse(
                command.getId(),
                command.getCommandType(),
                command.getAccountId(),
                command.getBrokerServer(),
                command.getTerminalId(),
                command.getExecutionMode(),
                command.getSymbol(),
                command.getDirection(),
                command.getVolume(),
                command.getStopLoss(),
                command.getTakeProfit(),
                command.getTargetPositionTicket(),
                command.getTargetPositionIdentifier(),
                command.getReferencePrice(),
                command.getMaxSlippageTicks(),
                command.getExpiresAt().toEpochMilli()
        );
    }

    private void audit(
            UUID commandId, String eventType, String accountId, String brokerServer,
            String terminalId, String status, String details) {
        Mt5ExecutionAuditEvent event = new Mt5ExecutionAuditEvent();
        event.setId(UUID.randomUUID());
        event.setCommandId(commandId);
        event.setEventType(eventType);
        event.setAccountId(accountId);
        event.setBrokerServer(brokerServer);
        event.setTerminalId(terminalId);
        event.setCommandStatus(status);
        event.setDetails(details);
        event.setOccurredAt(Instant.now());
        auditRepository.save(event);
    }

    private boolean isSupportedSymbol(String symbol) {
        String normalized = symbol.toUpperCase(Locale.ROOT);
        String found = null;
        for (String supported : SUPPORTED_SYMBOLS) {
            int match = normalized.indexOf(supported);
            if (match >= 0) {
                if (normalized.indexOf(supported, match + 1) >= 0 || found != null) {
                    return false;
                }
                found = supported;
            }
        }
        return found != null;
    }
}
