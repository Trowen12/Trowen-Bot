package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.entity.AccountProfile;
import com.forexbot.repository.AccountProfileRepository;
import com.forexbot.service.BotControlService;
import com.forexbot.service.TradingReadinessService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

/**
 * Dashboard trading approval. On loopback deployments no token is required;
 * remote callers still need the operator token. Acceptance is bound to the
 * exact active account/terminal reported by readiness and only ever enables
 * DEMO_AUTOMATED for a verified DEMO account. LIVE_AUTOMATED remains behind
 * the separate deliberate live-authorize endpoint.
 */
@RestController
@RequestMapping("/api/v1/bot")
public class TradingApprovalController {
    private final TradingReadinessService readinessService;
    private final BotControlService botControlService;
    private final AccountProfileRepository accountRepository;
    private final ExecutionBridgeAuthenticator authenticator;

    private final com.forexbot.config.LiveTradingProperties liveTradingProperties;

    public TradingApprovalController(TradingReadinessService readinessService,
                                     BotControlService botControlService,
                                     AccountProfileRepository accountRepository,
                                     ExecutionBridgeAuthenticator authenticator,
                                     com.forexbot.config.LiveTradingProperties liveTradingProperties) {
        this.readinessService = readinessService;
        this.botControlService = botControlService;
        this.accountRepository = accountRepository;
        this.authenticator = authenticator;
        this.liveTradingProperties = liveTradingProperties;
    }

    @GetMapping("/readiness")
    public TradingReadinessService.Readiness readiness(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        return readinessService.assess();
    }

    @PostMapping("/accept-start")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public Map<String, Object> acceptStart(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token,
            @RequestParam(required = false) String accountId,
            @RequestParam(required = false, defaultValue = "false") boolean liveConfirmed) {
        authenticator.requireOperatorToken(token);
        TradingReadinessService.Readiness readiness = readinessService.assess();
        if (!readiness.ready()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Trading is not ready: " + String.join("; ", readiness.failures()));
        }
        AccountProfile account = accountRepository.findById(readiness.accountId())
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.CONFLICT, "Connected account disappeared"));
        if ("LIVE".equals(readiness.accountType())) {
            // Live automation requires three deliberate gates: the operator
            // click, an explicit liveConfirmed flag, and the server-side
            // FOREXBOT_LIVE_TRADING_ENABLED kill-switch. It is never inferred
            // from account type alone.
            if (!liveConfirmed) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Live account detected: resend with liveConfirmed=true to authorize "
                                + "LIVE_AUTOMATED for this exact account/terminal");
            }
            if (!liveTradingProperties.liveEnabled()) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Live trading is disabled server-side "
                                + "(FOREXBOT_LIVE_TRADING_ENABLED=false)");
            }
            botControlService.authorizeLive(account.getId(),
                    account.getTerminalId() == null ? "" : account.getTerminalId(),
                    "I ACCEPT THAT LIVE TRADING CAN LOSE THE ENTIRE ACCOUNT BALANCE");
        } else {
            botControlService.authorizeDemo(account.getId());
        }
        botControlService.start();
        return Map.of(
                "status", "TRADING_AUTHORIZED",
                "accountId", account.getId(),
                "brokerServer", account.getBrokerServer(),
                "terminalId", account.getTerminalId() == null ? "" : account.getTerminalId(),
                "tradingMode", botControlService.getTradingMode().name(),
                "botStatus", botControlService.getStatus().name());
    }
}
