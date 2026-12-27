package com.krikbuzz.live.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Modular HTTP LLM provider client supporting Groq (OpenAI-compatible) and Gemini.
 * Returns Optional.empty() safely whenever no key is configured or the provider fails.
 */
@Service
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private final String provider;
    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final int timeoutMs;
    private final ObjectMapper objectMapper;
    private volatile HttpClient httpClient;

    public LlmClient(
            @Value("${krikbuzz.ai.provider:groq}") String provider,
            @Value("${krikbuzz.ai.api-key:}") String apiKey,
            @Value("${krikbuzz.ai.model:llama-3.3-70b-versatile}") String model,
            @Value("${krikbuzz.ai.base-url:}") String baseUrl,
            @Value("${krikbuzz.ai.timeout-ms:8000}") int timeoutMs,
            ObjectMapper objectMapper) {
        this.provider = provider == null ? "fallback" : provider.trim().toLowerCase();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null || model.isBlank() ? defaultModel(this.provider) : model.trim();
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.timeoutMs = Math.max(1500, timeoutMs);
        this.objectMapper = objectMapper;
    }

    private HttpClient getHttpClient() {
        HttpClient client = this.httpClient;
        if (client == null) {
            synchronized (this) {
                client = this.httpClient;
                if (client == null) {
                    client = HttpClient.newBuilder()
                            .connectTimeout(Duration.ofMillis(this.timeoutMs))
                            .build();
                    this.httpClient = client;
                }
            }
        }
        return client;
    }

    public boolean isConfigured() {
        return !apiKey.isEmpty() && !"fallback".equals(provider) && !"none".equals(provider);
    }

    public String getActiveProviderName() {
        return isConfigured() ? provider : "fallback";
    }

    public String getConfiguredProvider() {
        return provider;
    }

    public String getModel() {
        return model;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public Optional<String> complete(String systemPrompt, String userPrompt, double temperature, int maxTokens) {
        if (!isConfigured()) {
            return Optional.empty();
        }
        try {
            if ("gemini".equals(provider)) {
                return callGemini(systemPrompt, userPrompt, temperature, maxTokens);
            }
            return callOpenAiCompatible(systemPrompt, userPrompt, temperature, maxTokens);
        } catch (Exception ex) {
            log.warn("LLM provider '{}' call failed, falling back gracefully: {}", provider, ex.getMessage());
            return Optional.empty();
        }
    }

    private Optional<String> callOpenAiCompatible(
            String systemPrompt, String userPrompt, double temperature, int maxTokens) throws Exception {
        String endpoint = !baseUrl.isEmpty()
                ? baseUrl
                : "https://api.groq.com/openai/v1/chat/completions";

        Map<String, Object> body = Map.of(
                "model", model,
                "temperature", temperature,
                "max_tokens", maxTokens,
                "messages", List.of(
                        Map.of("role", "system", "content", systemPrompt),
                        Map.of("role", "user", "content", userPrompt)
                )
        );
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> res = getHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            log.warn("LLM HTTP status {}: {}", res.statusCode(), truncate(res.body(), 200));
            return Optional.empty();
        }
        JsonNode root = objectMapper.readTree(res.body());
        String content = root.path("choices").path(0).path("message").path("content").asText("");
        return content.isBlank() ? Optional.empty() : Optional.of(content.trim());
    }

    private Optional<String> callGemini(
            String systemPrompt, String userPrompt, double temperature, int maxTokens) throws Exception {
        String endpoint = !baseUrl.isEmpty()
                ? baseUrl
                : "https://generativelanguage.googleapis.com/v1beta/models/" + model
                    + ":generateContent?key=" + apiKey;

        Map<String, Object> body = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                "contents", List.of(Map.of("parts", List.of(Map.of("text", userPrompt)))),
                "generationConfig", Map.of(
                        "temperature", temperature,
                        "maxOutputTokens", maxTokens
                )
        );
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofMillis(timeoutMs))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> res = getHttpClient().send(req, HttpResponse.BodyHandlers.ofString());
        if (res.statusCode() < 200 || res.statusCode() >= 300) {
            log.warn("Gemini HTTP status {}: {}", res.statusCode(), truncate(res.body(), 200));
            return Optional.empty();
        }
        JsonNode root = objectMapper.readTree(res.body());
        String content = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
        return content.isBlank() ? Optional.empty() : Optional.of(content.trim());
    }

    private String defaultModel(String p) {
        return "gemini".equals(p) ? "gemini-2.5-flash" : "llama-3.3-70b-versatile";
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
