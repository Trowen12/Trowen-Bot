package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.dto.HealthResponse;
import com.forexbot.service.BotControlService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/mt5")
public class Mt5HealthController {
    private final ExecutionBridgeAuthenticator authenticator;
    private final BotControlService botControlService;

    public Mt5HealthController(
            ExecutionBridgeAuthenticator authenticator,
            BotControlService botControlService) {
        this.authenticator = authenticator;
        this.botControlService = botControlService;
    }

    @GetMapping("/health")
    public HealthResponse health() {
        return new HealthResponse(
                "UP",
                "forex-trading-bot-backend",
                botControlService.getTradingMode().name(),
                Instant.now(),
                true,
                authenticator.isOperatorTokenConfigured()
        );
    }
}
