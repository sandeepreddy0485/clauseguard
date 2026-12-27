package com.clauseguard.service;

import com.clauseguard.model.Document;
import com.clauseguard.model.DocumentType;
import com.clauseguard.model.FinancialTransaction;
import com.clauseguard.repository.DocumentRepository;
import com.clauseguard.repository.TransactionRepository;
import com.clauseguard.util.DocumentTextExtractor;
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
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class BankStatementIngestionService {
    private static final Map<String, Set<String>> HEADER_NAMES = Map.of(
            "date", Set.of("date", "transaction date", "txn date"),
            "merchant", Set.of("merchant", "description", "payee", "particulars", "narration"),
            "amount", Set.of("amount", "transaction amount", "debit", "credit"),
            "category", Set.of("category", "type", "transaction type"));

    private static final Pattern LEADING_DATE = Pattern.compile(
            "^(\\d{4}-\\d{2}-\\d{2}|\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{1,2}[\\s-][A-Za-z]{3}[\\s-]\\d{2,4})\\b\\s*(.*)$");
    private static final Pattern MONEY_TOKEN = Pattern.compile(
            "(?<![\\d.])(-?(?:₹|INR|Rs\\.?|\\$|€|£)?\\s*\\d{1,3}(?:,\\d{2,3})*\\.\\d{2})(?![\\d.])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAILING_AMOUNTS_ONLY = Pattern.compile(
            "^.*?(-?(?:₹|INR|Rs\\.?|\\$|€|£)?\\s*\\d{1,3}(?:,\\d{2,3})*\\.\\d{2})\\s*$");
    private static final Pattern BALANCE_FORWARD_LINE = Pattern.compile(
            "(?i)\\b(balance forward|opening balance|brought forward|b/f)\\b");
    private static final Pattern SKIP_LINE = Pattern.compile(
            "(?i)(^total\\b|\\bclosing balance\\b|\\bstatement date\\b|\\baccount no\\b|\\bmicr\\b|\\bifsc\\b|\\bbranch address\\b|\\bpage \\d+ of \\d+\\b|\\bdate\\s+value\\b|\\bdescription\\s+cheque\\b)");
    private static final Pattern STOP_SECTION = Pattern.compile(
            "(?i)\\breward points statement\\b");
    private static final Pattern DEBIT_KEYWORD = Pattern.compile(
            "(?i)\\b(withdrawal|purchase|debit|dr|charges?|fee|cgst|sgst|igst|imps|atm|pos)\\b");
    private static final Pattern CREDIT_KEYWORD = Pattern.compile(
            "(?i)\\b(cradj|credit|deposit|refund|interest|discount|neft|salary|cr)\\b");

    private static final List<DateTimeFormatter> DATE_FORMATTERS = List.of(
            DateTimeFormatter.ISO_LOCAL_DATE,
            DateTimeFormatter.ofPattern("d/M/uuuu"),
            DateTimeFormatter.ofPattern("M/d/uuuu"),
            DateTimeFormatter.ofPattern("d-M-uuuu"),
            DateTimeFormatter.ofPattern("d/M/uu"),
            DateTimeFormatter.ofPattern("d-M-uu"),
            DateTimeFormatter.ofPattern("d MMM uuuu", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d MMM yy", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d-MMM-uuuu", Locale.ENGLISH),
            DateTimeFormatter.ofPattern("d-MMM-yy", Locale.ENGLISH));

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
        List<FinancialTransaction> transactions = parseCsv(csvText, document);
        transactionRepository.saveAll(transactions);
        return new UploadResult(document.getId(), filename, DocumentType.bank_statement.name(),
                transactions.size());
    }

    @Transactional
    public UploadResult ingest(String originalFilename, String contentType, byte[] bytes) {
        String filename = UploadedFilename.sanitize(originalFilename);
        boolean pdf = DocumentTextExtractor.isPdf(filename, contentType, bytes);
        boolean docx = !pdf && DocumentTextExtractor.isDocx(filename, contentType, bytes);

        Document document = documentRepository.save(
                new Document(filename, DocumentType.bank_statement));
        List<FinancialTransaction> transactions;
        if (pdf) {
            String combined = String.join("\n", DocumentTextExtractor.extractPdfPages(bytes, true));
            transactions = parseStatementText(PiiRedactor.redact(combined), document);
        } else if (docx) {
            String extracted = DocumentTextExtractor.extractDocxText(bytes);
            transactions = parseStatementText(PiiRedactor.redact(extracted), document);
        } else {
            transactions = parseCsv(new String(bytes, StandardCharsets.UTF_8), document);
        }

        transactionRepository.saveAll(transactions);
        return new UploadResult(document.getId(), filename, DocumentType.bank_statement.name(),
                transactions.size());
    }

    private List<FinancialTransaction> parseCsv(String csvText, Document document) {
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
            int rowOrder = 1;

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
                                : blankToNull(PiiRedactor.redact(record.get(categoryIndex))),
                        null,
                        rowOrder++));
            }
            if (parsed.isEmpty()) {
                throw new IllegalArgumentException("CSV must contain at least one transaction row");
            }
            return parsed;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the CSV upload", exception);
        }
    }

    private List<FinancialTransaction> parseStatementText(String redactedText, Document document) {
        List<FinancialTransaction> parsed = new ArrayList<>();
        String[] lines = redactedText.split("\\R+");

        LocalDate currentDate = null;
        BigDecimal previousBalance = null;
        StringBuilder currentBlock = new StringBuilder();
        int rowOrder = 1;

        for (String rawLine : lines) {
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (STOP_SECTION.matcher(line).find()) {
                break;
            }

            // Handle pipe-delimited DOCX table rows directly if they match date | merchant | amount [| category]
            if (line.contains("|")) {
                FinancialTransaction tableTx = tryParsePipeRow(line, document, rowOrder);
                if (tableTx != null) {
                    parsed.add(tableTx);
                    rowOrder++;
                    currentBlock.setLength(0);
                    continue;
                }
            }

            if (BALANCE_FORWARD_LINE.matcher(line).find()) {
                List<BigDecimal> balAmounts = extractMoneyTokens(line);
                if (!balAmounts.isEmpty()) {
                    previousBalance = balAmounts.get(balAmounts.size() - 1);
                }
                currentBlock.setLength(0);
                continue;
            }

            if (SKIP_LINE.matcher(line).find()) {
                currentBlock.setLength(0);
                continue;
            }

            Matcher dateMatcher = LEADING_DATE.matcher(line);
            String content = line;
            if (dateMatcher.matches()) {
                LocalDate parsedDate = tryParseDate(dateMatcher.group(1));
                if (parsedDate != null) {
                    currentDate = parsedDate;
                    content = dateMatcher.group(2).trim();
                    // Strip optional secondary Value Date at the start of the remainder
                    Matcher valueDateMatcher = LEADING_DATE.matcher(content);
                    if (valueDateMatcher.matches() && tryParseDate(valueDateMatcher.group(1)) != null) {
                        content = valueDateMatcher.group(2).trim();
                    }
                    // Re-check balance forward / skip after stripping date(s)
                    if (BALANCE_FORWARD_LINE.matcher(content).find()) {
                        List<BigDecimal> balAmounts = extractMoneyTokens(content);
                        if (!balAmounts.isEmpty()) {
                            previousBalance = balAmounts.get(balAmounts.size() - 1);
                        }
                        currentBlock.setLength(0);
                        continue;
                    }
                    if (SKIP_LINE.matcher(content).find()) {
                        currentBlock.setLength(0);
                        continue;
                    }
                }
            }

            if (currentDate == null) {
                continue;
            }

            if (!content.isEmpty()) {
                if (currentBlock.length() > 0) {
                    currentBlock.append(' ');
                }
                currentBlock.append(content);
            }

            // A line ending with monetary amount(s) completes the current transaction (even when multiple
            // transactions share the same date without repeating it).
            if (TRAILING_AMOUNTS_ONLY.matcher(content).matches()) {
                TransactionParseResult txResult = buildBlockTransaction(
                        document, currentDate, currentBlock.toString(), previousBalance, rowOrder);
                if (txResult != null) {
                    parsed.add(txResult.transaction());
                    if (txResult.newBalance() != null) {
                        previousBalance = txResult.newBalance();
                    }
                    rowOrder++;
                }
                currentBlock.setLength(0);
            }
        }

        if (parsed.isEmpty()) {
            throw new IllegalArgumentException(
                    "Could not extract any transaction rows from the uploaded PDF/Word bank statement");
        }
        return parsed;
    }

    private FinancialTransaction tryParsePipeRow(String line, Document document, int rowOrder) {
        String[] cells = line.split("\\s*\\|\\s*");
        if (cells.length < 3) {
            return null;
        }
        LocalDate date = tryParseDate(cells[0]);
        if (date == null) {
            return null;
        }
        BigDecimal amount = tryParseAmount(cells[2]);
        if (amount == null && cells.length >= 4) {
            amount = tryParseAmount(cells[3]);
        }
        if (amount == null) {
            return null;
        }
        String merchant = cells[1].trim();
        if (merchant.isEmpty()) {
            merchant = "Bank Transaction";
        }
        String category = cells.length >= 4 && tryParseAmount(cells[3]) == null
                ? blankToNull(cells[3])
                : inferCategory(merchant);
        return new FinancialTransaction(document, date, merchant, amount, category, null, rowOrder);
    }

    private TransactionParseResult buildBlockTransaction(Document document, LocalDate date, String block,
                                                         BigDecimal previousBalance, int rowOrder) {
        if (block == null || block.isBlank() || SKIP_LINE.matcher(block).find()) {
            return null;
        }
        List<BigDecimal> amounts = new ArrayList<>();
        List<int[]> spans = new ArrayList<>();
        Matcher matcher = MONEY_TOKEN.matcher(block);
        while (matcher.find()) {
            BigDecimal value = tryParseAmount(matcher.group(1));
            if (value != null) {
                amounts.add(value);
                spans.add(new int[]{matcher.start(), matcher.end()});
            }
        }
        if (amounts.isEmpty()) {
            return null;
        }

        BigDecimal rawAmount;
        BigDecimal txBalance = null;
        if (amounts.size() >= 2) {
            rawAmount = amounts.get(amounts.size() - 2);
            txBalance = amounts.get(amounts.size() - 1);
        } else {
            rawAmount = amounts.get(0);
        }

        String cleaned = block.substring(0, spans.get(Math.max(0, spans.size() - (txBalance != null ? 2 : 1)))[0])
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.isEmpty()) {
            cleaned = "Bank Transaction";
        }

        BigDecimal signedAmount = determineSignedAmount(rawAmount, txBalance, previousBalance, cleaned);
        return new TransactionParseResult(
                new FinancialTransaction(document, date, cleaned, signedAmount, inferCategory(cleaned), txBalance, rowOrder),
                txBalance);
    }

    private BigDecimal determineSignedAmount(BigDecimal rawAmount, BigDecimal txBalance,
                                             BigDecimal previousBalance, String description) {
        if (rawAmount.signum() < 0) {
            return rawAmount;
        }
        if (txBalance != null && previousBalance != null) {
            BigDecimal delta = txBalance.subtract(previousBalance);
            if (delta.signum() < 0) {
                return rawAmount.negate();
            }
            if (delta.signum() > 0) {
                return rawAmount;
            }
        }
        if (CREDIT_KEYWORD.matcher(description).find() && !DEBIT_KEYWORD.matcher(description).find()) {
            return rawAmount;
        }
        if (DEBIT_KEYWORD.matcher(description).find()) {
            return rawAmount.negate();
        }
        return rawAmount;
    }

    private List<BigDecimal> extractMoneyTokens(String text) {
        List<BigDecimal> amounts = new ArrayList<>();
        Matcher matcher = MONEY_TOKEN.matcher(text);
        while (matcher.find()) {
            BigDecimal value = tryParseAmount(matcher.group(1));
            if (value != null) {
                amounts.add(value);
            }
        }
        return amounts;
    }

    private String inferCategory(String merchant) {
        String upper = merchant.toUpperCase(Locale.ROOT);
        if (upper.contains("ATM") || upper.contains("CASH")) return "Cash/ATM";
        if (upper.contains("UPI") || upper.contains("NEFT") || upper.contains("IMPS") || upper.contains("RTGS")) {
            return "Transfer";
        }
        if (upper.contains("INTEREST")) return "Interest";
        if (upper.contains("CGST") || upper.contains("SGST") || upper.contains("CHARGES")) return "Bank Charges";
        if (upper.contains("RENT")) return "Rent";
        if (upper.contains("GROCER") || upper.contains("BASKET") || upper.contains("MART")) return "Groceries";
        if (upper.contains("CAFE") || upper.contains("SWIGGY") || upper.contains("ZOMATO")
                || upper.contains("DINING") || upper.contains("HOTEL")) {
            return "Dining";
        }
        if (upper.contains("ELECTRIC") || upper.contains("UTILITY") || upper.contains("WATER") || upper.contains("GAS")) {
            return "Utilities";
        }
        return "Bank Statement";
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

    private LocalDate tryParseDate(String value) {
        String trimmed = value == null ? "" : value.trim();
        for (DateTimeFormatter formatter : DATE_FORMATTERS) {
            try {
                return LocalDate.parse(trimmed, formatter);
            } catch (DateTimeParseException ignored) {
                // Try the next supported input format.
            }
        }
        return null;
    }

    private LocalDate parseDate(String value) {
        LocalDate parsed = tryParseDate(value);
        if (parsed != null) {
            return parsed;
        }
        throw new IllegalArgumentException("Invalid transaction date: " + value);
    }

    private BigDecimal tryParseAmount(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim()
                .replaceAll("(?i)^(?:INR|Rs\\.?)\\s*", "")
                .replaceAll("[₹$€£,\\s]", "");
        boolean negative = normalized.startsWith("(") && normalized.endsWith(")");
        normalized = normalized.replace("(", "").replace(")", "");
        if (!normalized.matches("-?\\d+(?:\\.\\d+)?")) {
            return null;
        }
        try {
            BigDecimal amount = new BigDecimal(normalized);
            return negative ? amount.negate() : amount;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private BigDecimal parseAmount(String value) {
        BigDecimal amount = tryParseAmount(value);
        if (amount != null) {
            return amount;
        }
        throw new IllegalArgumentException("Invalid transaction amount: " + value);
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

    private record TransactionParseResult(FinancialTransaction transaction, BigDecimal newBalance) {
    }
}
