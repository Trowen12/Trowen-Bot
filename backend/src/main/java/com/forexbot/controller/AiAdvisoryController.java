package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.service.AiAdvisoryProvider;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/ai")
public class AiAdvisoryController {
    private final AiAdvisoryProvider provider;
    private final ExecutionBridgeAuthenticator authenticator;

    public AiAdvisoryController(AiAdvisoryProvider provider,
                                ExecutionBridgeAuthenticator authenticator) {
        this.provider = provider;
        this.authenticator = authenticator;
    }

    @GetMapping("/status")
    public Map<String, Object> status(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        return Map.of(
                "health", provider.health(),
                "advisories", provider.recentAdvisories());
    }
}
