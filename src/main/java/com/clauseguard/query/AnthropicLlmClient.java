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
@ConditionalOnProperty(name = "clauseguard.llm.provider", havingValue = "anthropic")
public class AnthropicLlmClient implements LlmClient {
    private final RestClient restClient;
    private final String apiKey;
    private final String model;

    public AnthropicLlmClient(
            RestClient.Builder restClientBuilder,
            @Value("${clauseguard.llm.anthropic.api-key:}") String apiKey,
            @Value("${clauseguard.llm.anthropic.model}") String model) {
        this.restClient = restClientBuilder.baseUrl("https://api.anthropic.com").build();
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
                    "Anthropic API is not configured. Set ANTHROPIC_API_KEY to enable questions.");
        }
        Map<String, Object> request = Map.of(
                "model", model,
                "max_tokens", 1200,
                "system", systemPrompt,
                "messages", List.of(Map.of("role", "user", "content", userMessage)));
        try {
            JsonNode response = restClient.post()
                    .uri("/v1/messages")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(request)
                    .retrieve()
                    .body(JsonNode.class);
            JsonNode text = response == null ? null : response.path("content").path(0).path("text");
            if (text == null || !text.isTextual() || text.asText().isBlank()) {
                throw new QueryException(HttpStatus.BAD_GATEWAY,
                        "Anthropic returned an empty or invalid response");
            }
            return text.asText().trim();
        } catch (RestClientResponseException exception) {
            throw new QueryException(HttpStatus.BAD_GATEWAY,
                    "Anthropic API request failed with HTTP " + exception.getStatusCode().value(), exception);
        } catch (ResourceAccessException exception) {
            throw new QueryException(HttpStatus.BAD_GATEWAY,
                    "Anthropic API could not be reached", exception);
        }
    }
}
