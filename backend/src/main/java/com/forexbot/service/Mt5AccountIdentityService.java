package com.forexbot.service;

import com.forexbot.entity.AccountProfile;
import com.forexbot.repository.AccountProfileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicBoolean;

@Service
public class Mt5AccountIdentityService {
    private static final Logger log = LoggerFactory.getLogger(Mt5AccountIdentityService.class);
    private static final long DIAGNOSTIC_INTERVAL_MILLIS = 60_000;
    private static final int MAX_DIAGNOSTIC_KEYS = 512;

    private final AccountProfileRepository accountRepository;
    private final ConcurrentMap<String, Long> lastDiagnosticAt = new ConcurrentHashMap<>();

    public Mt5AccountIdentityService(AccountProfileRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public AccountProfile requireActiveAccount(String accountId) {
        return requireActiveAccount(accountId, null);
    }

    @Transactional(readOnly = true)
    public AccountProfile requireActiveAccount(String accountId, String brokerServer) {
        AccountProfile requested = accountRepository.findById(accountId).orElse(null);
        AccountProfile active = accountRepository.findFirstByActiveTrueAndConnectedTrue().orElse(null);
        List<String> failedFields = new ArrayList<>();

        if (requested == null) {
            failedFields.add("accountId.unknown");
        } else {
            if (!Objects.equals(requested.getId(), accountId)) {
                failedFields.add("accountId");
            }
            if (!Objects.equals(requested.getId(),
                    accountId(requested.getBrokerServer(), requested.getAccountLogin()))) {
                failedFields.add("storedAccountKey");
            }
            if (!Boolean.TRUE.equals(requested.getConnected())) {
                failedFields.add("connected");
            }
            if (!Boolean.TRUE.equals(requested.getActive())) {
                failedFields.add("active");
            }
            if (!Objects.equals(requested.getId(), active == null ? null : active.getId())) {
                failedFields.add("activeAccountId");
            }
            if (brokerServer != null
                    && !Objects.equals(requested.getBrokerServer(), brokerServer)) {
                failedFields.add("brokerServer");
            }
        }

        if (!failedFields.isEmpty()) {
            logIdentityFailure(accountId, brokerServer, active, failedFields);
            throw new IllegalArgumentException(
                    "Market data identity mismatch in field(s): " + String.join(", ", failedFields));
        }
        return requested;
    }

    public static String accountId(String brokerServer, String accountLogin) {
        return brokerServer + ":" + accountLogin;
    }

    private void logIdentityFailure(
            String receivedAccountId,
            String receivedBrokerServer,
            AccountProfile expected,
            List<String> failedFields) {
        String maskedReceivedId = maskAccountId(receivedAccountId);
        String diagnosticKey = maskedReceivedId + "|" + receivedBrokerServer + "|" + failedFields;
        long now = System.currentTimeMillis();
        AtomicBoolean shouldLog = new AtomicBoolean();
        lastDiagnosticAt.compute(diagnosticKey, (key, previous) -> {
            if (previous == null || now - previous >= DIAGNOSTIC_INTERVAL_MILLIS) {
                shouldLog.set(true);
                return now;
            }
            return previous;
        });
        if (!shouldLog.get()) {
            return;
        }
        if (lastDiagnosticAt.size() > MAX_DIAGNOSTIC_KEYS) {
            lastDiagnosticAt.clear();
        }

        String expectedIdentity = expected == null
                ? "<no active connected account>"
                : "accountId=" + maskAccountId(expected.getId())
                + ", brokerServer=" + expected.getBrokerServer()
                + ", terminalIdConfigured="
                + (expected.getTerminalId() != null && !expected.getTerminalId().isBlank());
        log.warn("Rejected MT5 market-data identity: failedFields={}, expectedActive={}, received={}",
                failedFields,
                expectedIdentity,
                "accountId=" + maskedReceivedId + ", brokerServer=" + receivedBrokerServer);
    }

    private String maskAccountId(String accountId) {
        if (accountId == null) {
            return "<missing>";
        }
        int separator = accountId.lastIndexOf(':');
        if (separator < 0) {
            return "<unrecognized>";
        }
        String login = accountId.substring(separator + 1);
        String suffix = login.length() <= 4 ? login : login.substring(login.length() - 4);
        return accountId.substring(0, separator + 1) + "***" + suffix;
    }
}
