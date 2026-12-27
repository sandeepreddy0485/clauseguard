package com.clauseguard.query;

import java.util.UUID;

public record ClauseCitation(UUID clauseId, int pageNumber, String text) {
}
