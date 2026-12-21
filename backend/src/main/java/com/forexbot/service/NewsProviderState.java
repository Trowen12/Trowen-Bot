package com.forexbot.service;

import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Volatile health state of the configured external news provider poller.
 * Shared between {@link NewsProviderPoller} and {@link NewsEventService} so the
 * feed status endpoint can report real provider health instead of guessing.
 */
@Component
public class NewsProviderState {
    private volatile Instant lastPollAt;
    private volatile String lastPollStatus = "NEVER_RUN";
    private volatile String lastPollError;
    private volatile int lastIngestedCount;

    public Instant getLastPollAt() { return lastPollAt; }
    public String getLastPollStatus() { return lastPollStatus; }
    public String getLastPollError() { return lastPollError; }
    public int getLastIngestedCount() { return lastIngestedCount; }

    public void recordSuccess(int ingested, Instant at) {
        this.lastPollAt = at;
        this.lastPollStatus = "SUCCESS";
        this.lastPollError = null;
        this.lastIngestedCount = ingested;
    }

    public void recordFailure(String error, Instant at) {
        this.lastPollAt = at;
        this.lastPollStatus = "FAILED";
        this.lastPollError = error == null ? "unknown provider error" : error;
    }

    public void recordDisabled(Instant at) {
        this.lastPollAt = at;
        this.lastPollStatus = "DISABLED";
        this.lastPollError = null;
        this.lastIngestedCount = 0;
    }
}
