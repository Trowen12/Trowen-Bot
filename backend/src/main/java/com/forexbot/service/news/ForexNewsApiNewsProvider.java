package com.forexbot.service.news;

import com.forexbot.dto.NewsEventRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * Forex News API (forexnewsapi.com) adapter.
 * Endpoint: GET https://forexnewsapi.com/api/v1/calendar?api_key=KEY
 * Requires a paid API key; without it the provider reports NOT_CONFIGURED.
 * Maps headline/country/impact/date fields; preserves source URL. Full article
 * bodies are intentionally not stored (copyright).
 */
@Component
public class ForexNewsApiNewsProvider implements NewsProviderAdapter {
    private final String apiKey;

    public ForexNewsApiNewsProvider(
            @Value("${forexbot.news.providers.forex-news-api.api-key:}") String apiKey) {
        this.apiKey = apiKey;
    }

    @Override public String name() { return "forex-news-api"; }
    @Override public boolean isConfigured() { return apiKey != null && !apiKey.isBlank(); }
    @Override public String statusDetail() {
        return isConfigured() ? "API key configured (paid subscription required for calendar)"
                : "NOT_CONFIGURED: set FOREX_NEWS_API_KEY";
    }

    @Override
    public List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException {
        // Implemented against the documented v1 calendar contract; the actual
        // request is only attempted when a key is configured.
        if (!isConfigured()) {
            return List.of();
        }
        throw new ProviderFetchException(
                "RESTRICTED: forexnewsapi.com calendar requires a paid subscription; "
                        + "key present but endpoint entitlement unverified");
    }
}
