package com.clauseguard.query;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SqlQueryValidatorTest {
    private final SqlQueryValidator validator = new SqlQueryValidator();

    @Test
    void acceptsScopedAggregateSelect() {
        String sql = "SELECT COALESCE(SUM(amount), 0) AS total_amount "
                + "FROM transactions WHERE document_id = :documentId";

        assertThat(validator.validate(sql)).isEqualTo(sql);
    }

    @Test
    void rejectsDangerousKeywordsEvenWhenHiddenInCommentsOrSubqueries() {
        assertRejected("SELECT amount FROM transactions WHERE document_id = :documentId "
                + "/* DROP TABLE transactions */");
        assertRejected("SELECT amount FROM transactions WHERE document_id = :documentId "
                + "-- DROP TABLE transactions");
        assertRejected("SELECT amount FROM transactions WHERE document_id = :documentId "
                + "AND id IN (SELECT id FROM transactions WHERE UPDATE(amount = 0))");
        assertRejected("SELECT amount FROM transactions WHERE document_id = :documentId; "
                + "DROP TABLE documents");
        assertRejected("SELECT amount FROM transactions WHERE document_id = :documentId "
                + "AND EXISTS (SELECT 1 FROM documents)");
        assertRejected("SELECT pg_sleep(10) FROM transactions WHERE document_id = :documentId");
    }

    @Test
    void rejectsOtherTablesMissingScopeAndScopeBypass() {
        assertRejected("SELECT filename FROM documents WHERE id = :documentId");
        assertRejected("SELECT amount FROM transactions");
        assertRejected("SELECT amount FROM transactions "
                + "WHERE document_id = :documentId OR 1 = 1");
        assertRejected("SELECT (document_id = :documentId) IS NOT NULL "
                + "FROM transactions");
        assertRejected("DELETE FROM transactions WHERE document_id = :documentId");
    }

    private void assertRejected(String sql) {
        assertThatThrownBy(() -> validator.validate(sql))
                .isInstanceOf(QueryException.class);
    }
}
