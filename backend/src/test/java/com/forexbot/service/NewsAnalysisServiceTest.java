package com.forexbot.service;

import com.forexbot.config.RiskPolicyProperties;
import com.forexbot.entity.NewsEvent;
import com.forexbot.repository.NewsEventRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class NewsAnalysisServiceTest {
    @Test
    void unavailableNewsBlocksNewEntriesByDefault() {
        NewsEventRepository repository = mock(NewsEventRepository.class);
        NewsEventService feed = new NewsEventService(
                repository, mock(com.forexbot.repository.NewsEventObservationRepository.class),
                new NewsProviderState(),
                "", 3600);
        NewsAnalysisService service = new NewsAnalysisService(repository, feed, policy(true));

        var assessment = service.assess("EURUSD", Instant.now());

        assertFalse(assessment.permitsNewEntry());
        assertEquals("UNAVAILABLE", assessment.status());
    }

    @Test
    void highImpactEventForEitherPairCurrencyRestrictsTheEntryWindow() {
        NewsEventRepository repository = mock(NewsEventRepository.class);
        NewsEvent freshness = new NewsEvent();
        freshness.setDataAsOf(Instant.now());
        when(repository.findTopByDataAsOfNotNullOrderByDataAsOfDesc())
                .thenReturn(Optional.of(freshness));
        NewsEvent event = new NewsEvent();
        event.setHeadline("Rate decision");
        event.setEventCategory("INTEREST_RATE");
        event.setImpactLevel("HIGH");
        event.setAffectedCurrencies("USD");
        event.setPublishedAt(Instant.now().plusSeconds(60));
        when(repository.findTop200ByPublishedAtBetweenOrderByPublishedAtAsc(any(), any()))
                .thenReturn(List.of(event));
        NewsEventService feed = new NewsEventService(
                repository, mock(com.forexbot.repository.NewsEventObservationRepository.class),
                new NewsProviderState(),
                "verified-ingestion", 3600);
        NewsAnalysisService service = new NewsAnalysisService(repository, feed, policy(true));

        var assessment = service.assess("EURUSD", Instant.now());

        assertFalse(assessment.permitsNewEntry());
        assertEquals(1, assessment.events().size());
    }

    private RiskPolicyProperties policy(boolean blockNews) {
        return new RiskPolicyProperties(
                new BigDecimal("0.0025"), new BigDecimal("2"), new BigDecimal("0.01"),
                new BigDecimal("0.05"), new BigDecimal("0.10"), 2,
                new BigDecimal("0.02"), new BigDecimal("3"),
                new BigDecimal("30"), new BigDecimal("5"),
                new BigDecimal("0.25"), 3, 120, 30, 15, 30, 30,
                3600, 30, 30, blockNews,
                new BigDecimal("0.50"), new BigDecimal("2.00"));
    }
}
