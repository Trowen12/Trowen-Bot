package com.forexbot.service.news;

import com.forexbot.dto.NewsEventRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * FXNewsBias currency-sentiment adapter placeholder. Sentiment is a separate
 * advisory input and is never treated as live data: the documented feed is
 * delayed and rate-limited, so without a verified contract the provider
 * reports NOT_CONFIGURED/RESTRICTED honestly.
 */
@Component
public class FxNewsBiasNewsProvider implements NewsProviderAdapter {
    private final String apiKey;

    public FxNewsBiasNewsProvider(
            @Value("${forexbot.news.providers.fxnewsbias.api-key:}") String apiKey) {
        this.apiKey = apiKey;
    }

    @Override public String name() { return "fxnewsbias"; }
    @Override public boolean isConfigured() { return apiKey != null && !apiKey.isBlank(); }
    @Override public String statusDetail() {
        return isConfigured()
                ? "RESTRICTED: sentiment feed is delayed; adapter not enabled without verified contract"
                : "NOT_CONFIGURED: set FXNEWSBIAS_API_KEY";
    }

    @Override
    public List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException {
        if (!isConfigured()) {
            return List.of();
        }
        throw new ProviderFetchException(
                "RESTRICTED: FXNewsBias sentiment is delayed data; not ingested as live news");
    }
}
