package com.clauseguard.service;

import com.clauseguard.model.Clause;
import com.clauseguard.model.Document;
import com.clauseguard.model.DocumentType;
import com.clauseguard.repository.ClauseRepository;
import com.clauseguard.repository.DocumentRepository;
import com.clauseguard.util.PiiRedactor;
import com.clauseguard.util.UploadedFilename;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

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
        List<PageText> pages = isPdf(filename, contentType, bytes)
                ? extractPdfPages(bytes)
                : plainTextPages(bytes);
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
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            List<PageText> pages = new ArrayList<>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages.add(new PageText(page, PiiRedactor.redact(stripper.getText(document))));
            }
            return pages;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the PDF upload", exception);
        }
    }

    private List<PageText> plainTextPages(byte[] bytes) {
        String text = PiiRedactor.redact(new String(bytes, StandardCharsets.UTF_8));
        String[] paragraphs = text.split("\\R\\s*\\R+");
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

    private boolean isPdf(String filename, String contentType, byte[] bytes) {
        boolean pdfContentType = contentType != null
                && contentType.toLowerCase(Locale.ROOT).contains("application/pdf");
        boolean pdfExtension = filename.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean pdfSignature = bytes.length >= 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D'
                && bytes[3] == 'F' && bytes[4] == '-';
        if ((pdfContentType || pdfExtension) && !pdfSignature) {
            throw new IllegalArgumentException("The uploaded PDF does not have a valid PDF signature");
        }
        if (!pdfContentType && !pdfExtension && !pdfSignature
                && contentType != null && !contentType.startsWith("text/")) {
            throw new IllegalArgumentException("Rental agreement must be plain text or a PDF");
        }
        return pdfContentType || pdfExtension || pdfSignature;
    }

    private record PageText(int number, String text) {
    }
}
