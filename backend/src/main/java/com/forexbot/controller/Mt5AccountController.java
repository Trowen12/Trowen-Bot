
package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.dto.Mt5AccountSnapshotRequest;
import com.forexbot.entity.AccountSnapshot;
import com.forexbot.service.AccountSnapshotService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/mt5")
public class Mt5AccountController {

    private final AccountSnapshotService accountSnapshotService;
    private final ExecutionBridgeAuthenticator authenticator;

    public Mt5AccountController(
            AccountSnapshotService accountSnapshotService,
            ExecutionBridgeAuthenticator authenticator) {
        this.accountSnapshotService = accountSnapshotService;
        this.authenticator = authenticator;
    }

    @PostMapping("/account")
    public ResponseEntity<Map<String, Object>> receiveAccount(
            @RequestHeader(name = "X-MT5-Bridge-Token", required = false) String token,
            @Valid @RequestBody Mt5AccountSnapshotRequest request) {
        authenticator.requireBridgeToken(token);
        AccountSnapshot saved =
                accountSnapshotService.saveSnapshot(request);

        return ResponseEntity.ok(Map.of(
                "status", "RECEIVED",
                "message", "Account snapshot saved successfully",
                "snapshotId", saved.getId(),
                "accountLogin", saved.getAccountLogin(),
                "balance", saved.getBalance(),
                "equity", saved.getEquity()
        ));
    }

    @GetMapping("/account/latest")
    public ResponseEntity<AccountSnapshot> getLatestAccount(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token,
            @RequestParam String broker,
            @RequestParam String accountLogin) {
        authenticator.requireOperatorToken(token);
        AccountSnapshot snapshot =
                accountSnapshotService.getLatestSnapshot(
                        broker,
                        accountLogin
                );

        return ResponseEntity.ok(snapshot);
    }

    @PostMapping("/account/disconnect")
    public ResponseEntity<Map<String, Object>> disconnectAccount(
            @RequestHeader(name = "X-Execution-Operator-Token", required = false) String token,
            @RequestParam String broker,
            @RequestParam String accountLogin) {
        authenticator.requireOperatorToken(token);
        Optional<String> accountId = accountSnapshotService.disconnectAccount(broker, accountLogin);
        if (accountId.isEmpty()) {
            return ResponseEntity.ok(Map.of("status", "NOT_FOUND"));
        }
        return ResponseEntity.ok(Map.of("status", "DISCONNECTED", "accountId", accountId.get()));
    }
}
