package com.forexbot.service;

import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.entity.NewsEvent;
import com.forexbot.repository.NewsEventRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class NewsAnalysisService {
    private static final Set<String> RESTRICTIVE_IMPACTS =
            Set.of("HIGH", "HIGH IMPACT", "MEDIUM", "MEDIUM IMPACT", "3", "2");
    private final NewsEventRepository eventRepository;
    private final NewsEventService newsEventService;
    private final RiskPolicyProperties riskPolicy;

    public NewsAnalysisService(
            NewsEventRepository eventRepository,
            NewsEventService newsEventService,
            RiskPolicyProperties riskPolicy) {
        this.eventRepository = eventRepository;
        this.newsEventService = newsEventService;
        this.riskPolicy = riskPolicy;
    }

    public Assessment assess(String symbol, Instant now) {
        var feedStatus = newsEventService.status();
        boolean available = "AVAILABLE".equals(feedStatus.status());
        if (!available) {
            return new Assessment(
                    feedStatus.status(),
                    !riskPolicy.blockWhenNewsUnavailable(),
                    riskPolicy.blockWhenNewsUnavailable()
                            ? "New entries are restricted because recent verified news data is unavailable"
                            : "News feed is unavailable; configured policy permits analysis with elevated risk",
                    List.of());
        }

        Set<String> currencies = Set.of(symbol.substring(0, 3), symbol.substring(3, 6));
        Instant from = now.minusSeconds(riskPolicy.newsRestrictionBeforeMinutes() * 60);
        Instant to = now.plusSeconds(riskPolicy.newsRestrictionAfterMinutes() * 60);
        List<NewsEvent> relevant = eventRepository
                .findTop200ByPublishedAtBetweenOrderByPublishedAtAsc(from, to)
                .stream()
                .filter(event -> isRestrictiveImpact(event.getImpactLevel()))
                .filter(event -> affects(event.getAffectedCurrencies(), currencies))
                .toList();
        if (!relevant.isEmpty()) {
            return new Assessment(
                    "AVAILABLE",
                    false,
                    "High- or medium-impact event is inside the configured restriction window",
                    relevant.stream()
                            .map(event -> new EventSummary(
                                    event.getHeadline(),
                                    event.getEventCategory(),
                                    event.getImpactLevel(),
                                    event.getPublishedAt(),
                                    event.getAffectedCurrencies()))
                            .toList());
        }
        return new Assessment("AVAILABLE", true, "No relevant high-impact event is inside the restriction window", List.of());
    }

    private boolean isRestrictiveImpact(String impact) {
        return impact != null && RESTRICTIVE_IMPACTS.contains(impact.trim().toUpperCase(Locale.ROOT));
    }

    private boolean affects(String affectedCurrencies, Set<String> currencies) {
        if (affectedCurrencies == null || affectedCurrencies.isBlank()
                || affectedCurrencies.toUpperCase(Locale.ROOT).contains("GLOBAL")) {
            return true;
        }
        return Arrays.stream(affectedCurrencies.toUpperCase(Locale.ROOT).split("[,;|\\s]+"))
                .anyMatch(currencies::contains);
    }

    public record Assessment(
            String status,
            boolean permitsNewEntry,
            String explanation,
            List<EventSummary> events
    ) {}

    public record EventSummary(
            String headline,
            String category,
            String impactLevel,
            Instant publishedAt,
            String affectedCurrencies
    ) {}
}
