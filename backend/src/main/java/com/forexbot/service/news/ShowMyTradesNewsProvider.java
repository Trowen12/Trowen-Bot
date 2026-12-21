package com.forexbot.service.news;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.dto.NewsEventRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * ShowMyTrades free public economic-calendar endpoint.
 * GET https://showmytrades.com/api/public/calendar/v1 — no API key required.
 * The endpoint returns upcoming calendar events; fields are mapped tolerantly
 * (title/name, currency, impact, unix timestamp, forecast/previous/actual)
 * because the public payload is undocumented. The provider honours the
 * service's ~15 minute cache guidance via its own poll interval and reports
 * empty-but-valid responses distinctly from errors.
 */
@Component
public class ShowMyTradesNewsProvider implements NewsProviderAdapter {
    private final boolean enabled;
    private final long timeoutMillis;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public ShowMyTradesNewsProvider(
            @Value("${forexbot.news.providers.showmytrades.enabled:true}") boolean enabled,
            @Value("${forexbot.news.providers.showmytrades.timeout-ms:10000}") long timeoutMillis) {
        this.enabled = enabled;
        this.timeoutMillis = timeoutMillis;
    }

    @Override public String name() { return "showmytrades"; }

    @Override
    public boolean isConfigured() { return enabled; }

    @Override
    public String statusDetail() {
        return enabled ? "Free public endpoint; no API key required"
                : "DISABLED via SHOWMYTRADES_ENABLED=false";
    }

    @Override
    public List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException {
        try {
            HttpResponse<String> response = httpClient.send(
                    HttpRequest.newBuilder(URI.create(
                                    "https://showmytrades.com/api/public/calendar/v1"))
                            .timeout(Duration.ofMillis(timeoutMillis))
                            .header("Accept", "application/json")
                            .header("User-Agent", "forexbot-news/1.0")
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ProviderFetchException(
                        "ShowMyTrades returned HTTP " + response.statusCode(),
                        response.statusCode());
            }
            JsonNode root = mapper.readTree(response.body());
            JsonNode events = root.isArray() ? root
                    : root.has("events") ? root.get("events")
                    : root.has("data") ? root.get("data") : null;
            if (events == null || !events.isArray()) {
                // HTTP 200 with an unusable body is a failure, not health.
                throw new ProviderFetchException(
                        "ShowMyTrades payload has no events array");
            }
            List<NewsEventRequest> result = new ArrayList<>();
            for (JsonNode node : events) {
                NewsEventRequest event = map(node);
                if (event != null) {
                    result.add(event);
                }
            }
            return result;
        } catch (ProviderFetchException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ProviderFetchException("ShowMyTrades request failed: " + ex.getMessage());
        }
    }

    /** Package-visible for tests. Tolerant mapping of the public payload. */
    NewsEventRequest map(JsonNode node) {
        String title = firstText(node, "title", "name", "event", "eventName");
        String currency = firstText(node, "currency", "currencies", "currencyCode");
        if (currency != null && currency.length() > 3) {
            currency = currency.substring(0, 3).toUpperCase();
        }
        Instant scheduledAt = firstInstant(node, "timestamp", "time", "date", "datetime", "scheduledAt");
        if (title == null || scheduledAt == null) {
            return null;
        }
        String impact = normalizeImpact(firstText(node, "impact", "importance", "impactLevel"));
        String country = firstText(node, "country", "countryCode");
        String sourceUrl = firstText(node, "url", "sourceUrl", "link");
        return new NewsEventRequest(
                "showmytrades",
                "smt-" + scheduledAt.toEpochMilli() + "-" + title.hashCode(),
                title,
                firstText(node, "description", "body", "summary"),
                currency,
                country,
                title,
                "ECONOMIC_CALENDAR",
                impact,
                firstText(node, "previous", "prev", "previousValue"),
                firstText(node, "forecast", "estimate", "consensus", "forecastValue"),
                firstText(node, "actual", "actualValue"),
                null,
                scheduledAt,
                scheduledAt,
                sourceUrl);
    }

    private String normalizeImpact(String raw) {
        if (raw == null) {
            return null;
        }
        String v = raw.trim().toUpperCase();
        return switch (v) {
            case "HIGH", "3", "MEDIUM-HIGH", "MODERATE" -> "HIGH";
            case "MEDIUM", "2", "MODERATE-LOW" -> "MEDIUM";
            case "LOW", "1", "HOLIDAY", "NONE", "0" -> "LOW";
            default -> v.length() <= 10 ? v : null;
        };
    }

    private String firstText(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull()) {
                continue;
            }
            String text;
            if (value.isArray() && !value.isEmpty()) {
                text = value.get(0).asText();
            } else {
                text = value.isTextual() ? value.asText() : value.toString();
            }
            if (text != null && !text.isBlank()) {
                return text.trim();
            }
        }
        return null;
    }

    private Instant firstInstant(JsonNode node, String... fields) {
        for (String field : fields) {
            JsonNode value = node.get(field);
            if (value == null || value.isNull()) {
                continue;
            }
            try {
                if (value.isNumber()) {
                    long epoch = value.asLong();
                    return epoch < 1_000_000_000_000L
                            ? Instant.ofEpochSecond(epoch) : Instant.ofEpochMilli(epoch);
                }
                String text = value.asText().trim();
                if (text.matches("\\d{9,13}")) {
                    long epoch = Long.parseLong(text);
                    return epoch < 1_000_000_000_000L
                            ? Instant.ofEpochSecond(epoch) : Instant.ofEpochMilli(epoch);
                }
                return Instant.parse(text);
            } catch (Exception ignored) {
                // try next field
            }
        }
        return null;
    }
}
