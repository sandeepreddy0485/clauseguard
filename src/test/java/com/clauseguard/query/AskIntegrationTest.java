package com.clauseguard.query;

import com.clauseguard.model.Clause;
import com.clauseguard.model.Document;
import com.clauseguard.model.DocumentType;
import com.clauseguard.model.FinancialTransaction;
import com.clauseguard.repository.ClauseRepository;
import com.clauseguard.repository.DocumentRepository;
import com.clauseguard.repository.TransactionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.ArrayList;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AskIntegrationTest {
    private static final String NUMERIC_SQL = "SELECT COALESCE(SUM(amount), 0) AS total_amount "
            + "FROM transactions WHERE document_id = :documentId";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private ClauseRepository clauseRepository;

    @MockitoBean
    private LlmClient llmClient;

    private final List<UUID> seededDocumentIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        seededDocumentIds.forEach(documentRepository::deleteById);
    }

    @Test
    void numericQuestionUsesScopedReadOnlyQueryAndReturnsRealAggregate() throws Exception {
        Document document = saveDocument(DocumentType.bank_statement);
        UUID documentId = document.getId();
        transactionRepository.saveAllAndFlush(List.of(
                new FinancialTransaction(document, LocalDate.parse("2025-01-02"), "Market",
                        new BigDecimal("12.50"), "Food"),
                new FinancialTransaction(document, LocalDate.parse("2025-01-03"), "Transit",
                        new BigDecimal("27.50"), "Travel")));
        Document otherDocument = saveDocument(DocumentType.bank_statement);
        transactionRepository.saveAndFlush(new FinancialTransaction(
                otherDocument, LocalDate.parse("2025-01-04"), "Other", new BigDecimal("900.00"), "Other"));
        when(llmClient.generateSql(anyString())).thenReturn(NUMERIC_SQL);

        mockMvc.perform(post("/documents/{documentId}/ask", documentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new com.clauseguard.api.AskRequest("What is the total amount?"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("NUMERIC"))
                .andExpect(jsonPath("$.answer").value("40.00"))
                .andExpect(jsonPath("$.sql").value(NUMERIC_SQL))
                .andExpect(jsonPath("$.result[0].total_amount").value(40.0));

        verify(llmClient).generateSql("What is the total amount?");
    }

    @Test
    void numericGroupedResultsMayIncludeCategoryLabelsAndAmounts() throws Exception {
        Document document = saveDocument(DocumentType.bank_statement);
        UUID documentId = document.getId();
        transactionRepository.saveAllAndFlush(List.of(
                new FinancialTransaction(document, LocalDate.parse("2025-01-02"), "Market",
                        new BigDecimal("12.50"), "Food"),
                new FinancialTransaction(document, LocalDate.parse("2025-01-03"), "Transit",
                        new BigDecimal("27.50"), "Travel")));
        String groupedSql = "SELECT category, SUM(amount) AS total_amount FROM transactions "
                + "WHERE document_id = :documentId GROUP BY category ORDER BY category";
        when(llmClient.generateSql(anyString())).thenReturn(groupedSql);

        mockMvc.perform(post("/documents/{documentId}/ask", documentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new com.clauseguard.api.AskRequest(
                                        "Show the total transaction amount grouped by category."))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("NUMERIC"))
                .andExpect(jsonPath("$.result.length()").value(2))
                .andExpect(jsonPath("$.result[0].category").value("Food"))
                .andExpect(jsonPath("$.result[0].total_amount").value(12.5))
                .andExpect(jsonPath("$.result[1].category").value("Travel"))
                .andExpect(jsonPath("$.result[1].total_amount").value(27.5));
    }

    @Test
    void clauseQuestionReturnsOnlyRetrievedAndCitedPage() throws Exception {
        Document document = saveDocument(DocumentType.rental_agreement);
        UUID documentId = document.getId();
        clauseRepository.saveAndFlush(new Clause(document, 4,
                "The tenant may terminate this lease by giving 60 days written notice."));
        clauseRepository.saveAndFlush(new Clause(document, 9,
                "The landlord will maintain the heating system."));
        when(llmClient.answerClauseQuestion(anyString(), anyList()))
                .thenReturn("The tenant must give 60 days written notice. [Page 4]");

        mockMvc.perform(post("/documents/{documentId}/ask", documentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new com.clauseguard.api.AskRequest(
                                        "How much notice must the tenant give before termination?"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("CLAUSE"))
                .andExpect(jsonPath("$.answer").value(
                        "The tenant must give 60 days written notice. [Page 4]"))
                .andExpect(jsonPath("$.sources[0].pageNumber").value(4))
                .andExpect(jsonPath("$.sources[0].text")
                        .value("The tenant may terminate this lease by giving 60 days written notice."));

        verify(llmClient).answerClauseQuestion(anyString(), anyList());
    }

    @Test
    void outOfScopeClauseQuestionReturnsIDontKnowWithoutCallingLlm() throws Exception {
        Document document = saveDocument(DocumentType.rental_agreement);
        UUID documentId = document.getId();
        clauseRepository.saveAndFlush(new Clause(document, 2,
                "Rent is due on the fifth day of each month."));

        mockMvc.perform(post("/documents/{documentId}/ask", documentId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsBytes(
                                new com.clauseguard.api.AskRequest("What is the capital of France?"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.answer").value("I don't know."))
                .andExpect(jsonPath("$.sources").isEmpty());

        verifyNoInteractions(llmClient);
    }

    private Document saveDocument(DocumentType type) {
        Document document = documentRepository.saveAndFlush(
                new Document("query-test-" + UUID.randomUUID(), type));
        seededDocumentIds.add(document.getId());
        return document;
    }
}
