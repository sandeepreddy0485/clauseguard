package com.clauseguard.api;

import com.clauseguard.model.Clause;
import com.clauseguard.model.Document;
import com.clauseguard.model.DocumentType;
import com.clauseguard.model.FinancialTransaction;
import com.clauseguard.repository.ClauseRepository;
import com.clauseguard.repository.DocumentRepository;
import com.clauseguard.repository.TransactionRepository;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/documents")
public class DocumentReadController {
    private final DocumentRepository documentRepository;
    private final TransactionRepository transactionRepository;
    private final ClauseRepository clauseRepository;

    public DocumentReadController(DocumentRepository documentRepository,
                                  TransactionRepository transactionRepository,
                                  ClauseRepository clauseRepository) {
        this.documentRepository = documentRepository;
        this.transactionRepository = transactionRepository;
        this.clauseRepository = clauseRepository;
    }

    @GetMapping
    public List<DocumentSummary> listDocuments() {
        return documentRepository.findAll(Sort.by(Sort.Direction.DESC, "uploadedAt"))
                .stream()
                .map(doc -> {
                    int itemCount = doc.getType() == DocumentType.bank_statement
                            ? transactionRepository.findByDocumentId(doc.getId()).size()
                            : clauseRepository.findByDocumentId(doc.getId()).size();
                    return new DocumentSummary(
                            doc.getId(), doc.getFilename(), doc.getType(), doc.getUploadedAt(), itemCount);
                })
                .toList();
    }

    @GetMapping("/{documentId}")
    public ResponseEntity<DocumentDetail> getDocument(@PathVariable UUID documentId) {
        return documentRepository.findById(documentId)
                .map(this::toDetail)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private DocumentDetail toDetail(Document document) {
        List<TransactionItem> transactions = List.of();
        List<ClauseItem> clauses = List.of();
        if (document.getType() == DocumentType.bank_statement) {
            transactions = transactionRepository.findByDocumentId(document.getId()).stream()
                    .sorted(Comparator.comparing(FinancialTransaction::getDate)
                            .thenComparing(FinancialTransaction::getMerchant))
                    .map(tx -> new TransactionItem(
                            tx.getId(), tx.getDate(), tx.getMerchant(), tx.getAmount(), tx.getCategory()))
                    .toList();
        } else {
            clauses = clauseRepository.findByDocumentId(document.getId()).stream()
                    .sorted(Comparator.comparingInt(Clause::getPageNumber)
                            .thenComparing(Clause::getText))
                    .map(clause -> new ClauseItem(clause.getId(), clause.getPageNumber(), clause.getText()))
                    .toList();
        }
        return new DocumentDetail(
                document.getId(), document.getFilename(), document.getType(),
                document.getUploadedAt(), transactions, clauses);
    }

    public record DocumentSummary(
            UUID id, String filename, DocumentType type, OffsetDateTime uploadedAt, int itemCount) {
    }

    public record TransactionItem(
            UUID id, LocalDate date, String merchant, BigDecimal amount, String category) {
    }

    public record ClauseItem(UUID id, int pageNumber, String text) {
    }

    public record DocumentDetail(
            UUID id, String filename, DocumentType type, OffsetDateTime uploadedAt,
            List<TransactionItem> transactions, List<ClauseItem> clauses) {
    }
}
