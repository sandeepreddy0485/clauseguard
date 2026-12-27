package com.clauseguard.service;

import com.clauseguard.model.Document;
import com.clauseguard.model.DocumentType;
import com.clauseguard.model.FinancialTransaction;
import com.clauseguard.repository.DocumentRepository;
import com.clauseguard.repository.TransactionRepository;
import com.clauseguard.util.PiiRedactor;
import com.clauseguard.util.UploadedFilename;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class BankStatementIngestionService {
    private static final Map<String, Set<String>> HEADER_NAMES = Map.of(
            "date", Set.of("date", "transaction date", "txn date"),
            "merchant", Set.of("merchant", "description", "payee", "particulars", "narration"),
            "amount", Set.of("amount", "transaction amount", "debit", "credit"),
            "category", Set.of("category", "type", "transaction type"));

    private final DocumentRepository documentRepository;
    private final TransactionRepository transactionRepository;

    public BankStatementIngestionService(DocumentRepository documentRepository,
                                         TransactionRepository transactionRepository) {
        this.documentRepository = documentRepository;
        this.transactionRepository = transactionRepository;
    }

    @Transactional
    public UploadResult ingest(String originalFilename, String csvText) {
        String filename = UploadedFilename.sanitize(originalFilename);
        Document document = documentRepository.save(
                new Document(filename, DocumentType.bank_statement));
        List<FinancialTransaction> transactions = parse(csvText, document);
        transactionRepository.saveAll(transactions);
        return new UploadResult(document.getId(), filename, DocumentType.bank_statement.name(),
                transactions.size());
    }

    private List<FinancialTransaction> parse(String csvText, Document document) {
        try (CSVParser parser = CSVFormat.DEFAULT.builder()
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreEmptyLines(true)
                .build()
                .parse(new StringReader(csvText))) {
            Map<String, Integer> headers = normalizeHeaders(parser.getHeaderMap());
            int dateIndex = findHeader(headers, "date");
            int merchantIndex = findHeader(headers, "merchant");
            int amountIndex = findHeader(headers, "amount");
            int categoryIndex = findHeader(headers, "category");
            List<FinancialTransaction> parsed = new ArrayList<>();

            for (CSVRecord record : parser) {
                String amountHeader = headerAt(headers, amountIndex);
                BigDecimal amount = parseAmount(record.get(amountIndex));
                if ("debit".equals(amountHeader) && amount.signum() > 0) {
                    amount = amount.negate();
                }
                if ("credit".equals(amountHeader) && amount.signum() < 0) {
                    amount = amount.abs();
                }
                parsed.add(new FinancialTransaction(document,
                        parseDate(PiiRedactor.redact(record.get(dateIndex))),
                        requiredValue(PiiRedactor.redact(record.get(merchantIndex)), "merchant"),
                        amount,
                        categoryIndex < 0 ? null
                                : blankToNull(PiiRedactor.redact(record.get(categoryIndex)))));
            }
            if (parsed.isEmpty()) {
                throw new IllegalArgumentException("CSV must contain at least one transaction row");
            }
            return parsed;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the CSV upload", exception);
        }
    }

    private Map<String, Integer> normalizeHeaders(Map<String, Integer> original) {
        var normalized = new java.util.HashMap<String, Integer>();
        original.forEach((header, index) ->
                normalized.put(PiiRedactor.redact(header.replace("\uFEFF", "")).trim()
                        .toLowerCase(Locale.ROOT).replace('_', ' '), index));
        return normalized;
    }

    private int findHeader(Map<String, Integer> headers, String canonical) {
        for (String candidate : HEADER_NAMES.get(canonical)) {
            Integer index = headers.get(candidate);
            if (index != null) {
                return index;
            }
        }
        if ("category".equals(canonical)) {
            return -1;
        }
        throw new IllegalArgumentException("CSV is missing a required " + canonical + " column");
    }

    private String headerAt(Map<String, Integer> headers, int index) {
        return headers.entrySet().stream()
                .filter(entry -> entry.getValue() == index)
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse("");
    }

    private LocalDate parseDate(String value) {
        for (DateTimeFormatter formatter : List.of(
                DateTimeFormatter.ISO_LOCAL_DATE,
                DateTimeFormatter.ofPattern("d/M/uuuu"),
                DateTimeFormatter.ofPattern("M/d/uuuu"))) {
            try {
                return LocalDate.parse(value.trim(), formatter);
            } catch (DateTimeParseException ignored) {
                // Try the next supported input format.
            }
        }
        throw new IllegalArgumentException("Invalid transaction date: " + value);
    }

    private BigDecimal parseAmount(String value) {
        String normalized = value.trim()
                .replaceAll("(?i)^(?:INR|Rs\\.?)\\s*", "")
                .replaceAll("[₹$€£,\\s]", "");
        boolean negative = normalized.startsWith("(") && normalized.endsWith(")");
        normalized = normalized.replace("(", "").replace(")", "");
        if (!normalized.matches("-?\\d+(?:\\.\\d+)?")) {
            throw new IllegalArgumentException("Invalid transaction amount: " + value);
        }
        try {
            BigDecimal amount = new BigDecimal(normalized);
            return negative ? amount.negate() : amount;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Invalid transaction amount: " + value, exception);
        }
    }

    private String requiredValue(String value, String field) {
        String result = value.trim();
        if (result.isEmpty()) {
            throw new IllegalArgumentException("Transaction " + field + " must not be blank");
        }
        return result;
    }

    private String blankToNull(String value) {
        String result = value.trim();
        return result.isEmpty() ? null : result;
    }
}
