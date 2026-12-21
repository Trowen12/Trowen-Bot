package com.forexbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.dto.NewsEventRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * Polls a configured external economic-calendar/news provider and ingests the
 * returned events through {@link NewsEventService}. When no provider URL is
 * configured the poller is a no-op and the feed honestly reports UNAVAILABLE.
 *
 * Expected provider payload (JSON):
 * <pre>{"events":[{"source":"...","externalId":"...","headline":"...",
 *   "body":"...","affectedCurrencies":"USD,EUR","country":"US",
 *   "eventName":"...","eventCategory":"...","impactLevel":"HIGH",
 *   "previousValue":"...","forecastValue":"...","actualValue":"...",
 *   "revisedPreviousValue":"...","publishedAt":"2026-01-01T12:30:00Z",
 *   "dataAsOf":"...","sourceUrl":"..."}]}</pre>
 * A top-level JSON array of the same objects is also accepted. Timestamps may be
 * ISO-8601 instants or epoch seconds/milliseconds. Events without a usable
 * externalId, headline or publishedAt are skipped and counted as rejected.
 */
@Component
public class NewsProviderPoller {
    private static final Logger log = LoggerFactory.getLogger(NewsProviderPoller.class);
    private static final int MAX_EVENTS_PER_POLL = 500;

    private final String providerUrl;
    private final String providerToken;
    private final long timeoutMillis;
    private final NewsEventService newsEventService;
    private final NewsProviderState state;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public NewsProviderPoller(
            @Value("${forexbot.news.provider-url:}") String providerUrl,
            @Value("${forexbot.news.provider-token:}") String providerToken,
            @Value("${forexbot.news.provider-timeout-ms:10000}") long timeoutMillis,
            NewsEventService newsEventService,
            NewsProviderState state) {
        this.providerUrl = providerUrl;
        this.providerToken = providerToken;
        this.timeoutMillis = timeoutMillis;
        this.newsEventService = newsEventService;
        this.state = state;
    }

    @Scheduled(
            fixedDelayString = "${forexbot.news.provider-poll-ms:300000}",
            initialDelayString = "${forexbot.news.provider-poll-initial-delay-ms:30000}")
    public void poll() {
        Instant now = Instant.now();
        if (providerUrl == null || providerUrl.isBlank()) {
            state.recordDisabled(now);
            return;
        }
        try {
            List<NewsEventRequest> events = fetchEvents();
            int ingested = 0;
            for (NewsEventRequest event : events) {
                try {
                    newsEventService.ingest(event);
                    ingested++;
                } catch (RuntimeException ex) {
                    log.warn("News provider event {} could not be ingested: {}",
                            event.externalId(), ex.getMessage());
                }
            }
            state.recordSuccess(ingested, now);
            log.info("News provider poll completed: {} event(s) ingested", ingested);
        } catch (Exception ex) {
            state.recordFailure(ex.getMessage(), now);
            log.warn("News provider poll failed: {}", ex.getMessage());
        }
    }

    private List<NewsEventRequest> fetchEvents() throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(providerUrl))
                .timeout(Duration.ofMillis(timeoutMillis))
                .header("Accept", "application/json");
        if (providerToken != null && !providerToken.isBlank()) {
            request.header("Authorization", "Bearer " + providerToken.trim());
        }
        HttpResponse<String> response = httpClient.send(
                request.GET().build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IllegalStateException(
                    "Provider returned HTTP " + response.statusCode());
        }
        JsonNode root = mapper.readTree(response.body());
        JsonNode eventsNode = root.isArray() ? root : root.get("events");
        if (eventsNode == null || !eventsNode.isArray()) {
            throw new IllegalStateException("Provider payload has no events array");
        }
        List<NewsEventRequest> events = new ArrayList<>();
        int rejected = 0;
        for (JsonNode node : eventsNode) {
            if (events.size() >= MAX_EVENTS_PER_POLL) {
                break;
            }
            NewsEventRequest event = toRequest(node);
            if (event == null) {
                rejected++;
            } else {
                events.add(event);
            }
        }
        if (rejected > 0) {
            log.debug("News provider poll skipped {} malformed event(s)", rejected);
        }
        return events;
    }

    private NewsEventRequest toRequest(JsonNode node) {
        String externalId = text(node, "externalId");
        String headline = text(node, "headline");
        Instant publishedAt = instant(node, "publishedAt");
        if (externalId == null || headline == null || publishedAt == null) {
            return null;
        }
        return new NewsEventRequest(
                orDefault(text(node, "source"), "external-provider"),
                externalId,
                headline,
                text(node, "body"),
                text(node, "affectedCurrencies"),
                text(node, "country"),
                text(node, "eventName"),
                text(node, "eventCategory"),
                text(node, "impactLevel"),
                text(node, "previousValue"),
                text(node, "forecastValue"),
                text(node, "actualValue"),
                text(node, "revisedPreviousValue"),
                publishedAt,
                instant(node, "dataAsOf"),
                text(node, "sourceUrl"));
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.isTextual() ? value.asText() : value.toString();
        return text == null || text.isBlank() ? null : text.trim();
    }

    private String orDefault(String value, String fallback) {
        return value == null ? fallback : value;
    }

    private Instant instant(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isNumber()) {
            long epoch = value.asLong();
            // Heuristic: values below ~1e12 are epoch seconds, above are millis.
            return epoch < 1_000_000_000_000L
                    ? Instant.ofEpochSecond(epoch)
                    : Instant.ofEpochMilli(epoch);
        }
        try {
            return Instant.parse(value.asText().trim());
        } catch (DateTimeParseException | IllegalArgumentException ex) {
            return null;
        }
    }
}
