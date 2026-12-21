package com.forexbot.service.news;

import com.forexbot.dto.NewsEventRequest;

import java.time.Instant;
import java.util.List;

/**
 * A single economic-calendar/news provider adapter. Implementations must map
 * the provider's real API contract into {@link NewsEventRequest} records and
 * must never invent events, timestamps or values. A provider that is not
 * configured or whose subscription rejects the request reports that status
 * honestly via {@link #fetch} throwing or returning an empty list with a
 * recorded health status.
 */
public interface NewsProviderAdapter {
    /** Stable provider key, e.g. "trading-economics". */
    String name();

    /** Whether credentials/configuration are present. */
    boolean isConfigured();

    /** Human-readable configuration/subscription status for dashboards. */
    String statusDetail();

    /**
     * Fetch events for the given UTC window. Returns normalized requests.
     * Throws {@link ProviderFetchException} on HTTP/auth/rate-limit/parse
     * failures so the orchestrator can record health without crashing.
     */
    List<NewsEventRequest> fetch(Instant from, Instant to) throws ProviderFetchException;

    class ProviderFetchException extends Exception {
        private final int httpStatus;
        public ProviderFetchException(String message) { this(message, -1); }
        public ProviderFetchException(String message, int httpStatus) {
            super(message); this.httpStatus = httpStatus;
        }
        public int httpStatus() { return httpStatus; }
    }
}
