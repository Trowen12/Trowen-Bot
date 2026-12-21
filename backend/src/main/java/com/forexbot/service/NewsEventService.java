package com.forexbot.service;

import com.forexbot.dto.NewsEventRequest;
import com.forexbot.dto.NewsFeedStatus;
import com.forexbot.entity.NewsEvent;
import com.forexbot.entity.NewsEventObservation;
import com.forexbot.repository.NewsEventObservationRepository;
import com.forexbot.repository.NewsEventRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Service
public class NewsEventService {
    private final NewsEventRepository eventRepository;
    private final NewsEventObservationRepository observationRepository;
    private final NewsProviderState providerState;
    private final String providerUrl;
    private final long maximumAgeSeconds;

    public NewsEventService(NewsEventRepository eventRepository,
                            NewsEventObservationRepository observationRepository,
                            NewsProviderState providerState,
                            @Value("${forexbot.news.provider-url:}") String providerUrl,
                            @Value("${forexbot.risk.news-max-age-seconds:3600}") long maximumAgeSeconds) {
        this.eventRepository = eventRepository;
        this.observationRepository = observationRepository;
        this.providerState = providerState;
        this.providerUrl = providerUrl;
        this.maximumAgeSeconds = maximumAgeSeconds;
    }

    @Transactional
    public NewsEvent ingest(NewsEventRequest request) {
        Instant now = Instant.now();
        NewsEvent event = eventRepository
                .findBySourceAndExternalId(request.source(), request.externalId())
                .orElseGet(NewsEvent::new);
        boolean newEvent = event.getId() == null;
        event.setSource(request.source());
        event.setExternalId(request.externalId());
        event.setHeadline(request.headline());
        event.setBody(request.body());
        event.setAffectedCurrencies(request.affectedCurrencies());
        event.setCountry(request.country());
        event.setEventName(request.eventName());
        event.setEventCategory(request.eventCategory());
        event.setImpactLevel(request.impactLevel());
        event.setPreviousValue(request.previousValue());
        event.setForecastValue(request.forecastValue());
        event.setActualValue(request.actualValue());
        event.setRevisedPreviousValue(request.revisedPreviousValue());
        event.setPublishedAt(request.publishedAt());
        event.setDataAsOf(request.dataAsOf() == null ? now : request.dataAsOf());
        event.setSourceUrl(request.sourceUrl());
        event.setStatus("RECEIVED");
        if (newEvent) {
            event.setReceivedAt(now);
        }
        NewsEvent saved = eventRepository.save(event);

        NewsEventObservation observation = new NewsEventObservation();
        observation.setEventId(saved.getId());
        observation.setObservedAt(now);
        observation.setDataAsOf(saved.getDataAsOf());
        observation.setPreviousValue(request.previousValue());
        observation.setForecastValue(request.forecastValue());
        observation.setActualValue(request.actualValue());
        observation.setRevisedPreviousValue(request.revisedPreviousValue());
        observationRepository.save(observation);
        return saved;
    }

    @Transactional(readOnly = true)
    public List<NewsEvent> upcoming(Instant since) {
        return eventRepository.findTop200ByPublishedAtAfterOrderByPublishedAtAsc(since);
    }

    public NewsFeedStatus status() {
        // A provider counts as configured when either the legacy single-feed
        // URL is set OR the multi-provider poller has verified connectivity.
        boolean configured = (providerUrl != null && !providerUrl.isBlank())
                || "SUCCESS".equals(providerState.getLastPollStatus());
        Instant now = Instant.now();
        Instant latestDataAsOf = eventRepository.findTopByDataAsOfNotNullOrderByDataAsOfDesc()
                .map(NewsEvent::getDataAsOf)
                .orElse(null);
        boolean freshData = latestDataAsOf != null
                && !latestDataAsOf.isAfter(now.plusSeconds(30))
                && Duration.between(latestDataAsOf, now).toSeconds() <= maximumAgeSeconds;
        String pollStatus = providerState.getLastPollStatus();
        String pollError = providerState.getLastPollError();
        if (configured && freshData) {
            return new NewsFeedStatus(
                    "AVAILABLE",
                    "configured external feed",
                    "Recent provider event data has been ingested",
                    now,
                    providerState.getLastPollAt(),
                    pollStatus,
                    pollError);
        }
        if (configured && "SUCCESS".equals(pollStatus)) {
            return new NewsFeedStatus(
                    "DEGRADED",
                    "multi-provider news intelligence",
                    "News provider is reachable and polling, but no fresh event data is within the freshness window; news-based restrictions are limited",
                    now,
                    providerState.getLastPollAt(),
                    pollStatus,
                    pollError);
        }
        if (configured && "FAILED".equals(pollStatus)) {
            return new NewsFeedStatus(
                    "PROVIDER_ERROR",
                    "configured external feed",
                    "Provider poll failed: " + pollError
                            + "; do not generate news-based signals",
                    now,
                    providerState.getLastPollAt(),
                    pollStatus,
                    pollError);
        }
        return new NewsFeedStatus(
                configured ? "CONFIGURED_NOT_VERIFIED" : "UNAVAILABLE",
                configured ? "configured external feed" : "none",
                configured
                        ? "Provider is not verified by recent ingested event data"
                        : "No news provider is configured; do not generate news-based signals",
                now,
                providerState.getLastPollAt(),
                pollStatus,
                pollError
        );
    }
}
