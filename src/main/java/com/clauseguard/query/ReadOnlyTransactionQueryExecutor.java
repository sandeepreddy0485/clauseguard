package com.clauseguard.query;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class ReadOnlyTransactionQueryExecutor {
    private final NamedParameterJdbcTemplate queryJdbcTemplate;

    public ReadOnlyTransactionQueryExecutor(
            @Qualifier("queryJdbcTemplate") NamedParameterJdbcTemplate queryJdbcTemplate) {
        this.queryJdbcTemplate = queryJdbcTemplate;
    }

    @Transactional(transactionManager = "queryTransactionManager", readOnly = true)
    public List<Map<String, Object>> execute(String sql, UUID documentId) {
        return queryJdbcTemplate.queryForList(sql,
                new MapSqlParameterSource("documentId", documentId));
    }
}
