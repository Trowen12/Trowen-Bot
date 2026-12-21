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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Marketaux free-tier adapter. Free plan: 100 requests/day, small page sizes.
 * Endpoint: GET https://api.marketaux.com/v1/news/all?api_token=KEY&language=en
 *           &limit=3&filter_entities=...&countries=...
 * Tracks daily usage in memory and refuses requests once the configured daily
 * limit is reached, reporting QUOTA_EXCEEDED rather than silently failing.
 * Articles are stored as headlines/summaries only (no full-text scraping).
 */
@Component
public class MarketauxNewsProvider implements NewsProviderAdapter {
    private static final String ENDPOINT = "https://api.marketaux.com/v1/news/all";

    private final String apiKey;
    private final int dailyLimit;
    private final boolean enabled;
    private final long timeoutMillis;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).build();
    final AtomicInteger requestsToday = new AtomicInteger();
    private final AtomicReference<LocalDate> usageDate = new AtomicReference<>(LocalDate.now());

    public MarketauxNewsProvider(
            @Value("${forexbot.news.providers.marketaux.api-key:}") String apiKey,
            @Value("${forexbot.news.providers.marketaux.daily-request-limit:100}") int dailyLimit,
            @Value("${forexbot.news.providers.marketaux.enabled:true}") boolean enabled,
            @Value("${forexbot.news.providers.marketaux.timeout-ms:10000}") long timeoutMillis) {
        this.apiKey = apiKey;
        this.dailyLimit = Math.max(1, dailyLimit);
        this.enabled = enabled;
        this.timeoutMillis = timeoutMillis;
    }

    @Override public String name() { return "marketaux"; }

    @Override
    public boolean isConfigured() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }

    @Override
    public String statusDetail() {
        if (!enabled) {
            return "DISABLED via MARKETAUX_ENABLED=false";
        }
        if (apiKey == null || apiKey.isBlank()) {
            return "NOT_CONFIGURED: set MARKETAUX_API_KEY (free tier: 100 req/day)";
        }
        return "Free tier; " + requestsUsedToday() + "/" + dailyLimit + " requests used today";
    }

    int requestsUsedToday() {
        LocalDate today = LocalDate.now();
        if (!usageDate.get().equals(today)) {
            usageDate.set(today);
            requestsToday.set(0);
        }
        return requestsToday.get();
    }

    @Override
    public List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException {
        if (!isConfigured()) {
            return List.of();
        }
        if (requestsUsedToday() >= dailyLimit) {
            throw new ProviderFetchException(
                    "QUOTA_EXCEEDED: Marketaux free-tier daily limit (" + dailyLimit
                            + " requests) reached; polling suspended until tomorrow");
        }
        String entities = URLEncoder.encode(
                "Federal Reserve,ECB,BOE,BOJ,RBA,RBNZ,BOC,SNB,inflation,"
                        + "interest rate,CPI,NFP",
                StandardCharsets.UTF_8);
        String url = ENDPOINT
                + "?api_token=" + URLEncoder.encode(apiKey.trim(), StandardCharsets.UTF_8)
                + "&language=en&limit=3&filter_entities=" + entities;
        try {
            requestsToday.incrementAndGet();
            HttpResponse<String> response = httpClient.send(
                    HttpRequest.newBuilder(URI.create(url))
                            .timeout(Duration.ofMillis(timeoutMillis))
                            .header("Accept", "application/json")
                            .GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                throw new ProviderFetchException(
                        "Marketaux authentication failed (HTTP " + response.statusCode() + ")",
                        response.statusCode());
            }
            if (response.statusCode() == 429) {
                throw new ProviderFetchException("Marketaux rate limit (HTTP 429)", 429);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ProviderFetchException(
                        "Marketaux returned HTTP " + response.statusCode(), response.statusCode());
            }
            JsonNode root = mapper.readTree(response.body());
            JsonNode articles = root.get("data");
            if (articles == null || !articles.isArray()) {
                throw new ProviderFetchException("Marketaux payload has no data array");
            }
            List<NewsEventRequest> result = new ArrayList<>();
            for (JsonNode node : articles) {
                NewsEventRequest event = map(node);
                if (event != null) {
                    result.add(event);
                }
            }
            return result;
        } catch (ProviderFetchException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ProviderFetchException("Marketaux request failed: " + ex.getMessage());
        }
    }

    /** Package-visible for tests. */
    NewsEventRequest map(JsonNode node) {
        String title = text(node, "title");
        Instant publishedAt = epochInstant(node.get("publishedAt"));
        if (title == null || publishedAt == null) {
            return null;
        }
        JsonNode entities = node.get("entities");
        String symbol = entities != null && entities.isArray() && !entities.isEmpty()
                ? entities.get(0).path("symbol").asText(null) : null;
        String country = entities != null && entities.isArray() && !entities.isEmpty()
                ? entities.get(0).path("country").asText(null) : null;
        return new NewsEventRequest(
                "marketaux",
                "maux-" + node.path("uuid").asText(title + publishedAt.toEpochMilli()),
                title,
                text(node, "description"),
                symbol,
                country,
                title,
                "MARKET_NEWS",
                null,
                null, null, null, null,
                publishedAt,
                publishedAt,
                text(node, "url"));
    }

    private Instant epochInstant(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        try {
            if (value.isNumber()) {
                long epoch = value.asLong();
                return epoch < 1_000_000_000_000L
                        ? Instant.ofEpochSecond(epoch) : Instant.ofEpochMilli(epoch);
            }
            return Instant.parse(value.asText().trim());
        } catch (Exception ex) {
            return null;
        }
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
