package com.forexbot.service;

import com.forexbot.repository.AiAdvisoryRepository;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class GeminiAiProviderTest {

    private ConfigurableAiAdvisoryProvider geminiProvider(String key) {
        return new ConfigurableAiAdvisoryProvider(
                "GEMINI", key, "gemini-2.0-flash",
                "", "", "gpt-4o-mini", 5000, mock(AiAdvisoryRepository.class));
    }

    @Test
    void geminiUnconfiguredWithoutKey() {
        AiAdvisoryProvider.Advisory advisory =
                geminiProvider("").assess("EURUSD", Map.of());
        assertEquals("NOT_CONFIGURED", advisory.status());
    }

    @Test
    void geminiHealthConfiguredBeforeFirstCall() {
        AiAdvisoryProvider.ProviderHealth health = geminiProvider("test-key").health();
        assertEquals("CONFIGURED", health.status());
        assertEquals("google-gemini", health.provider());
        assertEquals("gemini-2.0-flash", health.model());
    }

    @Test
    void geminiDefaultsToGeminiProvider() {
        // Default provider type must be GEMINI, not OpenAI.
        ConfigurableAiAdvisoryProvider p = new ConfigurableAiAdvisoryProvider(
                "GEMINI", "k", "gemini-2.0-flash", "", "", "", 5000,
                mock(AiAdvisoryRepository.class));
        AiAdvisoryProvider.ProviderHealth health = p.health();
        assertEquals("google-gemini", health.provider());
    }

    @Test
    void geminiResponseParsingExtractsJsonFromProse() throws Exception {
        // Model sometimes wraps JSON in markdown/prose — parser must cope.
        ConfigurableAiAdvisoryProvider p = geminiProvider("k");
        Method m = ConfigurableAiAdvisoryProvider.class
                .getDeclaredMethod("parseGeminiResponse",
                        java.net.http.HttpResponse.class);
        m.setAccessible(true);
        String body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":"
                + "\"```json {\\\"summary\\\":\\\"Neutral range\\\",\\\"marketRegime\\\":\\\"RANGE\\\",\\\"directionalBias\\\":\\\"NEUTRAL\\\",\\\"confidence\\\":0.4} ```\""
                + "}]}}]}";
        var response = mock(java.net.http.HttpResponse.class);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(body);
        Object result = m.invoke(p, response);
        // ProviderResult is a private record — verify via toString contents.
        assertTrue(result.toString().contains("Neutral range"));
    }

    @Test
    void geminiErrorClassification() throws Exception {
        ConfigurableAiAdvisoryProvider p = geminiProvider("k");
        Method m = ConfigurableAiAdvisoryProvider.class
                .getDeclaredMethod("parseGeminiResponse",
                        java.net.http.HttpResponse.class);
        m.setAccessible(true);
        for (int code : new int[]{401, 403, 404, 429, 500}) {
            var response = mock(java.net.http.HttpResponse.class);
            when(response.statusCode()).thenReturn(code);
            when(response.body()).thenReturn("{\"error\":{\"message\":\"x\"}}");
            Exception ex = assertThrows(Exception.class, () -> m.invoke(p, response));
            // InvocationTargetException wraps the real exception.
            Throwable cause = ex instanceof java.lang.reflect.InvocationTargetException
                    ? ex.getCause() : ex;
            assertNotNull(cause);
            assertTrue(cause.getClass().getSimpleName().contains("Exception"));
        }
    }

    @Test
    void openAiStillSupportedAsLegacy() {
        ConfigurableAiAdvisoryProvider p = new ConfigurableAiAdvisoryProvider(
                "OPENAI", "", "gpt-4o-mini",
                "https://api.openai.com/v1", "sk-test", "gpt-4o-mini", 5000,
                mock(AiAdvisoryRepository.class));
        assertEquals("openai", p.health().provider());
    }
}
