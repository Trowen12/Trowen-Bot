package com.forexbot.service;

import com.forexbot.repository.NewsEventObservationRepository;
import com.forexbot.entity.NewsEvent;
import com.forexbot.repository.NewsEventRepository;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

class NewsEventServiceTest {
    @Test
    void reportsNewsUnavailableWhenNoProviderIsConfigured() {
        NewsEventService service = new NewsEventService(
                mock(NewsEventRepository.class),
                mock(NewsEventObservationRepository.class),
                new NewsProviderState(),
                "",
                3600
        );

        var status = service.status();

        assertEquals("UNAVAILABLE", status.status());
        assertEquals("none", status.provider());
        org.junit.jupiter.api.Assertions.assertTrue(
                status.message().contains("do not generate news-based signals"));
    }

    @Test
    void doesNotClaimAnUnverifiedProviderIsWorking() {
        NewsEventService service = new NewsEventService(
                mock(NewsEventRepository.class),
                mock(NewsEventObservationRepository.class),
                new NewsProviderState(),
                "https://provider.invalid/feed",
                3600
        );

        assertEquals("CONFIGURED_NOT_VERIFIED", service.status().status());
    }

    @Test
    void reportsProviderAvailableOnlyAfterRecentIngestion() {
        var repository = mock(NewsEventRepository.class);
        NewsEvent event = new NewsEvent();
        event.setDataAsOf(Instant.now());
        when(repository.findTopByDataAsOfNotNullOrderByDataAsOfDesc())
                .thenReturn(Optional.of(event));
        NewsEventService service = new NewsEventService(
                repository, mock(NewsEventObservationRepository.class),
                new NewsProviderState(),
                "provider-feed", 3600);

        assertEquals("AVAILABLE", service.status().status());
    }

    @Test
    void doesNotExposeConfiguredProviderUrlOrEmbeddedCredentials() {
        var repository = mock(NewsEventRepository.class);
        NewsEvent event = new NewsEvent();
        event.setDataAsOf(Instant.now());
        when(repository.findTopByDataAsOfNotNullOrderByDataAsOfDesc())
                .thenReturn(Optional.of(event));
        NewsEventService service = new NewsEventService(
                repository, mock(NewsEventObservationRepository.class),
                new NewsProviderState(),
                "https://provider.invalid/feed?token=secret-value", 3600);

        var status = service.status();

        assertEquals("configured external feed", status.provider());
        org.junit.jupiter.api.Assertions.assertFalse(status.provider().contains("secret-value"));
    }

    @Test
    void marksOldIngestedProviderDataUnverified() {
        var repository = mock(NewsEventRepository.class);
        NewsEvent event = new NewsEvent();
        event.setDataAsOf(Instant.now().minusSeconds(7200));
        when(repository.findTopByDataAsOfNotNullOrderByDataAsOfDesc())
                .thenReturn(Optional.of(event));
        NewsEventService service = new NewsEventService(
                repository, mock(NewsEventObservationRepository.class),
                new NewsProviderState(),
                "provider-feed", 3600);

        assertEquals("CONFIGURED_NOT_VERIFIED", service.status().status());
    }
}
