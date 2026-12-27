package com.clauseguard.query;

import com.clauseguard.model.Document;
import com.clauseguard.model.DocumentType;
import com.clauseguard.repository.DocumentRepository;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class AskService {
    private static final Pattern PAGE_CITATION = Pattern.compile(
            "\\[Page\\s+(\\d+)\\]", Pattern.CASE_INSENSITIVE);
    private static final String CLAUSE_SEARCH_SQL = """
            SELECT id, page_number, text
            FROM clauses
            WHERE document_id = :documentId
              AND tsv @@ websearch_to_tsquery(
                  'english', regexp_replace(:question, '[[:space:]]+', ' OR ', 'g'))
            ORDER BY ts_rank(tsv, websearch_to_tsquery(
                'english', regexp_replace(:question, '[[:space:]]+', ' OR ', 'g'))) DESC, page_number
            LIMIT 5
            """;

    private final QueryClassifier classifier;
    private final LlmClient llmClient;
    private final SqlQueryValidator sqlValidator;
    private final ReadOnlyTransactionQueryExecutor transactionQueryExecutor;
    private final NamedParameterJdbcTemplate clauseJdbcTemplate;
    private final DocumentRepository documentRepository;

    public AskService(QueryClassifier classifier, LlmClient llmClient, SqlQueryValidator sqlValidator,
                      ReadOnlyTransactionQueryExecutor transactionQueryExecutor,
                      @Qualifier("clauseJdbcTemplate") NamedParameterJdbcTemplate clauseJdbcTemplate,
                      DocumentRepository documentRepository) {
        this.classifier = classifier;
        this.llmClient = llmClient;
        this.sqlValidator = sqlValidator;
        this.transactionQueryExecutor = transactionQueryExecutor;
        this.clauseJdbcTemplate = clauseJdbcTemplate;
        this.documentRepository = documentRepository;
    }

    public AskResponse ask(UUID documentId, String question) {
        if (question == null || question.isBlank()) {
            throw new QueryException(HttpStatus.BAD_REQUEST, "Question must not be blank");
        }
        Document document = documentRepository.findById(documentId)
                .orElseThrow(() -> new QueryException(HttpStatus.NOT_FOUND,
                        "Document " + documentId + " was not found"));
        QueryType type = classifier.classify(question, documentId);
        if (type == QueryType.NUMERIC) {
            if (document.getType() != DocumentType.bank_statement) {
                throw new QueryException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Numeric questions require a bank_statement document");
            }
            return answerNumeric(question, documentId);
        }
        if (document.getType() != DocumentType.rental_agreement) {
            throw new QueryException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "Clause questions require a rental_agreement document");
        }
        return answerClause(question, documentId);
    }

    private AskResponse answerNumeric(String question, UUID documentId) {
        String sql = sqlValidator.validate(llmClient.generateSql(question));
        List<Map<String, Object>> rows;
        try {
            rows = transactionQueryExecutor.execute(sql, documentId);
        } catch (DataAccessException exception) {
            throw new QueryException(HttpStatus.UNPROCESSABLE_ENTITY,
                    "The validated transaction query could not be executed", exception);
        }
        for (Map<String, Object> row : rows) {
            if (row.values().stream().noneMatch(Number.class::isInstance)) {
                throw new QueryException(HttpStatus.UNPROCESSABLE_ENTITY,
                        "Each generated query row must contain at least one numeric result");
            }
        }
        String answer = rows.isEmpty() ? "No matching numeric results."
                : rows.size() == 1 && rows.get(0).size() == 1
                ? String.valueOf(rows.get(0).values().iterator().next())
                : "Numeric results are available in the result rows.";
        return new AskResponse(QueryType.NUMERIC, answer, sql, rows, List.of());
    }

    private AskResponse answerClause(String question, UUID documentId) {
        List<RetrievedClause> clauses = clauseJdbcTemplate.query(
                CLAUSE_SEARCH_SQL,
                new MapSqlParameterSource("documentId", documentId).addValue("question", question),
                (resultSet, rowNumber) -> new RetrievedClause(
                        resultSet.getObject("id", UUID.class),
                        resultSet.getInt("page_number"),
                        resultSet.getString("text")));
        if (clauses.isEmpty()) {
            return clauseUnknown();
        }

        String answer = llmClient.answerClauseQuestion(question, clauses).trim();
        if (answer.isBlank() || answer.matches("(?is)^I\\s+don['’]t\\s+know[.!]?\\s*$")) {
            return clauseUnknown();
        }
        Set<Integer> citedPages = citedPages(answer);
        List<ClauseCitation> sources = clauses.stream()
                .filter(clause -> citedPages.contains(clause.pageNumber()))
                .map(clause -> new ClauseCitation(clause.id(), clause.pageNumber(), clause.text()))
                .toList();
        if (sources.isEmpty()) {
            return clauseUnknown();
        }
        return new AskResponse(QueryType.CLAUSE, answer, null, List.of(), sources);
    }

    private Set<Integer> citedPages(String answer) {
        Set<Integer> pages = new LinkedHashSet<>();
        Matcher matcher = PAGE_CITATION.matcher(answer);
        while (matcher.find()) {
            pages.add(Integer.parseInt(matcher.group(1)));
        }
        return pages;
    }

    private AskResponse clauseUnknown() {
        return new AskResponse(QueryType.CLAUSE, "I don't know.", null, List.of(), List.of());
    }
}
