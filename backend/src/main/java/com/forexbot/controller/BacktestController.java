package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.dto.BacktestRunRequest;
import com.forexbot.entity.BacktestRun;
import com.forexbot.service.BacktestService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/backtest")
public class BacktestController {
    private final BacktestService backtestService;
    private final ExecutionBridgeAuthenticator authenticator;

    public BacktestController(BacktestService backtestService,
                              ExecutionBridgeAuthenticator authenticator) {
        this.backtestService = backtestService;
        this.authenticator = authenticator;
    }

    @PostMapping("/run")
    public Map<String, Object> run(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token,
            @Valid @RequestBody BacktestRunRequest request) {
        authenticator.requireOperatorToken(token);
        BacktestRun run = backtestService.run(request);
        return Map.of(
                "id", run.getId(),
                "status", run.getStatus(),
                "symbol", run.getSymbol(),
                "timeframe", run.getTimeframe(),
                "metrics", run.getMetrics() == null ? "" : run.getMetrics(),
                "error", run.getError() == null ? "" : run.getError());
    }

    @GetMapping("/runs")
    public List<BacktestRun> runs(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token) {
        authenticator.requireOperatorToken(token);
        return backtestService.recentRuns();
    }

    @GetMapping("/runs/{id}")
    public BacktestRun runById(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token,
            @PathVariable UUID id) {
        authenticator.requireOperatorToken(token);
        return backtestService.runById(id);
    }
}
