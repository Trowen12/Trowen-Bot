package com.forexbot.service;

import com.forexbot.dto.Mt5ExecutionResultRequest;
import com.forexbot.dto.Mt5PositionSnapshotItem;
import com.forexbot.dto.Mt5PositionSnapshotRequest;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.Mt5ExecutionReport;
import com.forexbot.entity.Mt5PositionSnapshot;
import com.forexbot.entity.TradeCommand;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.Mt5ExecutionReportRepository;
import com.forexbot.repository.Mt5ExecutionAuditRepository;
import com.forexbot.repository.Mt5PositionSnapshotRepository;
import com.forexbot.repository.TradeCommandRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class Mt5ExecutionBridgeServiceTest {
    private final AccountProfileRepository accountRepository = mock(AccountProfileRepository.class);
    private final TradeCommandRepository commandRepository = mock(TradeCommandRepository.class);
    private final Mt5ExecutionReportRepository reportRepository = mock(Mt5ExecutionReportRepository.class);
    private final Mt5ExecutionAuditRepository auditRepository = mock(Mt5ExecutionAuditRepository.class);
    private final Mt5PositionSnapshotRepository positionRepository =
            mock(Mt5PositionSnapshotRepository.class);
    private final BotControlService botControlService = new BotControlService();
    private final Mt5ExecutionBridgeService service = new Mt5ExecutionBridgeService(
            accountRepository, commandRepository, reportRepository, auditRepository,
            positionRepository, botControlService);

    @Test
    void stateDoesNotEnableCommandsForUnverifiedAccount() {
        when(accountRepository.findById("broker:123")).thenReturn(Optional.empty());

        var state = service.state("broker:123", "broker", "terminal-1");

        assertFalse(state.verifiedDemo());
        assertFalse(state.allowNewEntries());
        assertFalse(state.allowPositionManagement());
    }

    @Test
    void stateRejectsAValidDemoIdentityWithTheWrongBrokerServer() {
        AccountProfile demo = demoAccount();
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        botControlService.authorizeDemo("broker:123");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(demo));

        var state = service.state("broker:123", "different-server", "terminal-1");

        assertFalse(state.verifiedDemo());
        assertFalse(state.allowNewEntries());
        assertFalse(state.allowPositionManagement());
    }

    @Test
    void contestAccountIsNotVerifiedAsDemo() {
        AccountProfile contest = new AccountProfile();
        contest.setId("broker:123");
        contest.setActive(true);
        contest.setConnected(true);
        contest.setTradingAllowed(true);
        contest.setAccountType("CONTEST");
        contest.setAccountTradeMode(1);
        contest.setTerminalId("terminal-1");
        contest.setLastSeenAt(Instant.now());
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        botControlService.authorizeDemo("broker:123");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(contest));

        var state = service.state("broker:123", "broker", "terminal-1");

        assertFalse(state.verifiedDemo());
        assertFalse(state.allowNewEntries());
        assertFalse(state.allowPositionManagement());
    }

    @Test
    void liveAccountIsVerifiedButCannotExecuteWithoutExplicitLiveAuthorization() {
        AccountProfile live = demoAccount();
        live.setAccountType("LIVE");
        live.setAccountTradeMode(2);
        botControlService.setActiveIdentity("broker:123", "terminal-1", "LIVE");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(live));

        var state = service.state("broker:123", "broker", "terminal-1");

        assertFalse(state.verifiedDemo());
        assertTrue(state.verifiedLive());
        assertFalse(state.liveAuthorized());
        assertFalse(state.allowNewEntries());
        assertFalse(state.allowPositionManagement());
    }

    @Test
    void liveExecutionRequiresTheExplicitlyAuthorizedAccountAndTerminal() {
        AccountProfile live = demoAccount();
        live.setAccountType("LIVE");
        live.setAccountTradeMode(2);
        botControlService.setActiveIdentity("broker:123", "terminal-1", "LIVE");
        botControlService.authorizeLive("broker:123", "terminal-1",
                "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE");
        botControlService.start();
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(live));

        var state = service.state("broker:123", "broker", "terminal-1");

        assertTrue(state.verifiedLive());
        assertTrue(state.liveAuthorized());
        assertTrue(state.allowNewEntries());
        assertTrue(state.allowPositionManagement());
        assertEquals("LIVE_AUTOMATED", state.tradingMode());
    }

    @Test
    void claimsOnlyAnIdentityBoundLiveCommandInLiveMode() {
        AccountProfile live = demoAccount();
        live.setAccountType("LIVE");
        live.setAccountTradeMode(2);
        botControlService.setActiveIdentity("broker:123", "terminal-1", "LIVE");
        botControlService.authorizeLive("broker:123", "terminal-1",
                "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE");
        botControlService.start();
        TradeCommand liveCommand = command(UUID.randomUUID());
        liveCommand.setExecutionMode("LIVE_AUTOMATED");
        liveCommand.setStatus("PENDING");
        liveCommand.setReferencePrice(new BigDecimal("1.10"));
        liveCommand.setMaxSlippageTicks(3);
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(live));
        when(commandRepository.expirePending(any(), any(), any(), any())).thenReturn(0);
        when(commandRepository.lockNextForTerminal(
                eq("broker:123"), eq("broker"), eq("terminal-1"),
                eq(true), eq("LIVE_AUTOMATED"), eq(false), any()))
                .thenReturn(Optional.of(liveCommand));
        when(commandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(auditRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var claimed = service.claimNext("broker:123", "broker", "terminal-1");

        assertTrue(claimed.isPresent());
        assertEquals("LIVE_AUTOMATED", claimed.get().executionMode());
        assertEquals("DISPATCHED", liveCommand.getStatus());
        verify(commandRepository).lockNextForTerminal(
                eq("broker:123"), eq("broker"), eq("terminal-1"),
                eq(true), eq("LIVE_AUTOMATED"), eq(false), any());
    }

    @Test
    void liveEmergencyStateAllowsManagementButNeverEntries() {
        AccountProfile live = demoAccount();
        live.setAccountType("LIVE");
        live.setAccountTradeMode(2);
        botControlService.setActiveIdentity("broker:123", "terminal-1", "LIVE");
        botControlService.authorizeLive("broker:123", "terminal-1",
                "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE");
        botControlService.start();
        botControlService.emergencyStop();
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(live));

        var state = service.state("broker:123", "broker", "terminal-1");

        assertFalse(state.liveAuthorized());
        assertFalse(state.allowNewEntries());
        assertTrue(state.allowPositionManagement());
        assertTrue(state.emergencyStopped());
    }

    @Test
    void staleActiveHeartbeatRevokesAuthorizationAndCancelsUnclaimedCommands() {
        AccountProfile demo = demoAccount();
        demo.setLastSeenAt(Instant.now().minusSeconds(45));
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        botControlService.authorizeDemo("broker:123");
        botControlService.start();
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(demo));

        var state = service.state("broker:123", "broker", "terminal-1");

        assertFalse(state.allowNewEntries());
        assertFalse(state.allowPositionManagement());
        assertEquals(BotControlService.TradingMode.MONITOR_ONLY, botControlService.getTradingMode());
        assertEquals(BotControlService.BotStatus.STOPPED, botControlService.getStatus());
        verify(commandRepository).cancelForAccount("broker:123");
    }

    @Test
    void demoLabelWithNonDemoTradeModeIsNotVerifiedForExecution() {
        AccountProfile inconsistent = demoAccount();
        inconsistent.setAccountTradeMode(2);
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        botControlService.authorizeDemo("broker:123");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(inconsistent));

        var state = service.state("broker:123", "broker", "terminal-1");

        assertFalse(state.verifiedDemo());
        assertFalse(state.allowNewEntries());
        assertFalse(state.allowPositionManagement());
    }

    @Test
    void emergencyStopDisablesEntriesButKeepsPositionManagementAvailable() {
        AccountProfile demo = demoAccount();
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        botControlService.authorizeDemo("broker:123");
        botControlService.start();
        botControlService.emergencyStop();
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(demo));

        var state = service.state("broker:123", "broker", "terminal-1");

        assertFalse(state.allowNewEntries());
        assertTrue(state.allowPositionManagement());
        assertTrue(state.emergencyStopped());
    }

    @Test
    void upsertsActiveDemoPositionsAndDeactivatesPositionsMissingFromSnapshot() {
        AccountProfile demo = demoAccount();
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(demo));
        when(positionRepository.findByAccountIdAndBrokerServerAndTerminalIdAndPositionTicket(
                "broker:123", "broker", "terminal-1", 812345L)).thenReturn(Optional.empty());
        when(positionRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        Mt5PositionSnapshotItem item = new Mt5PositionSnapshotItem(
                812345L, 991234L, "EURUSD.a", "BUY",
                new BigDecimal("0.1"), new BigDecimal("1.10125"),
                new BigDecimal("1.09"), new BigDecimal("1.12"),
                new BigDecimal("12.34"), new BigDecimal("0.25"));

        var response = service.reportPositions(new Mt5PositionSnapshotRequest(
                "broker:123", "broker", "terminal-1", List.of(item)));

        assertEquals(1, response.acceptedPositions());
        verify(positionRepository).deactivateForTerminal("broker:123", "broker", "terminal-1");
        verify(positionRepository).save(argThat(snapshot ->
                snapshot.getPositionTicket() == 812345L
                        && snapshot.getPositionIdentifier() == 991234L
                        && snapshot.isActive()
                        && snapshot.getObservedAt() != null));
    }

    @Test
    void rejectsPositionSnapshotsFromAnUnverifiedAccount() {
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");

        assertThrows(IllegalArgumentException.class, () -> service.reportPositions(
                new Mt5PositionSnapshotRequest("broker:123", "broker", "terminal-1", List.of())));

        verifyNoInteractions(positionRepository);
    }

    @Test
    void recordsActualBrokerIdsAndRejectsFillAboveApprovedVolume() {
        UUID commandId = UUID.randomUUID();
        TradeCommand command = command(commandId);
        when(commandRepository.findByIdForUpdate(commandId)).thenReturn(Optional.of(command));
        when(reportRepository.findById(commandId)).thenReturn(Optional.empty());
        when(reportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(commandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Mt5ExecutionReport saved = service.report(commandId, result("FILLED", 0.1));

        assertEquals(812345L, saved.getBrokerOrderId());
        assertEquals(991234L, saved.getBrokerDealId());
        assertEquals(812345L, saved.getBrokerPositionId());
        assertEquals(new BigDecimal("0.1"), saved.getExecutedVolume());
        assertEquals("FILLED", command.getStatus());

        UUID overfillCommandId = UUID.randomUUID();
        when(commandRepository.findByIdForUpdate(overfillCommandId))
                .thenReturn(Optional.of(command(overfillCommandId)));
        when(reportRepository.findById(overfillCommandId)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () ->
                service.report(overfillCommandId, result("FILLED", 0.2)));
    }

    @Test
    void ignoresDuplicateClaimWhenAccountIsNotVerifiedDemo() {
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        botControlService.authorizeDemo("broker:123");
        botControlService.start();
        when(accountRepository.findById("broker:123")).thenReturn(Optional.empty());

        assertTrue(service.claimNext("broker:123", "broker", "terminal-1").isEmpty());
        verifyNoInteractions(commandRepository);
    }

    @Test
    void marksAStaleDispatchedCommandUnknownWithoutRequeueingIt() {
        UUID commandId = UUID.randomUUID();
        TradeCommand command = command(commandId);
        command.setClaimedAt(Instant.now().minusSeconds(60));
        when(commandRepository.findByIdForUpdate(commandId)).thenReturn(Optional.of(command));
        when(reportRepository.findById(commandId)).thenReturn(Optional.empty());
        when(commandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(auditRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        var reconciliation = service.reconcile(
                commandId, "broker:123", "broker", "terminal-1");

        assertEquals("UNKNOWN", reconciliation.commandStatus());
        assertNull(reconciliation.result());
        assertEquals("UNKNOWN", command.getStatus());
        verify(commandRepository, never()).lockNextForTerminal(
                any(), any(), any(), anyBoolean(), any(), anyBoolean(), any());
        verify(auditRepository).save(argThat(event ->
                "EXECUTION_UNCERTAIN".equals(event.getEventType())
                        && event.getCommandId().equals(commandId)));
    }

    @Test
    void expiresPendingCommandsBeforeClaimingNewWork() {
        AccountProfile demo = demoAccount();
        botControlService.setActiveIdentity("broker:123", "terminal-1", "DEMO");
        botControlService.authorizeDemo("broker:123");
        botControlService.start();
        when(accountRepository.findById("broker:123")).thenReturn(Optional.of(demo));
        when(commandRepository.expirePending(any(), any(), any(), any())).thenReturn(1);
        when(commandRepository.lockNextForTerminal(
                any(), any(), any(), anyBoolean(), any(), anyBoolean(), any())).thenReturn(Optional.empty());
        when(auditRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        assertTrue(service.claimNext("broker:123", "broker", "terminal-1").isEmpty());

        verify(commandRepository).expirePending(any(), any(), any(), any());
        verify(auditRepository).save(argThat(event ->
                "COMMANDS_EXPIRED".equals(event.getEventType())
                        && "EXPIRED".equals(event.getCommandStatus())));
    }

    @Test
    void unknownOutcomeCanBeReconciledToFillAndDuplicateReportIsIdempotent() {
        UUID commandId = UUID.randomUUID();
        TradeCommand command = command(commandId);
        AtomicReference<Mt5ExecutionReport> stored = new AtomicReference<>();
        when(commandRepository.findByIdForUpdate(commandId)).thenReturn(Optional.of(command));
        when(reportRepository.findById(commandId)).thenAnswer(invocation ->
                Optional.ofNullable(stored.get()));
        when(reportRepository.save(any())).thenAnswer(invocation -> {
            Mt5ExecutionReport report = invocation.getArgument(0);
            stored.set(report);
            return report;
        });
        when(commandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(auditRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        service.report(commandId, result("UNKNOWN", 0));
        Mt5ExecutionReport recovered = service.report(commandId, result("FILLED", 0.1));

        assertEquals("FILLED", recovered.getResultStatus());
        assertEquals(new BigDecimal("0.1"), recovered.getRequestedVolume());
        assertSame(recovered, service.report(commandId, result("FILLED", 0.1)));
        assertThrows(IllegalStateException.class, () -> service.report(
                commandId, new Mt5ExecutionResultRequest(
                        "broker:123", "broker", "terminal-1", "FILLED",
                        10009, 812345, 991234, 812345, 0.1, 0.1, 1.10126, "changed result")));
    }

    @Test
    void recordsSimulatedBuyAndSellFillsFromTheBrokerBridge() {
        when(commandRepository.findByIdForUpdate(any())).thenAnswer(invocation ->
                Optional.of(command((UUID) invocation.getArgument(0))));
        when(reportRepository.findById(any())).thenReturn(Optional.empty());
        when(reportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(commandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(auditRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        for (String direction : List.of("BUY", "SELL")) {
            UUID commandId = UUID.randomUUID();
            TradeCommand command = command(commandId);
            command.setDirection(direction);
            when(commandRepository.findByIdForUpdate(commandId)).thenReturn(Optional.of(command));

            Mt5ExecutionReport report = service.report(commandId, result("FILLED", 0.1));

            assertEquals("FILLED", report.getResultStatus());
            assertEquals(new BigDecimal("0.1"), report.getExecutedVolume());
        }
    }

    @Test
    void acceptsAValidFillRoundedDownBelowTheBackendApprovedBudget() {
        UUID commandId = UUID.randomUUID();
        TradeCommand command = command(commandId);
        command.setVolume(new BigDecimal("0.11"));
        when(commandRepository.findByIdForUpdate(commandId)).thenReturn(Optional.of(command));
        when(reportRepository.findById(commandId)).thenReturn(Optional.empty());
        when(reportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(commandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

        Mt5ExecutionReport report = service.report(commandId, result("FILLED", 0.1));

        assertEquals(0, report.getRequestedVolume().compareTo(new BigDecimal("0.1")));
        assertEquals(0, report.getExecutedVolume().compareTo(report.getRequestedVolume()));
    }

    @Test
    void recordsSimulatedBrokerRejectionsWithoutTreatingThemAsFills() {
        for (int retcode : List.of(10014, 10016, 10018, 10019, 10004)) {
            UUID commandId = UUID.randomUUID();
            TradeCommand command = command(commandId);
            when(commandRepository.findByIdForUpdate(commandId)).thenReturn(Optional.of(command));
            when(reportRepository.findById(commandId)).thenReturn(Optional.empty());
            when(reportRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
            when(commandRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));

            Mt5ExecutionReport report = service.report(commandId,
                    new Mt5ExecutionResultRequest(
                            "broker:123", "broker", "terminal-1", "REJECTED",
                            retcode, 0, 0, 0, 0.1, 0.0, 0.0,
                            "simulated broker rejection"));

            assertEquals("REJECTED", report.getResultStatus());
            assertEquals(retcode, report.getBrokerRetcode());
            assertEquals(0, report.getExecutedVolume().compareTo(BigDecimal.ZERO));
        }
    }

    @Test
    void rejectsWrongTerminalReconciliation() {
        UUID commandId = UUID.randomUUID();
        TradeCommand command = command(commandId);
        when(commandRepository.findByIdForUpdate(commandId)).thenReturn(Optional.of(command));

        assertThrows(IllegalArgumentException.class, () -> service.reconcile(
                commandId, "broker:123", "broker", "other-terminal"));
        verifyNoInteractions(reportRepository);
    }

    private TradeCommand command(UUID id) {
        TradeCommand command = new TradeCommand();
        command.setId(id);
        command.setAccountId("broker:123");
        command.setBrokerServer("broker");
        command.setTerminalId("terminal-1");
        command.setExecutionMode("DEMO_AUTOMATED");
        command.setCommandType("OPEN_MARKET");
        command.setSymbol("EURUSD.a");
        command.setDirection("BUY");
        command.setVolume(new BigDecimal("0.1"));
        command.setStopLoss(new BigDecimal("1.09"));
        command.setTakeProfit(new BigDecimal("1.12"));
        command.setExpiresAt(Instant.now().plusSeconds(30));
        command.setStatus("DISPATCHED");
        return command;
    }

    private Mt5ExecutionResultRequest result(String status, double volume) {
        return new Mt5ExecutionResultRequest(
                "broker:123", "broker", "terminal-1", status,
                10009, 812345, 991234, 812345, 0.1, volume, 1.10125, "demo fill");
    }

    private AccountProfile demoAccount() {
        AccountProfile profile = new AccountProfile();
        profile.setId("broker:123");
        profile.setBrokerServer("broker");
        profile.setActive(true);
        profile.setConnected(true);
        profile.setTradingAllowed(true);
        profile.setAccountType("DEMO");
        profile.setAccountTradeMode(0);
        profile.setTerminalId("terminal-1");
        profile.setLastSeenAt(Instant.now());
        return profile;
    }
}
