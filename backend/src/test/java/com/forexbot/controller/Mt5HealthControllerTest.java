package com.forexbot.controller;

import com.forexbot.config.ExecutionBridgeAuthenticator;
import com.forexbot.service.BotControlService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Mt5HealthControllerTest {
    @Test
    void reportsActualModeAndOperatorAuthenticationConfiguration() {
        Mt5HealthController controller = new Mt5HealthController(
                new ExecutionBridgeAuthenticator("bridge-secret", "operator-secret"),
                new BotControlService());

        var response = controller.health();

        assertEquals("MONITOR_ONLY", response.mode());
        assertTrue(response.operatorAuthenticationRequired());
        assertTrue(response.operatorAuthenticationConfigured());
    }
}
