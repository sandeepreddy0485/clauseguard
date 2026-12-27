package com.clauseguard.query;

import java.util.List;
import java.util.Map;

public record AskResponse(
        QueryType type,
        String answer,
        String sql,
        List<Map<String, Object>> result,
        List<ClauseCitation> sources) {
}
