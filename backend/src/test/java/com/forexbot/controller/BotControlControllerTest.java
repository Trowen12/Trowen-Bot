package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.config.LiveTradingProperties;
import com.forexbot.config.LiveRiskPolicyProperties;
import com.forexbot.dto.LiveAuthorizationRequest;
import com.forexbot.entity.AccountProfile;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.Mt5ExecutionAuditRepository;
import com.forexbot.repository.TradeCommandRepository;
import com.forexbot.service.BotControlService;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BotControlControllerTest {
    private static final String ACKNOWLEDGEMENT =
            "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE";

    @Test
    void liveAuthorizationIsDisabledByDefault() {
        BotControlService control = new BotControlService();
        AccountProfileRepository accounts = mock(AccountProfileRepository.class);
        BotControlController controller = controller(
                control, accounts, new LiveTradingProperties(false));

        var exception = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> controller.authorizeLive(
                        "operator-token",
                        new LiveAuthorizationRequest(
                                "server:1", "server", "terminal-1", ACKNOWLEDGEMENT)));

        assertEquals(403, exception.getStatusCode().value());
        assertEquals(BotControlService.TradingMode.MONITOR_ONLY, control.getTradingMode());
        verifyNoInteractions(accounts);
    }

    @Test
    void liveAuthorizationRequiresFreshActiveVerifiedLiveAccountAndAuditsIt() {
        BotControlService control = new BotControlService();
        control.setActiveIdentity("server:1", "terminal-1", "LIVE");
        AccountProfile live = liveAccount();
        AccountProfileRepository accounts = mock(AccountProfileRepository.class);
        when(accounts.findById("server:1")).thenReturn(Optional.of(live));
        Mt5ExecutionAuditRepository audit = mock(Mt5ExecutionAuditRepository.class);
        when(audit.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        BotControlController controller = new BotControlController(
                control,
                accounts,
                new ExecutionBridgeAuthenticator("bridge-token", "operator-token"),
                audit,
                new LiveTradingProperties(true),
                mock(TradeCommandRepository.class),
                liveRiskPolicy());

        controller.authorizeLive(
                "operator-token",
                new LiveAuthorizationRequest(
                        "server:1", "server", "terminal-1", ACKNOWLEDGEMENT));

        assertEquals(BotControlService.TradingMode.LIVE_AUTOMATED, control.getTradingMode());
        assertEquals(BotControlService.BotStatus.STOPPED, control.getStatus());
        assertTrue(control.isLiveAuthorizedFor("server:1", "terminal-1"));
        verify(audit).save(argThat(event ->
                "LIVE_AUTHORIZED".equals(event.getEventType())
                        && "server:1".equals(event.getAccountId())
                        && "terminal-1".equals(event.getTerminalId())
                        && event.getDetails().contains("riskPerTrade=0.001")));
    }

    private BotControlController controller(
            BotControlService control,
            AccountProfileRepository accounts,
            LiveTradingProperties liveProperties) {
        return new BotControlController(
                control,
                accounts,
                new ExecutionBridgeAuthenticator("bridge-token", "operator-token"),
                mock(Mt5ExecutionAuditRepository.class),
                liveProperties,
                mock(TradeCommandRepository.class),
                liveRiskPolicy());
    }

    private AccountProfile liveAccount() {
        AccountProfile account = new AccountProfile();
        account.setId("server:1");
        account.setBrokerServer("server");
        account.setTerminalId("terminal-1");
        account.setAccountType("LIVE");
        account.setAccountTradeMode(2);
        account.setActive(true);
        account.setConnected(true);
        account.setTradingAllowed(true);
        account.setLastSeenAt(Instant.now());
        return account;
    }

    private LiveRiskPolicyProperties liveRiskPolicy() {
        return new LiveRiskPolicyProperties(
                new java.math.BigDecimal("0.001"), new java.math.BigDecimal("2"),
                new java.math.BigDecimal("0.005"), new java.math.BigDecimal("0.01"),
                new java.math.BigDecimal("0.05"), 1, new java.math.BigDecimal("0.001"),
                new java.math.BigDecimal("1"), new java.math.BigDecimal("20"),
                new java.math.BigDecimal("3"), new java.math.BigDecimal("0.5"), 2,
                new java.math.BigDecimal("0.50"), new java.math.BigDecimal("2.00"));
    }
}
