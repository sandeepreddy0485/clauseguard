package com.clauseguard.service;

import com.clauseguard.model.Clause;
import com.clauseguard.model.Document;
import com.clauseguard.model.DocumentType;
import com.clauseguard.repository.ClauseRepository;
import com.clauseguard.repository.DocumentRepository;
import com.clauseguard.util.DocumentTextExtractor;
import com.clauseguard.util.PiiRedactor;
import com.clauseguard.util.UploadedFilename;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
public class RentalAgreementIngestionService {
    private static final int PAGE_CHARACTER_BUDGET = 3000;
    private static final int PAGE_LINE_BUDGET = 50;

    private final DocumentRepository documentRepository;
    private final ClauseRepository clauseRepository;

    public RentalAgreementIngestionService(DocumentRepository documentRepository,
                                           ClauseRepository clauseRepository) {
        this.documentRepository = documentRepository;
        this.clauseRepository = clauseRepository;
    }

    @Transactional
    public UploadResult ingest(String originalFilename, String contentType, byte[] bytes) {
        String filename = UploadedFilename.sanitize(originalFilename);
        List<PageText> pages;
        if (DocumentTextExtractor.isPdf(filename, contentType, bytes)) {
            pages = extractPdfPages(bytes);
        } else if (DocumentTextExtractor.isDocx(filename, contentType, bytes)) {
            pages = plainTextPages(PiiRedactor.redact(DocumentTextExtractor.extractDocxText(bytes)));
        } else {
            if (contentType != null && !contentType.startsWith("text/")
                    && !contentType.equalsIgnoreCase("application/octet-stream")) {
                throw new IllegalArgumentException(
                        "Rental agreement must be plain text (.txt), PDF (.pdf), or Word (.docx)");
            }
            pages = plainTextPages(PiiRedactor.redact(new String(bytes, StandardCharsets.UTF_8)));
        }

        Document document = documentRepository.save(
                new Document(filename, DocumentType.rental_agreement));
        List<Clause> clauses = splitIntoClauses(document, pages);
        if (clauses.isEmpty()) {
            throw new IllegalArgumentException("Rental agreement must contain readable text");
        }
        clauseRepository.saveAll(clauses);
        return new UploadResult(document.getId(), filename, DocumentType.rental_agreement.name(),
                clauses.size());
    }

    private List<PageText> extractPdfPages(byte[] bytes) {
        List<String> rawPages = DocumentTextExtractor.extractPdfPages(bytes, false);
        List<PageText> pages = new ArrayList<>(rawPages.size());
        for (int i = 0; i < rawPages.size(); i++) {
            pages.add(new PageText(i + 1, PiiRedactor.redact(rawPages.get(i))));
        }
        return pages;
    }

    private List<PageText> plainTextPages(String redactedText) {
        String[] paragraphs = redactedText.split("\\R\\s*\\R+");
        List<PageText> pages = new ArrayList<>();
        StringBuilder currentPage = new StringBuilder();
        int pageNumber = 1;
        int pageLines = 0;
        for (String paragraph : paragraphs) {
            String trimmed = paragraph.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int paragraphLines = (int) trimmed.lines().count();
            if (currentPage.length() > 0
                    && (currentPage.length() + trimmed.length() > PAGE_CHARACTER_BUDGET
                    || pageLines + paragraphLines > PAGE_LINE_BUDGET)) {
                pages.add(new PageText(pageNumber++, currentPage.toString()));
                currentPage.setLength(0);
                pageLines = 0;
            }
            if (currentPage.length() > 0) {
                currentPage.append("\n\n");
            }
            currentPage.append(trimmed);
            pageLines += paragraphLines;
        }
        if (currentPage.length() > 0) {
            pages.add(new PageText(pageNumber, currentPage.toString()));
        }
        return pages;
    }

    private List<Clause> splitIntoClauses(Document document, List<PageText> pages) {
        List<Clause> clauses = new ArrayList<>();
        for (PageText page : pages) {
            for (String paragraph : page.text().split("\\R\\s*\\R+")) {
                String text = paragraph.trim();
                if (!text.isEmpty()) {
                    clauses.add(new Clause(document, page.number(), text));
                }
            }
        }
        return clauses;
    }

    private record PageText(int number, String text) {
    }
}
