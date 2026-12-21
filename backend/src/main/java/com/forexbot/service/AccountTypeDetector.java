package com.forexbot.service;

import org.springframework.stereotype.Component;

@Component
public class AccountTypeDetector {
    public String detect(Integer tradeMode, String reportedType) {
        if (tradeMode != null) {
            return switch (tradeMode) {
                case 0 -> "DEMO";
                case 1 -> "CONTEST";
                case 2 -> "LIVE";
                default -> "UNKNOWN";
            };
        }
        if (reportedType == null) {
            return "UNKNOWN";
        }
        String normalized = reportedType.trim().toUpperCase();
        return normalized.equals("DEMO") || normalized.equals("LIVE")
                ? normalized
                : "UNKNOWN";
    }
}
