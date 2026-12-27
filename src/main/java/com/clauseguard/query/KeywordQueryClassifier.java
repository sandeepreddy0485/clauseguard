package com.clauseguard.query;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

@Component
public class KeywordQueryClassifier implements QueryClassifier {
    private static final List<Pattern> CLAUSE_PERMISSION_PATTERNS = List.of(
            Pattern.compile("\\b(can i|may i|am i allowed|is it allowed|permitted)\\b"));
    private static final List<Pattern> CLAUSE_DOMAIN_PATTERNS = List.of(
            Pattern.compile("\\b(penalt(?:y|ies)|notice period|notice|terminate|termination|lock[- ]in)\\b"),
            Pattern.compile("\\b(security deposit|refundable deposit|damage deposit|lease deposit|late(?:\\s+payment)?\\s+fees?)\\b"),
            Pattern.compile("\\b(clause|clauses|agreement|lease|landlord|tenant|obligation|obligations)\\b"));
    private static final List<Pattern> NUMERIC_QUANTIFIER_PATTERNS = List.of(
            Pattern.compile("\\b(total|sum|average|avg|count|how much|how many)\\b"));
    private static final List<Pattern> NUMERIC_TRANSACTION_PATTERNS = List.of(
            Pattern.compile("\\b(spent|paid|transaction|transactions|amount|balance|withdraw(?:al|als|n)?|deposit(?:ed|s)?)\\b"));

    @Override
    public QueryType classify(String question, UUID documentId) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("Question must not be blank");
        }
        if (documentId == null) {
            throw new IllegalArgumentException("Document ID is required for classification");
        }

        String normalized = question.toLowerCase(java.util.Locale.ROOT);
        // Clause permission phrases and clause-domain nouns take priority over generic numeric quantifiers.
        if (matchesAny(CLAUSE_DOMAIN_PATTERNS, normalized)
                || matchesAny(CLAUSE_PERMISSION_PATTERNS, normalized)) {
            return QueryType.CLAUSE;
        }
        if (matchesAny(NUMERIC_QUANTIFIER_PATTERNS, normalized)
                || matchesAny(NUMERIC_TRANSACTION_PATTERNS, normalized)) {
            return QueryType.NUMERIC;
        }
        return QueryType.CLAUSE;
    }

    private boolean matchesAny(List<Pattern> patterns, String question) {
        return patterns.stream().anyMatch(pattern -> pattern.matcher(question).find());
    }
}
