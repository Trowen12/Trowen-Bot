package com.forexbot.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.forexbot.entity.AiAdvisory;
import com.forexbot.repository.AiAdvisoryRepository;
import com.forexbot.service.TechnicalIndicatorService.Analysis;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Configurable AI market advisory. Primary provider is Google Gemini
 * (free-tier eligible models); a legacy OpenAI-compatible path is retained but
 * never selected by default. The advisory is informational only: it can never
 * approve trades, bypass deterministic risk controls, or fabricate market
 * data. API keys are backend-only, sent as credentials, and never logged.
 *
 * Quota/rate-limit exhaustion suspends further calls for a cooldown window so
 * a depleted free-tier quota is not hammered continuously.
 */
@Component
public class ConfigurableAiAdvisoryProvider implements AiAdvisoryProvider {
    private static final Logger log = LoggerFactory.getLogger(ConfigurableAiAdvisoryProvider.class);
    private static final long CACHE_TTL_MILLIS = 120_000;
    private static final int MAX_RETRIES = 2;
    private static final long QUOTA_COOLDOWN_MILLIS = 30 * 60_000L;

    private final String providerType;   // GEMINI | OPENAI | GENERIC
    private final String geminiApiKey;
    private final String geminiModel;
    private final String providerUrl;    // legacy openai/generic base URL
    private final String providerToken;  // legacy bearer token
    private final String openAiModel;
    private final long timeoutMillis;
    private final AiAdvisoryRepository advisoryRepository;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final Map<String, CacheEntry> cache = new ConcurrentHashMap<>();

    private volatile long lastLatencyMs = -1;
    private volatile String lastError;
    private volatile String lastErrorCategory;
    private volatile Instant lastCallAt;
    private volatile Instant lastSuccessAt;
    private volatile Instant quotaSuspendedUntil;

    public ConfigurableAiAdvisoryProvider(
            @Value("${forexbot.ai.provider:GEMINI}") String providerType,
            @Value("${forexbot.ai.gemini-api-key:${GEMINI_API_KEY:}}") String geminiApiKey,
            @Value("${forexbot.ai.gemini-model:${GEMINI_MODEL:gemini-2.0-flash}}") String geminiModel,
            @Value("${forexbot.ai.provider-url:}") String providerUrl,
            @Value("${forexbot.ai.provider-token:${AI_PROVIDER_TOKEN:${OPENAI_API_KEY:}}}") String providerToken,
            @Value("${forexbot.ai.model:${AI_PROVIDER_MODEL:${AI_MODEL:gpt-4o-mini}}}") String openAiModel,
            @Value("${forexbot.ai.timeout-ms:${AI_PROVIDER_TIMEOUT_MS:15000}}") long timeoutMillis,
            AiAdvisoryRepository advisoryRepository) {
        this.providerType = providerType == null ? "GEMINI" : providerType.trim().toUpperCase();
        this.geminiApiKey = geminiApiKey;
        this.geminiModel = geminiModel;
        this.providerUrl = providerUrl;
        this.providerToken = providerToken;
        this.openAiModel = openAiModel;
        this.timeoutMillis = timeoutMillis;
        this.advisoryRepository = advisoryRepository;
    }

    private boolean isGemini() {
        return "GEMINI".equals(providerType) || "GOOGLE_GEMINI".equals(providerType);
    }

    private boolean isOpenAi() {
        return "OPENAI".equals(providerType)
                || (!isGemini() && providerType.equals("AUTO")
                        && providerUrl != null && providerUrl.contains("openai.com"));
    }

    private boolean isConfigured() {
        if (isGemini()) {
            return geminiApiKey != null && !geminiApiKey.isBlank();
        }
        if (isOpenAi()) {
            return providerUrl != null && !providerUrl.isBlank()
                    && providerToken != null && !providerToken.isBlank();
        }
        return providerUrl != null && !providerUrl.isBlank();
    }

    @Override
    public Advisory assess(String symbol, Map<String, Analysis> marketContext) {
        if (!isConfigured()) {
            return new Advisory("NOT_CONFIGURED",
                    "No AI advisory provider is configured; deterministic strategy and risk controls remain authoritative");
        }
        if (quotaSuspendedUntil != null && Instant.now().isBefore(quotaSuspendedUntil)) {
            return new Advisory("QUOTA_EXHAUSTED",
                    "AI provider quota exhausted; calls suspended until " + quotaSuspendedUntil
                            + ". Deterministic controls remain authoritative.");
        }
        CacheEntry cached = cache.get(symbol);
        long now = System.currentTimeMillis();
        if (cached != null && now - cached.at < CACHE_TTL_MILLIS) {
            return cached.advisory;
        }
        Advisory advisory;
        String analysisJson = null;
        String error = null;
        long started = System.nanoTime();
        try {
            ProviderResult result = callWithRetry(symbol, marketContext);
            advisory = new Advisory(result.status(), result.summary());
            analysisJson = result.analysisJson();
            if ("QUOTA_EXHAUSTED".equals(result.status()) || "BILLING_REQUIRED".equals(result.status())) {
                quotaSuspendedUntil = Instant.now().plusMillis(QUOTA_COOLDOWN_MILLIS);
            }
        } catch (QuotaExhaustedException ex) {
            quotaSuspendedUntil = Instant.now().plusMillis(QUOTA_COOLDOWN_MILLIS);
            error = ex.getMessage();
            advisory = new Advisory("QUOTA_EXHAUSTED",
                    "AI provider quota exhausted; calls suspended. Deterministic controls remain authoritative.");
        } catch (Exception ex) {
            log.warn("AI advisory provider request failed for {}: {}", symbol, ex.getMessage());
            error = ex.getMessage();
            advisory = new Advisory("ERROR",
                    "AI advisory provider request failed; deterministic controls remain authoritative");
        }
        lastLatencyMs = (System.nanoTime() - started) / 1_000_000;
        lastError = error;
        lastCallAt = Instant.now();
        persist(symbol, advisory, analysisJson, error);
        cache.put(symbol, new CacheEntry(advisory, now));
        return advisory;
    }

    private ProviderResult callWithRetry(String symbol, Map<String, Analysis> analyses)
            throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt <= MAX_RETRIES; attempt++) {
            try {
                if (isGemini()) {
                    return callGemini(symbol, analyses);
                }
                return isOpenAi() ? callOpenAi(symbol, analyses) : callGeneric(symbol, analyses);
            } catch (QuotaExhaustedException | FatalProviderException ex) {
                throw ex;
            } catch (RetryableException ex) {
                last = ex;
                if (attempt < MAX_RETRIES) {
                    Thread.sleep(400L * (attempt + 1));
                }
            }
        }
        throw last == null ? new IllegalStateException("AI provider call failed") : last;
    }

    // ---------------- Gemini ----------------

    private ProviderResult callGemini(String symbol, Map<String, Analysis> analyses)
            throws Exception {
        String prompt = buildPrompt(symbol, analyses);
        Map<String, Object> body = new HashMap<>();
        body.put("contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))));
        body.put("systemInstruction", Map.of("parts",
                List.of(Map.of("text",
                        "You are a forex market analyst. Analyse only the supplied technical "
                                + "data. Never invent prices, news or indicators. If data is "
                                + "insufficient, say so. Respond with JSON containing: "
                                + "marketRegime, directionalBias, confidence (0-1), "
                                + "supportingEvidence[], conflictingEvidence[], risks[], "
                                + "suggestedEntryConditions, stopLossTakeProfitNotes, "
                                + "deservesFurtherEvaluation (boolean), summary (string)."))));
        body.put("generationConfig", Map.of(
                "temperature", 0.2,
                "maxOutputTokens", 900,
                "responseMimeType", "application/json"));

        String url = "https://generativelanguage.googleapis.com/v1beta/models/"
                + URLEncoder.encode(geminiModel, StandardCharsets.UTF_8)
                + ":generateContent?key=" + URLEncoder.encode(geminiApiKey.trim(), StandardCharsets.UTF_8);
        HttpResponse<String> response = httpClient.send(
                HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofMillis(timeoutMillis))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());
        return parseGeminiResponse(response);
    }

    private ProviderResult parseGeminiResponse(HttpResponse<String> response) throws Exception {
        int code = response.statusCode();
        String detail = response.body() == null ? "" : response.body();
        if (code == 401 || code == 403) {
            throw new FatalProviderException("GEMINI_AUTH_FAILED: HTTP " + code);
        }
        if (code == 404) {
            throw new FatalProviderException("GEMINI_MODEL_UNAVAILABLE: HTTP 404");
        }
        if (code == 429) {
            String category = detail.contains("quota") || detail.contains("Quota")
                    || detail.contains("free_tier") ? "QUOTA_EXHAUSTED" : "RATE_LIMITED";
            throw new QuotaExhaustedException("GEMINI_" + category + ": HTTP 429");
        }
        if (code < 200 || code >= 300) {
            if (code >= 500) {
                throw new RetryableException("Gemini server error HTTP " + code);
            }
            throw new FatalProviderException("Gemini request rejected HTTP " + code);
        }
        JsonNode root = mapper.readTree(detail);
        JsonNode parts = root.path("candidates").path(0).path("content").path("parts");
        String text = null;
        if (parts.isArray() && !parts.isEmpty()) {
            text = parts.get(0).path("text").asText(null);
        }
        if (text == null || text.isBlank()) {
            throw new RetryableException("Gemini response has no content parts");
        }
        JsonNode analysis;
        try {
            analysis = mapper.readTree(text);
        } catch (Exception ex) {
            // Model may wrap JSON in prose; try to extract the first JSON object.
            int start = text.indexOf('{');
            int end = text.lastIndexOf('}');
            if (start < 0 || end <= start) {
                throw new RetryableException("Gemini response is not valid JSON");
            }
            analysis = mapper.readTree(text.substring(start, end + 1));
        }
        String summary = analysis.path("summary").asText("").trim();
        if (summary.isEmpty()) {
            throw new RetryableException("Gemini analysis has no summary");
        }
        String bias = analysis.path("directionalBias").asText("NEUTRAL");
        String regime = analysis.path("marketRegime").asText("UNKNOWN");
        double confidence = analysis.path("confidence").asDouble(-1);
        StringBuilder sb = new StringBuilder();
        sb.append("Regime: ").append(regime).append("; bias: ").append(bias);
        if (confidence >= 0) {
            sb.append("; confidence: ").append(String.format("%.2f", confidence));
        }
        sb.append(". ").append(summary.length() > 1200 ? summary.substring(0, 1200) : summary);
        return new ProviderResult("AVAILABLE", sb.toString(), analysis.toString());
    }

    // ---------------- legacy OpenAI ----------------

    private ProviderResult callOpenAi(String symbol, Map<String, Analysis> analyses)
            throws Exception {
        Map<String, Object> payload = analysisPayload(symbol, analyses);
        String userContent = mapper.writeValueAsString(payload);
        Map<String, Object> body = new HashMap<>();
        body.put("model", openAiModel);
        body.put("temperature", 0.2);
        body.put("max_tokens", 900);
        body.put("response_format", Map.of("type", "json_object"));
        body.put("messages", List.of(
                Map.of("role", "system", "content",
                        "You are a forex market analyst. Analyse only the supplied technical "
                                + "data. Never invent prices, news or indicators. If data is "
                                + "insufficient, say so. Respond with JSON containing: "
                                + "marketRegime, directionalBias, confidence (0-1), "
                                + "supportingEvidence[], conflictingEvidence[], risks[], "
                                + "suggestedEntryConditions, stopLossTakeProfitNotes, "
                                + "deservesFurtherEvaluation (boolean), summary (string)."),
                Map.of("role", "user", "content", userContent)));
        String base = providerUrl.endsWith("/")
                ? providerUrl.substring(0, providerUrl.length() - 1) : providerUrl;
        String path = base.endsWith("/v1") ? "/chat/completions" : "/v1/chat/completions";
        HttpResponse<String> response = send(path, body);
        if (response.statusCode() == 429) {
            throw new QuotaExhaustedException("OPENAI_QUOTA_EXHAUSTED: HTTP 429");
        }
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            throw new FatalProviderException("OPENAI_AUTH_FAILED: HTTP " + response.statusCode());
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            if (response.statusCode() >= 500) {
                throw new RetryableException("OpenAI server error HTTP " + response.statusCode());
            }
            throw new FatalProviderException("OpenAI request rejected HTTP " + response.statusCode());
        }
        JsonNode root = mapper.readTree(response.body());
        JsonNode content = root.path("choices").path(0).path("message").path("content");
        if (!content.isTextual() || content.asText().isBlank()) {
            throw new RetryableException("OpenAI response has no message content");
        }
        JsonNode analysis = mapper.readTree(content.asText());
        String summary = analysis.path("summary").asText("").trim();
        if (summary.isEmpty()) {
            throw new RetryableException("OpenAI analysis has no summary");
        }
        String bias = analysis.path("directionalBias").asText("NEUTRAL");
        String regime = analysis.path("marketRegime").asText("UNKNOWN");
        double confidence = analysis.path("confidence").asDouble(-1);
        StringBuilder sb = new StringBuilder();
        sb.append("Regime: ").append(regime).append("; bias: ").append(bias);
        if (confidence >= 0) {
            sb.append("; confidence: ").append(String.format("%.2f", confidence));
        }
        sb.append(". ").append(summary.length() > 1200 ? summary.substring(0, 1200) : summary);
        return new ProviderResult("AVAILABLE", sb.toString(), analysis.toString());
    }

    private ProviderResult callGeneric(String symbol, Map<String, Analysis> analyses)
            throws Exception {
        Map<String, Object> payload = analysisPayload(symbol, analyses);
        HttpResponse<String> response = send(null, payload);
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new RetryableException("Provider returned HTTP " + response.statusCode());
        }
        JsonNode root = mapper.readTree(response.body());
        JsonNode summaryNode = root.get("summary");
        String text = summaryNode != null && summaryNode.isTextual()
                ? summaryNode.asText().trim() : "";
        if (text.isEmpty()) {
            throw new RetryableException("Provider response has no summary");
        }
        JsonNode statusNode = root.get("status");
        String status = statusNode != null && statusNode.isTextual()
                ? statusNode.asText().trim().toUpperCase() : "AVAILABLE";
        if (!Set.of("AVAILABLE", "DEGRADED").contains(status)) {
            status = "AVAILABLE";
        }
        return new ProviderResult(status,
                text.length() > 2000 ? text.substring(0, 2000) : text, root.toString());
    }

    // ---------------- shared ----------------

    private String buildPrompt(String symbol, Map<String, Analysis> analyses) {
        try {
            return mapper.writeValueAsString(analysisPayload(symbol, analyses));
        } catch (Exception ex) {
            return "{\"symbol\":\"" + symbol + "\"}";
        }
    }

    private Map<String, Object> analysisPayload(String symbol,
                                                 Map<String, Analysis> analyses) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("symbol", symbol);
        payload.put("evaluatedAt", Instant.now().toString());
        payload.put("advisoryOnly", true);
        payload.put("instruction",
                "Advisory analysis only. Do not invent data. If information is "
                        + "insufficient, state that clearly.");
        Map<String, Object> summary = new HashMap<>();
        analyses.forEach((tf, a) -> {
            if (a == null) {
                return;
            }
            Map<String, Object> tfSummary = new HashMap<>();
            tfSummary.put("close", a.close());
            tfSummary.put("trend", a.trendDirection());
            tfSummary.put("volatility", a.volatility());
            tfSummary.put("rsi14", a.rsi14());
            tfSummary.put("ema9", a.ema9());
            tfSummary.put("ema21", a.ema21());
            tfSummary.put("ema50", a.ema50());
            tfSummary.put("atr14", a.atr14());
            tfSummary.put("support", a.support());
            tfSummary.put("resistance", a.resistance());
            summary.put(tf, tfSummary);
        });
        payload.put("analyses", summary);
        return payload;
    }

    private HttpResponse<String> send(String path, Object payload) throws Exception {
        String url = path == null ? providerUrl : providerUrl + path;
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofMillis(timeoutMillis))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(payload)));
        if (providerToken != null && !providerToken.isBlank()) {
            request.header("Authorization", "Bearer " + providerToken.trim());
        }
        return httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private void persist(String symbol, Advisory advisory, String analysisJson, String error) {
        try {
            AiAdvisory record = new AiAdvisory();
            record.setId(UUID.randomUUID());
            record.setSymbol(symbol);
            record.setProvider(providerLabel());
            record.setModel(currentModel());
            record.setStatus(advisory.status());
            record.setLatencyMs(lastLatencyMs < 0 ? null : lastLatencyMs);
            record.setSummary(advisory.summary());
            record.setAnalysis(analysisJson);
            record.setError(error);
            record.setCreatedAt(Instant.now());
            advisoryRepository.save(record);
        } catch (Exception ex) {
            log.warn("Could not persist AI advisory for {}: {}", symbol, ex.getMessage());
        }
    }

    private String providerLabel() {
        if (isGemini()) {
            return "google-gemini";
        }
        return isOpenAi() ? "openai" : "generic";
    }

    private String currentModel() {
        if (isGemini()) {
            return geminiModel;
        }
        return isOpenAi() ? openAiModel : null;
    }

    @Override
    public ProviderHealth health() {
        String status;
        if (!isConfigured()) {
            status = "NOT_CONFIGURED";
        } else if (quotaSuspendedUntil != null && Instant.now().isBefore(quotaSuspendedUntil)) {
            status = "QUOTA_EXHAUSTED";
        } else if (lastErrorCategory != null) {
            status = lastErrorCategory;
        } else if (lastCallAt == null) {
            status = "CONFIGURED";
        } else {
            status = "AVAILABLE";
        }
        return new ProviderHealth(status,
                isConfigured() ? providerLabel() : null,
                isConfigured() ? currentModel() : null,
                lastLatencyMs < 0 ? null : lastLatencyMs,
                quotaSuspendedUntil != null && Instant.now().isBefore(quotaSuspendedUntil)
                        ? "quota cooldown until " + quotaSuspendedUntil : lastError);
    }

    @Override
    public List<AdvisoryRecord> recentAdvisories() {
        return advisoryRepository.findTop50ByOrderByCreatedAtDesc().stream()
                .limit(20)
                .map(a -> new AdvisoryRecord(
                        a.getSymbol(), a.getStatus(), a.getProvider(), a.getModel(),
                        a.getLatencyMs(), a.getSummary(),
                        a.getCreatedAt() == null ? null : a.getCreatedAt().toString()))
                .toList();
    }

    private record CacheEntry(Advisory advisory, long at) {}
    private record ProviderResult(String status, String summary, String analysisJson) {}

    private static class RetryableException extends Exception {
        RetryableException(String message) { super(message); }
    }
    private static class FatalProviderException extends Exception {
        FatalProviderException(String message) { super(message); }
    }
    private static class QuotaExhaustedException extends Exception {
        QuotaExhaustedException(String message) { super(message); }
    }
}
