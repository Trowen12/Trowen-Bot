package com.forexbot.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionBridgeAuthenticatorTest {
    @Test
    void missingBridgeSecretFailsClosed() {
        ExecutionBridgeAuthenticator authenticator = new ExecutionBridgeAuthenticator("", "");

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class, () -> authenticator.requireBridgeToken("anything"));

        assertEquals(503, exception.getStatusCode().value());
    }

    @Test
    void rejectsWrongSecretAndAcceptsExactConfiguredSecret() {
        ExecutionBridgeAuthenticator authenticator =
                new ExecutionBridgeAuthenticator("bridge-secret", "operator-secret");

        assertThrows(ResponseStatusException.class,
                () -> authenticator.requireBridgeToken("wrong"));
        authenticator.requireBridgeToken("bridge-secret");
        authenticator.requireOperatorToken("operator-secret");
        assertTrue(authenticator.isValidOperatorToken("operator-secret"));
        assertFalse(authenticator.isValidOperatorToken("wrong"));
        assertFalse(authenticator.isValidOperatorToken(null));
    }
}
