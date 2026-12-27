package com.clauseguard.query;

import org.springframework.http.HttpStatus;

public class QueryException extends RuntimeException {
    private final HttpStatus status;

    public QueryException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public QueryException(HttpStatus status, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
