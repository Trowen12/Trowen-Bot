package com.forexbot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BotControlServiceTest {
    @Test
    void liveTradingRequiresExactExplicitAuthorizationAndIdentity() {
        BotControlService service = new BotControlService();
        service.setActiveIdentity("LIVE-123", "terminal-a", "LIVE");

        assertThrows(IllegalArgumentException.class,
                () -> service.authorizeLive("LIVE-123", "terminal-a", "yes"));
        assertThrows(IllegalArgumentException.class,
                () -> service.authorizeLive("LIVE-123", "terminal-b",
                        "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE"));
        assertEquals(BotControlService.TradingMode.MONITOR_ONLY, service.getTradingMode());

        service.authorizeLive("LIVE-123", "terminal-a",
                "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE");
        assertEquals(BotControlService.TradingMode.LIVE_AUTOMATED, service.getTradingMode());
        assertFalse(service.canSubmitNewEntry());
        service.start();
        assertTrue(service.canSubmitNewEntry());

        service.setActiveIdentity("LIVE-123", "terminal-b", "LIVE");
        assertFalse(service.canSubmitNewEntry());
        assertEquals(BotControlService.TradingMode.MONITOR_ONLY, service.getTradingMode());

        assertThrows(IllegalStateException.class,
                () -> service.authorizeContest("CONTEST-123"));
    }

    @Test
    void demoEntriesRequireExplicitAuthorizationAndEmergencyStop() {
        BotControlService service = new BotControlService();
        service.setActiveIdentity("DEMO-123", "terminal-a", "DEMO");
        assertThrows(IllegalStateException.class, service::start);
        service.authorizeDemo("DEMO-123");
        service.start();
        assertTrue(service.canSubmitNewEntry());

        service.emergencyStop();

        assertFalse(service.canSubmitNewEntry());
        assertEquals(BotControlService.BotStatus.EMERGENCY_STOPPED, service.getStatus());
    }

    @Test
    void demoAuthorizationMustMatchTheActiveAccount() {
        BotControlService service = new BotControlService();
        service.setActiveIdentity("DEMO-123", "terminal-a", "DEMO");
        assertThrows(IllegalArgumentException.class, () -> service.authorizeDemo("DEMO-456"));
        assertEquals(BotControlService.TradingMode.MONITOR_ONLY, service.getTradingMode());
    }

    @Test
    void changingTerminalIdentityRevokesDemoAuthorization() {
        BotControlService service = new BotControlService();
        service.setActiveIdentity("DEMO-123", "terminal-a", "DEMO");
        service.authorizeDemo("DEMO-123");
        service.start();

        service.setActiveIdentity("DEMO-123", "terminal-b", "DEMO");

        assertEquals(BotControlService.TradingMode.MONITOR_ONLY, service.getTradingMode());
        assertEquals(BotControlService.BotStatus.STOPPED, service.getStatus());
        assertFalse(service.canSubmitNewEntry());
    }

    @Test
    void emergencyStopCannotBeClearedByOrdinaryStopOrModeChange() {
        BotControlService service = new BotControlService();
        service.setActiveIdentity("DEMO-123", "terminal-a", "DEMO");
        service.authorizeDemo("DEMO-123");
        service.start();
        service.emergencyStop();

        service.stop();
        service.setMonitorOnly();
        service.setActiveIdentity("DEMO-456", "terminal-b", "DEMO");

        assertEquals(BotControlService.BotStatus.EMERGENCY_STOPPED, service.getStatus());
        assertThrows(IllegalStateException.class, () -> service.authorizeDemo("DEMO-456"));
        service.resetEmergencyStop();
        assertEquals(BotControlService.BotStatus.STOPPED, service.getStatus());
        assertEquals(BotControlService.TradingMode.MONITOR_ONLY, service.getTradingMode());
    }
}
