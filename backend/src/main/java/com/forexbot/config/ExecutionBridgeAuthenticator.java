package com.forexbot.config;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class ExecutionBridgeAuthenticator {
    private final String bridgeToken;
    private final String operatorToken;
    private final boolean localTrustEnabled;

    public ExecutionBridgeAuthenticator(
            String bridgeToken, String operatorToken) {
        this(bridgeToken, operatorToken, true);
    }

    @org.springframework.beans.factory.annotation.Autowired
    public ExecutionBridgeAuthenticator(
            @Value("${forexbot.execution.bridge-token:}") String bridgeToken,
            @Value("${forexbot.execution.operator-token:}") String operatorToken,
            @Value("${forexbot.security.local-trust-enabled:true}") boolean localTrustEnabled) {
        this.bridgeToken = bridgeToken;
        this.operatorToken = operatorToken;
        this.localTrustEnabled = localTrustEnabled;
    }

    public void requireBridgeToken(String suppliedToken) {
        if (localTrustEnabled && isLoopbackRequest()) {
            return;
        }
        requireToken(bridgeToken, suppliedToken, "MT5 bridge");
    }

    public void requireOperatorToken(String suppliedToken) {
        if (localTrustEnabled && isLoopbackRequest()) {
            return;
        }
        requireToken(operatorToken, suppliedToken, "operator");
    }

    public boolean isValidOperatorToken(String suppliedToken) {
        if (localTrustEnabled && isLoopbackRequest()) {
            return true;
        }
        return isValidToken(operatorToken, suppliedToken);
    }

    public boolean isOperatorTokenConfigured() {
        return operatorToken != null && !operatorToken.isBlank();
    }

    /**
     * Local service-to-service trust: requests originating from this machine
     * (the MT5 EA and the local Angular dev server proxy) are authenticated
     * without a shared secret. Remote callers still require the configured
     * tokens. Disable with forexbot.security.local-trust-enabled=false for any
     * non-loopback deployment.
     */
    private boolean isLoopbackRequest() {
        if (!localTrustEnabled) {
            return false;
        }
        ServletRequestAttributes attributes =
                (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attributes == null) {
            return false;
        }
        HttpServletRequest request = attributes.getRequest();
        String remote = request.getRemoteAddr();
        if (remote == null) {
            return false;
        }
        if ("127.0.0.1".equals(remote) || "0:0:0:0:0:0:0:1".equals(remote)
                || "::1".equals(remote)) {
            return true;
        }
        try {
            return InetAddress.getByName(remote).isLoopbackAddress();
        } catch (Exception ex) {
            return false;
        }
    }

    private void requireToken(String expected, String supplied, String principal) {
        if (expected == null || expected.isBlank()) {
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE, principal + " authentication is not configured");
        }
        if (!isValidToken(expected, supplied)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid " + principal + " token");
        }
    }

    private boolean isValidToken(String expected, String supplied) {
        return expected != null && !expected.isBlank()
                && supplied != null
                && MessageDigest.isEqual(
                        expected.getBytes(StandardCharsets.UTF_8),
                        supplied.getBytes(StandardCharsets.UTF_8));
    }
}
