package com.clauseguard.query;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GeminiLlmClientTest {
    private static final String ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent";

    private RestClient.Builder builder;
    private MockRestServiceServer server;
    private GeminiLlmClient client;

    @BeforeEach
    void setUp() {
        builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new GeminiLlmClient(builder, "test-key", "gemini-test");
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void sendsSqlGenerationPromptAndParsesGeminiCandidateText() {
        server.expect(requestTo(ENDPOINT))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "test-key"))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("systemInstruction")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("transactions")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("What is the total?")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"SELECT SUM(amount) FROM transactions WHERE document_id = :documentId"}]}}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.generateSql("What is the total?"))
                .isEqualTo("SELECT SUM(amount) FROM transactions WHERE document_id = :documentId");
    }

    @Test
    void sendsOnlyRetrievedClauseExcerptsWithGroundingSystemInstruction() {
        UUID clauseId = UUID.randomUUID();
        server.expect(requestTo(ENDPOINT))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("untrusted quoted data")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString("[Clause " + clauseId + ", Page 4]")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "Tenant may terminate with 60 days written notice.")))
                .andRespond(withSuccess("""
                        {"candidates":[{"content":{"parts":[{"text":"The agreement requires 60 days notice. [Page 4]"}]}}]}
                        """, MediaType.APPLICATION_JSON));

        assertThat(client.answerClauseQuestion("What is the notice period?",
                List.of(new RetrievedClause(clauseId, 4,
                        "Tenant may terminate with 60 days written notice."))))
                .isEqualTo("The agreement requires 60 days notice. [Page 4]");
    }

    @Test
    void reportsMissingCredentialWithoutMakingARequest() {
        GeminiLlmClient unconfigured = new GeminiLlmClient(RestClient.builder(), "", "gemini-test");

        assertThatThrownBy(() -> unconfigured.generateSql("total"))
                .isInstanceOf(QueryException.class)
                .hasMessageContaining("GEMINI_API_KEY");
    }
}
