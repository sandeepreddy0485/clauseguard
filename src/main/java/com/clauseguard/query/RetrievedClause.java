package com.clauseguard.query;

import java.util.UUID;

public record RetrievedClause(UUID id, int pageNumber, String text) {
}
