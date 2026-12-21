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
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Trading Economics official economic-calendar API.
 * Endpoint: GET https://api.tradingeconomics.com/calendar
 * Auth: "c" query param formatted as client:secret (guest access supported
 * with limited fields). Fields mapped: Date, Reference, Country, Event,
 * Category, Source, Actual, Previous, Consensus, TEForecast, URL, Importance
 * (0=holiday,1=low,2=medium,3=high). Dates are returned in the exchange
 * timezone and normalized to UTC instants.
 */
@Component
public class TradingEconomicsNewsProvider implements NewsProviderAdapter {
    private static final DateTimeFormatter EXCHANGE_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneOffset.UTC);

    private final String client;
    private final String secret;
    private final boolean guest;
    private final long timeoutMillis;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();

    public TradingEconomicsNewsProvider(
            @Value("${forexbot.news.providers.trading-economics.client:}") String client,
            @Value("${forexbot.news.providers.trading-economics.secret:}") String secret,
            @Value("${forexbot.news.providers.trading-economics.guest:true}") boolean guest,
            @Value("${forexbot.news.providers.trading-economics.timeout-ms:10000}") long timeoutMillis) {
        this.client = client;
        this.secret = secret;
        this.guest = guest;
        this.timeoutMillis = timeoutMillis;
    }

    @Override public String name() { return "trading-economics"; }

    @Override
    public boolean isConfigured() {
        return guest || (client != null && !client.isBlank()
                && secret != null && !secret.isBlank());
    }

    @Override
    public String statusDetail() {
        if (!isConfigured()) {
            return "NOT_CONFIGURED: set trading-economics client/secret or enable guest access";
        }
        return guest && (client == null || client.isBlank())
                ? "GUEST access (limited fields; guest:guest credentials)"
                : "AUTHENTICATED client credentials configured";
    }

    @Override
    public List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException {
        String credentials = (client == null || client.isBlank()
                || secret == null || secret.isBlank())
                ? "guest:guest" : client.trim() + ":" + secret.trim();
        String url = "https://api.tradingeconomics.com/calendar"
                + "?c=" + URLEncoder.encode(credentials, StandardCharsets.UTF_8)
                + "&f=json"
                + "&r=0";
        try {
            HttpResponse<String> response = httpClient.send(
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofMillis(timeoutMillis))
                            .header("Accept", "application/json")
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                throw new ProviderFetchException(
                        "Trading Economics authentication failed (HTTP " + response.statusCode() + ")",
                        response.statusCode());
            }
            if (response.statusCode() == 429) {
                throw new ProviderFetchException("Trading Economics rate limit (HTTP 429)", 429);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ProviderFetchException(
                        "Trading Economics returned HTTP " + response.statusCode(),
                        response.statusCode());
            }
            JsonNode root = mapper.readTree(response.body());
            if (!root.isArray()) {
                throw new ProviderFetchException("Trading Economics payload is not an array");
            }
            List<NewsEventRequest> events = new ArrayList<>();
            for (JsonNode node : root) {
                NewsEventRequest event = map(node);
                if (event != null) {
                    events.add(event);
                }
            }
            return events;
        } catch (ProviderFetchException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ProviderFetchException("Trading Economics request failed: " + ex.getMessage());
        }
    }

    /** Package-visible for unit tests. */
    NewsEventRequest map(JsonNode node) {
        String eventName = text(node, "Event");
        String dateText = text(node, "Date");
        Instant scheduledAt = dateText == null ? null : parseExchangeTime(dateText);
        if (eventName == null || scheduledAt == null) {
            return null;
        }
        int importance = node.path("Importance").asInt(-1);
        String impact = importance >= 3 ? "HIGH" : importance == 2 ? "MEDIUM"
                : importance == 1 ? "LOW" : "LOW";
        String country = text(node, "Country");
        String currency = currencyForCountry(country);
        String sourceUrl = text(node, "URL");
        return new NewsEventRequest(
                "trading-economics",
                "te-" + scheduledAt.toEpochMilli() + "-" + eventName.hashCode(),
                eventName,
                text(node, "Category"),
                currency,
                country,
                eventName,
                text(node, "Category"),
                impact,
                text(node, "Previous"),
                text(node, "Consensus") != null ? text(node, "Consensus") : text(node, "TEForecast"),
                text(node, "Actual"),
                text(node, "Revision"),
                scheduledAt,
                scheduledAt,
                sourceUrl);
    }

    static Instant parseExchangeTime(String value) {
        try {
            return java.time.LocalDateTime.parse(value.trim(),
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"))
                    .toInstant(ZoneOffset.UTC);
        } catch (Exception ex) {
            try {
                return Instant.parse(value.trim());
            } catch (Exception ex2) {
                return null;
            }
        }
    }

    private String currencyForCountry(String country) {
        if (country == null) {
            return null;
        }
        return switch (country.trim().toUpperCase()) {
            case "UNITED STATES", "US", "USA" -> "USD";
            case "EUROPEAN UNION", "EURO AREA", "EU" -> "EUR";
            case "UNITED KINGDOM", "UK", "GB", "GBR" -> "GBP";
            case "JAPAN", "JP", "JPN" -> "JPY";
            case "SWITZERLAND", "CH", "CHE" -> "CHF";
            case "AUSTRALIA", "AU", "AUS" -> "AUD";
            case "CANADA", "CA", "CAN" -> "CAD";
            case "NEW ZEALAND", "NZ", "NZL" -> "NZD";
            default -> null;
        };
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
