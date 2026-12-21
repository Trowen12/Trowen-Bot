package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.service.news.NewsIntelligencePoller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/news")
public class NewsProvidersController {
    private final NewsIntelligencePoller poller;
    private final ExecutionBridgeAuthenticator authenticator;

    public NewsProvidersController(NewsIntelligencePoller poller,
                                   ExecutionBridgeAuthenticator authenticator) {
        this.poller = poller;
        this.authenticator = authenticator;
    }

    @GetMapping("/providers")
    public Map<String, Object> providers(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        return Map.of("providers", poller.providerHealth());
    }
}
