package com.clauseguard.api;

import com.clauseguard.query.AskResponse;
import com.clauseguard.query.AskService;
import com.clauseguard.query.QueryException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.UUID;

@RestController
@RequestMapping("/documents")
public class AskController {
    private final AskService askService;

    public AskController(AskService askService) {
        this.askService = askService;
    }

    @PostMapping("/{documentId}/ask")
    public AskResponse ask(@PathVariable UUID documentId, @RequestBody AskRequest request) {
        return askService.ask(documentId, request.question());
    }
}

@RestControllerAdvice
class QueryExceptionHandler {
    @ExceptionHandler(QueryException.class)
    public ResponseEntity<QueryError> handleQueryException(QueryException exception) {
        return ResponseEntity.status(exception.getStatus())
                .body(new QueryError(exception.getMessage()));
    }

    record QueryError(String error) {
    }
}
