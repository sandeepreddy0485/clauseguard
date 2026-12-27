package com.clauseguard.query;

import java.util.UUID;

public interface QueryClassifier {
    QueryType classify(String question, UUID documentId);
}
