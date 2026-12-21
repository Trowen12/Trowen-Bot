package com.forexbot.controller;

import com.forexbot.service.BotControlService;
import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.config.LiveTradingProperties;
import com.forexbot.config.LiveRiskPolicyProperties;
import com.forexbot.dto.LiveAuthorizationRequest;
import com.forexbot.entity.AccountProfile;
import com.forexbot.entity.Mt5ExecutionAuditEvent;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.repository.Mt5ExecutionAuditRepository;
import com.forexbot.repository.TradeCommandRepository;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.DataAccessException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bot")
public class BotControlController {
    private final BotControlService botControlService;
    private final AccountProfileRepository accountRepository;
    private final ExecutionBridgeAuthenticator authenticator;
    private final Mt5ExecutionAuditRepository auditRepository;
    private final LiveTradingProperties liveTradingProperties;
    private final TradeCommandRepository commandRepository;
    private final LiveRiskPolicyProperties liveRiskPolicy;

    public BotControlController(
            BotControlService botControlService,
            AccountProfileRepository accountRepository,
            ExecutionBridgeAuthenticator authenticator,
            Mt5ExecutionAuditRepository auditRepository,
            LiveTradingProperties liveTradingProperties,
            TradeCommandRepository commandRepository,
            LiveRiskPolicyProperties liveRiskPolicy) {
        this.botControlService = botControlService;
        this.accountRepository = accountRepository;
        this.authenticator = authenticator;
        this.auditRepository = auditRepository;
        this.liveTradingProperties = liveTradingProperties;
        this.commandRepository = commandRepository;
        this.liveRiskPolicy = liveRiskPolicy;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of(
                "status", botControlService.getStatus().name(),
                "tradingMode", botControlService.getTradingMode().name(),
                "activeAccountId", botControlService.getActiveAccountId() == null
                        ? ""
                        : botControlService.getActiveAccountId(),
                "liveAuthorized", botControlService.isLiveAuthorized(),
                "liveTradingEnabled", liveTradingProperties.liveEnabled()
        );
    }

    @PostMapping("/start")
    public Map<String, Object> start(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        requireActiveVerifiedForCurrentMode();
        botControlService.start();
        return status();
    }

    @PostMapping("/pause")
    public Map<String, Object> pause(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        botControlService.pause();
        return status();
    }

    @PostMapping("/stop")
    @Transactional
    public Map<String, Object> stop(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        botControlService.stop();
        cancelPendingEntries();
        return status();
    }

    @PostMapping("/emergency-stop")
    @Transactional
    public Map<String, Object> emergencyStop(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        botControlService.emergencyStop();
        cancelPendingEntries();
        return status();
    }

    @PostMapping("/emergency-stop/reset")
    public Map<String, Object> resetEmergencyStop(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        requireActiveVerifiedTradingAccount();
        botControlService.resetEmergencyStop();
        return status();
    }

    @PostMapping("/demo-authorize")
    public ResponseEntity<Map<String, Object>> authorizeDemo(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token,
            @RequestParam String accountId) {
        authenticator.requireOperatorToken(token);
        requireActiveVerifiedDemo(accountId);
        botControlService.authorizeDemo(accountId);
        return ResponseEntity.ok(status());
    }

    @PostMapping("/live-authorize")
    @Transactional
    public ResponseEntity<Map<String, Object>> authorizeLive(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token,
            @RequestBody LiveAuthorizationRequest request) {
        authenticator.requireOperatorToken(token);
        if (!liveTradingProperties.liveEnabled()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "LIVE trading is disabled by FOREXBOT_LIVE_TRADING_ENABLED");
        }
        if (request.brokerServer() == null || request.brokerServer().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "brokerServer is required");
        }
        AccountProfile account = requireActiveVerifiedLive(
                request.accountId(), request.brokerServer(), request.terminalId());
        botControlService.authorizeLive(
                account.getId(), account.getTerminalId(), request.riskAcknowledgement());
        try {
            recordLiveAuthorization(account, "LIVE_AUTHORIZED",
                    "Explicit operator authorization; risk acknowledgement accepted");
        } catch (DataAccessException ex) {
            botControlService.setMonitorOnly();
            throw ex;
        }
        return ResponseEntity.ok(status());
    }

    @PostMapping("/live-revoke")
    @Transactional
    public ResponseEntity<Map<String, Object>> revokeLive(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        if (botControlService.getTradingMode() != BotControlService.TradingMode.LIVE_AUTOMATED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "LIVE_AUTOMATED is not active");
        }
        AccountProfile account = accountRepository.findById(botControlService.getActiveAccountId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Active account is unavailable"));
        botControlService.setMonitorOnly();
        commandRepository.cancelPendingEntriesForAccount(account.getId());
        recordLiveAuthorization(account, "LIVE_AUTHORIZATION_REVOKED",
                "Operator returned the control plane to MONITOR_ONLY");
        return ResponseEntity.ok(status());
    }

    @PostMapping("/monitor-only")
    @Transactional
    public Map<String, Object> monitorOnly(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        AccountProfile liveAccount = botControlService.getTradingMode()
                == BotControlService.TradingMode.LIVE_AUTOMATED
                ? accountRepository.findById(botControlService.getActiveAccountId()).orElse(null)
                : null;
        botControlService.setMonitorOnly();
        cancelPendingEntries();
        if (liveAccount != null) {
            recordLiveAuthorization(liveAccount, "LIVE_AUTHORIZATION_REVOKED",
                    "Operator returned the control plane to MONITOR_ONLY");
        }
        return status();
    }

    private void requireActiveVerifiedDemo() {
        requireActiveVerifiedDemo(botControlService.getActiveAccountId());
    }

    private void requireActiveVerifiedDemo(String accountId) {
        if (accountId == null || accountId.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "A fresh, connected and verified DEMO account is required");
        }
        AccountProfile account = accountRepository.findById(accountId)
                .filter(profile -> Boolean.TRUE.equals(profile.getActive())
                        && Boolean.TRUE.equals(profile.getConnected())
                        && Boolean.TRUE.equals(profile.getTradingAllowed())
                        && "DEMO".equals(profile.getAccountType())
                        && Integer.valueOf(0).equals(profile.getAccountTradeMode())
                        && profile.getTerminalId() != null && !profile.getTerminalId().isBlank()
                        && profile.getLastSeenAt() != null
                        && !Duration.between(profile.getLastSeenAt(), Instant.now()).isNegative()
                        && Duration.between(profile.getLastSeenAt(), Instant.now())
                        .compareTo(Duration.ofSeconds(30)) <= 0)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT, "A fresh, connected and verified DEMO account is required"));
        if (!account.getId().equals(botControlService.getActiveAccountId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only the active account can be authorized");
        }
    }

    private void requireActiveVerifiedForCurrentMode() {
        if (botControlService.getTradingMode() == BotControlService.TradingMode.DEMO_AUTOMATED) {
            requireActiveVerifiedDemo();
            return;
        }
        if (botControlService.getTradingMode() == BotControlService.TradingMode.LIVE_AUTOMATED) {
            requireActiveVerifiedLive(
                    botControlService.getActiveAccountId(), botControlService.getActiveTerminalId());
            if (!botControlService.isLiveAuthorized()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "LIVE authorization is not active");
            }
            return;
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Authorize an account before starting");
    }

    private void requireActiveVerifiedTradingAccount() {
        if (botControlService.getTradingMode() == BotControlService.TradingMode.DEMO_AUTOMATED) {
            requireActiveVerifiedDemo();
        } else {
            requireActiveVerifiedLive(
                    botControlService.getActiveAccountId(), botControlService.getActiveTerminalId());
        }
    }

    private AccountProfile requireActiveVerifiedLive(String accountId, String terminalId) {
        return requireActiveVerifiedLive(accountId, null, terminalId);
    }

    private AccountProfile requireActiveVerifiedLive(
            String accountId, String brokerServer, String terminalId) {
        Instant now = Instant.now();
        AccountProfile account = accountRepository.findById(accountId == null ? "" : accountId)
                .filter(profile -> Boolean.TRUE.equals(profile.getActive())
                        && Boolean.TRUE.equals(profile.getConnected())
                        && Boolean.TRUE.equals(profile.getTradingAllowed())
                        && "LIVE".equals(profile.getAccountType())
                        && Integer.valueOf(2).equals(profile.getAccountTradeMode())
                        && (brokerServer == null || brokerServer.equals(profile.getBrokerServer()))
                        && terminalId != null && terminalId.equals(profile.getTerminalId())
                        && profile.getLastSeenAt() != null
                        && !Duration.between(profile.getLastSeenAt(), now).isNegative()
                        && Duration.between(profile.getLastSeenAt(), now)
                        .compareTo(Duration.ofSeconds(30)) <= 0)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "A fresh, connected and verified LIVE account and terminal are required"));
        if (!account.getId().equals(botControlService.getActiveAccountId())
                || !account.getTerminalId().equals(botControlService.getActiveTerminalId())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only the active account and terminal can be authorized");
        }
        return account;
    }

    private void recordLiveAuthorization(AccountProfile account, String eventType, String details) {
        Mt5ExecutionAuditEvent event = new Mt5ExecutionAuditEvent();
        event.setId(UUID.randomUUID());
        event.setEventType(eventType);
        event.setAccountId(account.getId());
        event.setBrokerServer(account.getBrokerServer());
        event.setTerminalId(account.getTerminalId());
        event.setCommandStatus(eventType.endsWith("REVOKED") ? "REVOKED" : "AUTHORIZED");
        event.setDetails(details + "; liveRiskPolicy=" + liveRiskPolicy);
        event.setOccurredAt(Instant.now());
        auditRepository.save(event);
    }

    private void cancelPendingEntries() {
        String accountId = botControlService.getActiveAccountId();
        if (accountId != null) {
            commandRepository.cancelPendingEntriesForAccount(accountId);
        }
    }

}
