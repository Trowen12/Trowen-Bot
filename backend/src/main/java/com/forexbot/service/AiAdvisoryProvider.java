package com.forexbot.service;

import com.forexbot.service.TechnicalIndicatorService.Analysis;

import java.util.List;
import java.util.Map;

public interface AiAdvisoryProvider {
    Advisory assess(String symbol, Map<String, Analysis> marketContext);

    /** Provider health for dashboards: configured, last call, latency, error. */
    default ProviderHealth health() {
        return new ProviderHealth("UNAVAILABLE", null, null, null, null);
    }

    /** Recent persisted advisories, newest first. Empty when unsupported. */
    default List<AdvisoryRecord> recentAdvisories() {
        return List.of();
    }

    record Advisory(String status, String summary) {}

    record ProviderHealth(
            String status,
            String provider,
            String model,
            Long lastLatencyMs,
            String lastError) {}

    record AdvisoryRecord(
            String symbol,
            String status,
            String provider,
            String model,
            Long latencyMs,
            String summary,
            String createdAt) {}
}
