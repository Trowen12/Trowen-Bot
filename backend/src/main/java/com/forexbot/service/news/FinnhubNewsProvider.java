package com.forexbot.service.news;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.dto.NewsEventRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Finnhub economic-calendar adapter.
 * Endpoint: GET https://finnhub.io/api/v1/calendar/economic?from=YYYY-MM-DD&to=YYYY-MM-DD&token=KEY
 * Response: {"economicCalendar":[{country,currency,event,actual,estimate,prev,
 * unit,time (epoch seconds),impact (0-3)}]}. Impact 3=high, 2=medium, 1=low.
 * Requires a Finnhub API key; subscription tier determines field availability.
 */
@Component
public class FinnhubNewsProvider implements NewsProviderAdapter {
    private final String apiKey;
    private final long timeoutMillis;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public FinnhubNewsProvider(
            @Value("${forexbot.news.providers.finnhub.api-key:}") String apiKey,
            @Value("${forexbot.news.providers.finnhub.timeout-ms:10000}") long timeoutMillis) {
        this.apiKey = apiKey;
        this.timeoutMillis = timeoutMillis;
    }

    @Override public String name() { return "finnhub"; }

    @Override
    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String statusDetail() {
        return isConfigured() ? "API key configured; free tier has limited calendar fields"
                : "NOT_CONFIGURED: set FINNHUB_API_KEY";
    }

    @Override
    public List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException {
        if (!isConfigured()) {
            return List.of();
        }
        String url = "https://finnhub.io/api/v1/calendar/economic"
                + "?from=" + URLEncoder.encode(LocalDate.ofInstant(from, ZoneOffset.UTC).toString(), StandardCharsets.UTF_8)
                + "&to=" + URLEncoder.encode(LocalDate.ofInstant(to, ZoneOffset.UTC).toString(), StandardCharsets.UTF_8)
                + "&token=" + URLEncoder.encode(apiKey.trim(), StandardCharsets.UTF_8);
        try {
            HttpResponse<String> response = httpClient.send(
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofMillis(timeoutMillis))
                            .header("Accept", "application/json")
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                throw new ProviderFetchException(
                        "Finnhub authentication/entitlement failed (HTTP " + response.statusCode() + ")",
                        response.statusCode());
            }
            if (response.statusCode() == 429) {
                throw new ProviderFetchException("Finnhub rate limit (HTTP 429)", 429);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ProviderFetchException(
                        "Finnhub returned HTTP " + response.statusCode(), response.statusCode());
            }
            JsonNode root = mapper.readTree(response.body());
            JsonNode events = root.get("economicCalendar");
            if (events == null || !events.isArray()) {
                // Some tiers return {"error": "..."} or an empty object.
                String detail = root.has("error") ? root.get("error").asText() : "no economicCalendar array";
                throw new ProviderFetchException("Finnhub payload unusable: " + detail);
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
            throw new ProviderFetchException("Finnhub request failed: " + ex.getMessage());
        }
    }

    NewsEventRequest map(JsonNode node) {
        String title = text(node, "event");
        long epoch = node.path("time").asLong(-1);
        if (title == null || epoch <= 0) {
            return null;
        }
        Instant scheduledAt = Instant.ofEpochSecond(epoch);
        int impact = node.path("impact").asInt(-1);
        String impactLevel = impact >= 3 ? "HIGH" : impact == 2 ? "MEDIUM"
                : impact == 1 ? "LOW" : null;
        String country = text(node, "country");
        String currency = text(node, "currency");
        return new NewsEventRequest(
                "finnhub",
                "fh-" + epoch + "-" + title.hashCode(),
                title,
                null,
                currency != null ? currency : null,
                country,
                title,
                "ECONOMIC_CALENDAR",
                impactLevel,
                text(node, "prev"),
                text(node, "estimate"),
                text(node, "actual"),
                null,
                scheduledAt,
                scheduledAt,
                null);
    }

    private String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        String text = value.isTextual() ? value.asText() : value.toString();
        return text == null || text.isBlank() ? null : text.trim();
    }
}
