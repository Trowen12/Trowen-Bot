package com.forexbot.service;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class BotControlService {
    private static final Logger log = LoggerFactory.getLogger(BotControlService.class);
    public enum TradingMode { MONITOR_ONLY, DEMO_AUTOMATED, LIVE_AUTOMATED, CONTEST_AUTOMATED }
    public enum BotStatus { STOPPED, RUNNING, PAUSED, EMERGENCY_STOPPED }

    private final AtomicReference<TradingMode> tradingMode =
            new AtomicReference<>(TradingMode.MONITOR_ONLY);
    private final AtomicReference<BotStatus> status =
            new AtomicReference<>(BotStatus.STOPPED);
    private final AtomicReference<String> activeAccountId =
            new AtomicReference<>();
    private final AtomicReference<String> activeTerminalId =
            new AtomicReference<>();
    private final AtomicReference<String> activeAccountType =
            new AtomicReference<>();
    private final AtomicBoolean liveAuthorized = new AtomicBoolean(false);

    /** Optional persistence; absent in plain unit-test instantiation. */
    @Autowired(required = false)
    private JdbcTemplate jdbcTemplate;

    /**
     * Restores only DEMO_AUTOMATED state across restarts. LIVE_AUTOMATED is
     * never restored automatically — it always requires fresh explicit
     * authorization. Status is restored only for demo mode.
     */
    @PostConstruct
    void restorePersistedState() {
        if (jdbcTemplate == null) {
            return;
        }
        try {
            var rows = jdbcTemplate.queryForList(
                    "SELECT trading_mode, bot_status, active_account_id FROM bot_state WHERE id = 1");
            if (rows.isEmpty()) {
                return;
            }
            var row = rows.get(0);
            String mode = (String) row.get("trading_mode");
            if (!"DEMO_AUTOMATED".equals(mode)) {
                return;
            }
            tradingMode.set(TradingMode.DEMO_AUTOMATED);
            activeAccountId.set((String) row.get("active_account_id"));
            String savedStatus = (String) row.get("bot_status");
            if ("RUNNING".equals(savedStatus)) {
                status.set(BotStatus.RUNNING);
            } else if ("PAUSED".equals(savedStatus)) {
                status.set(BotStatus.PAUSED);
            }
            log.info("Restored persisted DEMO_AUTOMATED authorization for account {}",
                    row.get("active_account_id"));
            // accountType/terminalId are re-established by the next MT5
            // account heartbeat via setActiveIdentity; until then
            // canSubmitNewEntry remains false (fail-closed).
        } catch (Exception ex) {
            log.warn("Could not restore persisted bot state: {}", ex.getMessage());
        }
    }

    private void persistState() {
        if (jdbcTemplate == null) {
            return;
        }
        try {
            jdbcTemplate.update(
                    "INSERT INTO bot_state (id, trading_mode, bot_status, active_account_id,"
                            + " live_authorized, emergency_stopped, updated_at)"
                            + " VALUES (1, ?, ?, ?, ?, ?, NOW())"
                            + " ON CONFLICT (id) DO UPDATE SET trading_mode = EXCLUDED.trading_mode,"
                            + " bot_status = EXCLUDED.bot_status,"
                            + " active_account_id = EXCLUDED.active_account_id,"
                            + " live_authorized = EXCLUDED.live_authorized,"
                            + " emergency_stopped = EXCLUDED.emergency_stopped,"
                            + " updated_at = NOW()",
                    tradingMode.get().name(),
                    status.get().name(),
                    activeAccountId.get(),
                    liveAuthorized.get(),
                    status.get() == BotStatus.EMERGENCY_STOPPED);
        } catch (Exception ex) {
            log.warn("Could not persist bot state: {}", ex.getMessage());
        }
    }

    public synchronized TradingMode getTradingMode() { return tradingMode.get(); }
    public synchronized BotStatus getStatus() { return status.get(); }
    public synchronized String getActiveAccountId() { return activeAccountId.get(); }
    public synchronized String getActiveTerminalId() { return activeTerminalId.get(); }
    public synchronized boolean isLiveAuthorized() { return liveAuthorized.get(); }
    public synchronized boolean isLiveAuthorizedFor(String accountId, String terminalId) {
        return liveAuthorized.get()
                && tradingMode.get() == TradingMode.LIVE_AUTOMATED
                && java.util.Objects.equals(activeAccountId.get(), accountId)
                && java.util.Objects.equals(activeTerminalId.get(), terminalId)
                && "LIVE".equals(activeAccountType.get());
    }

    public synchronized void setActiveAccount(String accountId) {
        setActiveIdentity(accountId, null, null);
    }

    public synchronized boolean setActiveIdentity(
            String accountId, String terminalId, String accountType) {
        boolean identityChanged = activeAccountId.get() != null
                && (!activeAccountId.get().equals(accountId)
                || !java.util.Objects.equals(activeTerminalId.get(), terminalId)
                || !java.util.Objects.equals(activeAccountType.get(), accountType));
        if (identityChanged) {
            revokeAuthorization();
        }
        activeAccountId.set(accountId);
        activeTerminalId.set(terminalId);
        activeAccountType.set(accountType);
        return identityChanged;
    }

    public synchronized boolean deauthorizeActiveAccount(String accountId) {
        if (!java.util.Objects.equals(activeAccountId.get(), accountId)) {
            return false;
        }
        boolean changed = tradingMode.get() != TradingMode.MONITOR_ONLY
                || (status.get() != BotStatus.STOPPED
                && status.get() != BotStatus.EMERGENCY_STOPPED)
                || liveAuthorized.get();
        revokeAuthorization();
        return changed;
    }

    public synchronized void start() {
        boolean demoAuthorized = tradingMode.get() == TradingMode.DEMO_AUTOMATED
                && "DEMO".equals(activeAccountType.get());
        boolean liveAuthorizedForIdentity = isLiveAuthorizedFor(
                activeAccountId.get(), activeTerminalId.get());
        if (activeAccountId.get() == null || (!demoAuthorized && !liveAuthorizedForIdentity)) {
            throw new IllegalStateException("The active account has not been explicitly authorized");
        }
        if (status.get() == BotStatus.EMERGENCY_STOPPED) {
            throw new IllegalStateException("Emergency stop must be reset before starting");
        }
        status.set(BotStatus.RUNNING);
        persistState();
    }

    public synchronized void pause() {
        if (status.get() != BotStatus.EMERGENCY_STOPPED) {
            status.set(BotStatus.PAUSED);
        }
        persistState();
    }

    public synchronized void stop() {
        if (status.get() != BotStatus.EMERGENCY_STOPPED) {
            status.set(BotStatus.STOPPED);
        }
        persistState();
    }

    public synchronized void emergencyStop() {
        status.set(BotStatus.EMERGENCY_STOPPED);
        liveAuthorized.set(false);
        persistState();
    }

    public synchronized void authorizeLive(
            String accountId, String terminalId, String riskAcknowledgement) {
        if (accountId == null || !accountId.equals(activeAccountId.get())
                || terminalId == null || !terminalId.equals(activeTerminalId.get())
                || !"LIVE".equals(activeAccountType.get())) {
            throw new IllegalArgumentException("The active, verified LIVE account and terminal must match");
        }
        if (!"I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE"
                .equals(riskAcknowledgement)) {
            throw new IllegalArgumentException("The exact live-trading risk acknowledgement is required");
        }
        if (status.get() == BotStatus.EMERGENCY_STOPPED) {
            throw new IllegalStateException("Emergency stop must be reset before live authorization");
        }
        tradingMode.set(TradingMode.LIVE_AUTOMATED);
        status.set(BotStatus.STOPPED);
        liveAuthorized.set(true);
        persistState();
    }

    public synchronized void authorizeDemo(String accountId) {
        if (accountId == null || !accountId.equals(activeAccountId.get())) {
            throw new IllegalArgumentException("The active demo account must be selected and verified");
        }
        if (!"DEMO".equals(activeAccountType.get())) {
            throw new IllegalArgumentException("Only a metadata-verified DEMO account can be authorized");
        }
        if (status.get() == BotStatus.EMERGENCY_STOPPED) {
            throw new IllegalStateException("Emergency stop must be reset before demo authorization");
        }
        tradingMode.set(TradingMode.DEMO_AUTOMATED);
        liveAuthorized.set(false);
        persistState();
    }

    public synchronized void authorizeContest(String accountId) {
        throw new IllegalStateException("Only demo automated execution is supported");
    }

    public synchronized void setMonitorOnly() {
        tradingMode.set(TradingMode.MONITOR_ONLY);
        liveAuthorized.set(false);
        if (status.get() != BotStatus.EMERGENCY_STOPPED) {
            status.set(BotStatus.STOPPED);
        }
        persistState();
    }

    public synchronized boolean canSubmitNewEntry() {
        if (status.get() != BotStatus.RUNNING || activeAccountId.get() == null) {
            return false;
        }
        return (tradingMode.get() == TradingMode.DEMO_AUTOMATED
                && "DEMO".equals(activeAccountType.get()))
                || isLiveAuthorizedFor(activeAccountId.get(), activeTerminalId.get());
    }

    public synchronized void resetEmergencyStop() {
        if (status.get() != BotStatus.EMERGENCY_STOPPED) {
            throw new IllegalStateException("Emergency stop is not active");
        }
        status.set(BotStatus.STOPPED);
        tradingMode.set(TradingMode.MONITOR_ONLY);
        liveAuthorized.set(false);
        persistState();
    }

    private void revokeAuthorization() {
        liveAuthorized.set(false);
        tradingMode.set(TradingMode.MONITOR_ONLY);
        if (status.get() != BotStatus.EMERGENCY_STOPPED) {
            status.set(BotStatus.STOPPED);
        }
        persistState();
    }
}
