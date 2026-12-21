package com.forexbot.service.news;

import com.forexbot.service.NewsEventService;
import com.forexbot.service.NewsProviderState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orchestrates all configured {@link NewsProviderAdapter}s. Each provider is
 * polled on its own schedule with isolated failure handling: one provider's
 * outage never affects the others and never crashes the backend. Per-provider
 * health (last success, last error, ingested count) is kept in memory and
 * mirrored into {@code news_provider_syncs} for durability.
 */
@Component
public class NewsIntelligencePoller {
    private static final Logger log = LoggerFactory.getLogger(NewsIntelligencePoller.class);

    private final List<NewsProviderAdapter> adapters;
    private final NewsEventService newsEventService;
    private final NewsProviderState aggregateState;
    private final com.forexbot.service.news.NewsProviderSyncService syncService;
    private final Map<String, ProviderHealth> health = new ConcurrentHashMap<>();

    public NewsIntelligencePoller(List<NewsProviderAdapter> adapters,
                                  NewsEventService newsEventService,
                                  NewsProviderState aggregateState,
                                  com.forexbot.service.news.NewsProviderSyncService syncService) {
        this.adapters = adapters;
        this.newsEventService = newsEventService;
        this.aggregateState = aggregateState;
        this.syncService = syncService;
    }

    @Scheduled(fixedDelayString = "${forexbot.news.intelligence-poll-ms:300000}",
            initialDelayString = "${forexbot.news.intelligence-poll-initial-ms:45000}")
    public void pollAll() {
        Instant now = Instant.now();
        Instant from = now.minus(2, ChronoUnit.DAYS);
        Instant to = now.plus(7, ChronoUnit.DAYS);
        int totalIngested = 0;
        boolean anyConfigured = false;
        boolean anySuccess = false;
        for (NewsProviderAdapter adapter : adapters) {
            if (!adapter.isConfigured()) {
                health.put(adapter.name(), new ProviderHealth(
                        "NOT_CONFIGURED", adapter.statusDetail(), null, null, 0));
                continue;
            }
            anyConfigured = true;
            try {
                List<com.forexbot.dto.NewsEventRequest> events = adapter.fetch(from, to);
                int ingested = 0;
                for (var event : events) {
                    try {
                        newsEventService.ingest(event);
                        ingested++;
                    } catch (RuntimeException ex) {
                        log.debug("News event {} from {} rejected: {}",
                                event.externalId(), adapter.name(), ex.getMessage());
                    }
                }
                health.put(adapter.name(), new ProviderHealth(
                        "HEALTHY", adapter.statusDetail(), now, null, ingested));
                syncService.record(adapter.name(), "SUCCESS", ingested, null, now);
                totalIngested += ingested;
                anySuccess = true;
            } catch (NewsProviderAdapter.ProviderFetchException ex) {
                String status = ex.httpStatus() == 401 || ex.httpStatus() == 403
                        ? "AUTH_ERROR" : ex.httpStatus() == 429 ? "RATE_LIMITED" : "FAILED";
                health.put(adapter.name(), new ProviderHealth(
                        status, adapter.statusDetail(), null, ex.getMessage(), 0));
                syncService.record(adapter.name(), status, 0, ex.getMessage(), now);
                log.warn("News provider {} failed: {}", adapter.name(), ex.getMessage());
            } catch (Exception ex) {
                health.put(adapter.name(), new ProviderHealth(
                        "FAILED", adapter.statusDetail(), null, ex.getMessage(), 0));
                syncService.record(adapter.name(), "FAILED", 0, ex.getMessage(), now);
                log.warn("News provider {} failed unexpectedly: {}", adapter.name(), ex.getMessage());
            }
        }
        if (anySuccess) {
            aggregateState.recordSuccess(totalIngested, now);
        } else if (anyConfigured) {
            aggregateState.recordFailure("All configured news providers failed", now);
        } else {
            aggregateState.recordDisabled(now);
        }
    }

    public Map<String, ProviderHealth> providerHealth() {
        Map<String, ProviderHealth> copy = new LinkedHashMap<>();
        for (NewsProviderAdapter adapter : adapters) {
            copy.put(adapter.name(), health.getOrDefault(adapter.name(),
                    new ProviderHealth(
                            adapter.isConfigured() ? "PENDING" : "NOT_CONFIGURED",
                            adapter.statusDetail(), null, null, 0)));
        }
        return Map.copyOf(copy);
    }

    public record ProviderHealth(String status, String detail,
                                 Instant lastSuccessAt, String lastError, int ingested) {}
}
