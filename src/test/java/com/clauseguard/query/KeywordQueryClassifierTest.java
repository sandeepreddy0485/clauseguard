package com.clauseguard.query;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class KeywordQueryClassifierTest {
    private final KeywordQueryClassifier classifier = new KeywordQueryClassifier();
    private final UUID documentId = UUID.randomUUID();

    @Test
    void classifiesObviousNumericQuestions() {
        assertThat(classifier.classify("What is the total?", documentId)).isEqualTo(QueryType.NUMERIC);
        assertThat(classifier.classify("How much did I spend?", documentId)).isEqualTo(QueryType.NUMERIC);
        assertThat(classifier.classify("What was the average transaction amount?", documentId))
                .isEqualTo(QueryType.NUMERIC);
    }

    @Test
    void classifiesObviousClauseQuestions() {
        assertThat(classifier.classify("Can I terminate the lease early?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("Is there a penalty for late payment?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("What is the notice period?", documentId))
                .isEqualTo(QueryType.CLAUSE);
    }

    @Test
    void prefersClauseIntentForMixedAndDefaultsAmbiguousQuestionsToClause() {
        assertThat(classifier.classify("How much notice must I give?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("What does this document say?", documentId))
                .isEqualTo(QueryType.CLAUSE);
    }

    @Test
    void prioritizesClauseDomainNounsOverGenericNumericQuantifiers() {
        assertThat(classifier.classify(
                "How much is the security deposit and when is it returned?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("How much notice is required?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("How much is the late fee?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("What is the total penalty during the lock-in period?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("What is the sum of deposits under the agreement?", documentId))
                .isEqualTo(QueryType.CLAUSE);
        assertThat(classifier.classify("How much is the lease deposit?", documentId))
                .isEqualTo(QueryType.CLAUSE);
    }

    @Test
    void keepsNumericQuestionsWithoutClauseDomainNounsOnNumericRoute() {
        assertThat(classifier.classify("What is the total amount of all transactions?", documentId))
                .isEqualTo(QueryType.NUMERIC);
        assertThat(classifier.classify("How much did I spend at BigBasket across all months?", documentId))
                .isEqualTo(QueryType.NUMERIC);
        assertThat(classifier.classify("What was the average transaction amount excluding Rent?", documentId))
                .isEqualTo(QueryType.NUMERIC);
        assertThat(classifier.classify("calculate total Deposit amount", documentId))
                .isEqualTo(QueryType.NUMERIC);
    }

    @Test
    void rejectsMissingQuestionOrDocumentScope() {
        assertThatThrownBy(() -> classifier.classify(" ", documentId))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> classifier.classify("total amount", null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
