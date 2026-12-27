package com.clauseguard.query;

import java.util.List;

public interface LlmClient {
    String generateSql(String question);

    String answerClauseQuestion(String question, List<RetrievedClause> clauses);
}
