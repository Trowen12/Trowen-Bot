package com.forexbot.controller;

import com.forexbot.dto.StrategyDashboardResponse;
import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.service.StrategyDashboardService;
import com.forexbot.service.StrategyOrchestrationService;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/strategy")
public class StrategyController {
    private final StrategyDashboardService dashboardService;
    private final StrategyOrchestrationService orchestrationService;
    private final ExecutionBridgeAuthenticator authenticator;

    public StrategyController(
            StrategyDashboardService dashboardService,
            StrategyOrchestrationService orchestrationService,
            ExecutionBridgeAuthenticator authenticator) {
        this.dashboardService = dashboardService;
        this.orchestrationService = orchestrationService;
        this.authenticator = authenticator;
    }

    @GetMapping("/dashboard")
    public StrategyDashboardResponse dashboard() {
        return dashboardService.dashboard();
    }

    @PostMapping("/scan")
    public StrategyOrchestrationService.ScanSummary scan(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        return orchestrationService.scanActiveAccount();
    }
}
