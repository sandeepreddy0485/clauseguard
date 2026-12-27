package com.clauseguard.query;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.util.List;
import java.util.Map;

@Component
@ConditionalOnProperty(
        name = "clauseguard.llm.provider", havingValue = "gemini", matchIfMissing = true)
public class GeminiLlmClient implements LlmClient {
    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public GeminiLlmClient(
            RestClient.Builder restClientBuilder,
            @Value("${clauseguard.llm.gemini.api-key:}") String apiKey,
            @Value("${clauseguard.llm.gemini.model}") String model) {
        this.restClient = restClientBuilder.baseUrl("https://generativelanguage.googleapis.com").build();
        this.apiKey = apiKey;
        this.model = model;
    }

    @Override
    public String generateSql(String question) {
        return complete(LlmPrompts.SQL_SYSTEM_PROMPT, "Question: " + question);
    }

    @Override
    public String answerClauseQuestion(String question, List<RetrievedClause> clauses) {
        return complete(LlmPrompts.CLAUSE_SYSTEM_PROMPT, LlmPrompts.clauseMessage(question, clauses));
    }

    private String complete(String systemPrompt, String userMessage) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new QueryException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Gemini API is not configured. Set GEMINI_API_KEY to enable questions.");
        }
        Map<String, Object> request = Map.of(
                "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                "contents", List.of(Map.of(
                        "role", "user",
                        "parts", List.of(Map.of("text", userMessage)))),
                "generationConfig", Map.of("temperature", 0, "maxOutputTokens", 1200));
        try {
            JsonNode response = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode parts = response == null ? null : response.path("candidates").path(0)
                    .path("content").path("parts");
            if (parts == null || !parts.isArray()) {
                throw new QueryException(HttpStatus.BAD_GATEWAY,
                        "Gemini returned no candidate content");
            }
            StringBuilder text = new StringBuilder();
            for (JsonNode part : parts) {
                JsonNode partText = part.get("text");
                if (partText != null && partText.isTextual()) {
                    if (!text.isEmpty()) {
                        text.append('\n');
                    }
                    text.append(partText.asText());
                }
            }
            if (text.isEmpty()) {
                throw new QueryException(HttpStatus.BAD_GATEWAY,
                        "Gemini returned empty or non-text content");
            }
            return text.toString().trim();
        } catch (RestClientResponseException exception) {
            throw new QueryException(HttpStatus.BAD_GATEWAY,
                    "Gemini API request failed with HTTP " + exception.getStatusCode().value(), exception);
        } catch (ResourceAccessException exception) {
            throw new QueryException(HttpStatus.BAD_GATEWAY,
                    "Gemini API could not be reached", exception);
        }
    }
}
