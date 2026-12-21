package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.dto.Mt5ExecutionCommandResponse;
import com.forexbot.dto.Mt5ExecutionResultRequest;
import com.forexbot.dto.Mt5ExecutionReconciliationResponse;
import com.forexbot.dto.Mt5ExecutionStateResponse;
import com.forexbot.dto.Mt5PositionSnapshotRequest;
import com.forexbot.dto.Mt5PositionSnapshotResponse;
import com.forexbot.dto.Mt5PositionView;
import com.forexbot.dto.Mt5ClosedTradesRequest;
import com.forexbot.dto.Mt5ClosedTradesResponse;
import com.forexbot.entity.Mt5ExecutionReport;
import com.forexbot.service.Mt5ExecutionBridgeService;
import com.forexbot.service.Mt5ClosedTradeService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/mt5/execution")
public class Mt5ExecutionController {
    private final Mt5ExecutionBridgeService executionService;
    private final ExecutionBridgeAuthenticator authenticator;
    private final Mt5ClosedTradeService closedTradeService;

    public Mt5ExecutionController(
            Mt5ExecutionBridgeService executionService,
            ExecutionBridgeAuthenticator authenticator,
            Mt5ClosedTradeService closedTradeService) {
        this.executionService = executionService;
        this.authenticator = authenticator;
        this.closedTradeService = closedTradeService;
    }

    @GetMapping("/state")
    public Mt5ExecutionStateResponse state(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @RequestParam String accountId,
            @RequestParam String brokerServer,
            @RequestParam String terminalId) {
        authenticator.requireBridgeToken(token);
        return executionService.state(accountId, brokerServer, terminalId);
    }

    @GetMapping("/commands/next")
    public ResponseEntity<Mt5ExecutionCommandResponse> nextCommand(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @RequestParam String accountId,
            @RequestParam String brokerServer,
            @RequestParam String terminalId) {
        authenticator.requireBridgeToken(token);
        return executionService.claimNext(accountId, brokerServer, terminalId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/commands/{commandId}/result")
    public ResponseEntity<Mt5ExecutionReport> reportResult(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @PathVariable UUID commandId,
            @Valid @RequestBody Mt5ExecutionResultRequest request) {
        authenticator.requireBridgeToken(token);
        Mt5ExecutionReport report = executionService.report(commandId, request);
        return ResponseEntity.status(HttpStatus.OK).body(report);
    }

    @GetMapping("/commands/{commandId}/reconciliation")
    public Mt5ExecutionReconciliationResponse reconcile(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @PathVariable UUID commandId,
            @RequestParam String accountId,
            @RequestParam String brokerServer,
            @RequestParam String terminalId) {
        authenticator.requireBridgeToken(token);
        return executionService.reconcile(commandId, accountId, brokerServer, terminalId);
    }

    @PostMapping("/positions/snapshot")
    public Mt5PositionSnapshotResponse reportPositions(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @Valid @RequestBody Mt5PositionSnapshotRequest request) {
        authenticator.requireBridgeToken(token);
        return executionService.reportPositions(request);
    }

    @GetMapping("/positions")
    public List<Mt5PositionView> positions(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @RequestParam String accountId,
            @RequestParam String brokerServer,
            @RequestParam String terminalId) {
        authenticator.requireBridgeToken(token);
        return executionService.positions(accountId, brokerServer, terminalId);
    }

    @PostMapping("/closed-trades")
    public Mt5ClosedTradesResponse reportClosedTrades(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @Valid @RequestBody Mt5ClosedTradesRequest request) {
        authenticator.requireBridgeToken(token);
        return closedTradeService.ingest(request);
    }
}
