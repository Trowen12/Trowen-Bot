package com.forexbot.service.news;

import com.forexbot.dto.NewsEventRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * FXMacroData adapter placeholder with honest status. FXMacroData distributes
 * official-source macro releases primarily via CSV/API products whose terms
 * vary by tier; without a verified endpoint contract the provider reports
 * NOT_CONFIGURED rather than guessing a URL.
 */
@Component
public class FxMacroDataNewsProvider implements NewsProviderAdapter {
    private final String apiKey;

    public FxMacroDataNewsProvider(
            @Value("${forexbot.news.providers.fxmacrodata.api-key:}") String apiKey) {
        this.apiKey = apiKey;
    }

    @Override public String name() { return "fxmacrodata"; }
    @Override public boolean isConfigured() { return apiKey != null && !apiKey.isBlank(); }
    @Override public String statusDetail() {
        return isConfigured()
                ? "RESTRICTED: API key present but no verified free endpoint contract; adapter not enabled"
                : "NOT_CONFIGURED: set FXMACRODATA_API_KEY";
    }

    @Override
    public List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException {
        if (!isConfigured()) {
            return List.of();
        }
        throw new ProviderFetchException(
                "RESTRICTED: FXMacroData endpoint contract not verified for this tier");
    }
}
