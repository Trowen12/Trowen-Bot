package com.forexbot.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class StrategyScanScheduler {
    private final StrategyOrchestrationService orchestrationService;

    public StrategyScanScheduler(StrategyOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    @Scheduled(fixedDelayString = "${forexbot.strategy.scan-delay-ms:30000}")
    public void scanActiveAccount() {
        orchestrationService.scanActiveAccount();
    }
}
