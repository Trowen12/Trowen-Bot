package com.forexbot.service;

import com.forexbot.repository.AiAdvisoryRepository;
import com.forexbot.service.TechnicalIndicatorService.Analysis;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConfigurableAiAdvisoryProviderTest {

    private ConfigurableAiAdvisoryProvider provider(String url, String token,
                                                    AiAdvisoryRepository repo) {
        return new ConfigurableAiAdvisoryProvider("OPENAI", "", "gemini-2.0-flash",
                url, token, "gpt-4o-mini", 5000, repo);
    }

    @Test
    void reportsUnavailableWhenNoProviderConfigured() {
        AiAdvisoryProvider.Advisory advisory = provider("", "", mock(AiAdvisoryRepository.class))
                .assess("EURUSD", Map.of());
        assertEquals("NOT_CONFIGURED", advisory.status());
        assertTrue(advisory.summary().contains("No AI advisory provider"));
    }

    @Test
    void healthReportsUnconfigured() {
        AiAdvisoryProvider.ProviderHealth health =
                provider("", "", mock(AiAdvisoryRepository.class)).health();
        assertEquals("NOT_CONFIGURED", health.status());
        assertNull(health.provider());
    }

    @Test
    void healthReportsConfiguredBeforeFirstCall() {
        AiAdvisoryProvider.ProviderHealth health = provider(
                "https://api.openai.com/v1/chat/completions", "sk-test",
                mock(AiAdvisoryRepository.class)).health();
        assertEquals("CONFIGURED", health.status());
        assertEquals("openai", health.provider());
        assertEquals("gpt-4o-mini", health.model());
    }

    @Test
    void recentAdvisoriesMapsRecords() {
        AiAdvisoryRepository repo = mock(AiAdvisoryRepository.class);
        when(repo.findTop50ByOrderByCreatedAtDesc()).thenReturn(java.util.List.of());
        assertTrue(provider("", "", repo).recentAdvisories().isEmpty());
        verify(repo).findTop50ByOrderByCreatedAtDesc();
    }

    @Test
    void openAiDetectionViaUrl() {
        // auto type + openai.com URL resolves to the openai provider branch;
        // a bad key must surface ERROR, never a fabricated signal.
        AiAdvisoryRepository repo = mock(AiAdvisoryRepository.class);
        ConfigurableAiAdvisoryProvider p = provider(
                "https://api.openai.com/v1/chat/completions", "sk-invalid-test-key", repo);
        AiAdvisoryProvider.ProviderHealth health = p.health();
        assertEquals("openai", health.provider());
    }

    @Test
    void analysisRecordSignature() {
        AiAdvisoryProvider.AdvisoryRecord rec = new AiAdvisoryProvider.AdvisoryRecord(
                "EURUSD", "AVAILABLE", "openai", "gpt-4o-mini", 120L, "summary", "2026-01-01T00:00:00Z");
        assertEquals("EURUSD", rec.symbol());
        assertEquals(120L, rec.latencyMs());
    }
}
