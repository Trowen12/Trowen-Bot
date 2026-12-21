package com.forexbot.service;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PositionManagementScheduler {
    private final PositionManagementService managementService;

    public PositionManagementScheduler(PositionManagementService managementService) {
        this.managementService = managementService;
    }

    @Scheduled(fixedDelayString = "${forexbot.management.scan-delay-ms:30000}",
            initialDelayString = "${forexbot.management.initial-delay-ms:45000}")
    public void managePositions() {
        managementService.manageActiveAccount();
    }
}
