package com.clauseguard.util;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class DocumentTextExtractor {
    private static final String DOCX_MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private DocumentTextExtractor() {
    }

    public static boolean isPdf(String filename, String contentType, byte[] bytes) {
        boolean pdfContentType = contentType != null
                && contentType.toLowerCase(Locale.ROOT).contains("application/pdf");
        boolean pdfExtension = filename.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean pdfSignature = bytes.length >= 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D'
                && bytes[3] == 'F' && bytes[4] == '-';
        if ((pdfContentType || pdfExtension) && !pdfSignature) {
            throw new IllegalArgumentException("The uploaded PDF does not have a valid PDF signature");
        }
        return pdfContentType || pdfExtension || pdfSignature;
    }

    public static boolean isDocx(String filename, String contentType, byte[] bytes) {
        String lowerName = filename.toLowerCase(Locale.ROOT);
        if (lowerName.endsWith(".doc") && !lowerName.endsWith(".docx")) {
            throw new IllegalArgumentException(
                    "Legacy .doc binary format is not supported; please upload .docx, .pdf, or .csv/.txt");
        }
        boolean docxContentType = contentType != null
                && contentType.toLowerCase(Locale.ROOT).contains(DOCX_MIME);
        boolean docxExtension = lowerName.endsWith(".docx");
        boolean zipSignature = bytes.length >= 4
                && bytes[0] == 'P' && bytes[1] == 'K' && bytes[2] == 0x03 && bytes[3] == 0x04;
        if ((docxContentType || docxExtension) && !zipSignature) {
            throw new IllegalArgumentException("The uploaded Word (.docx) file is not a valid .docx archive");
        }
        return docxContentType || docxExtension;
    }

    public static List<String> extractPdfPages(byte[] bytes, boolean sortByPosition) {
        try (PDDocument document = Loader.loadPDF(bytes)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(sortByPosition);
            List<String> pages = new ArrayList<>();
            for (int page = 1; page <= document.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                pages.add(stripper.getText(document));
            }
            return pages;
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the PDF upload", exception);
        }
    }

    public static String extractDocxText(byte[] bytes) {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(bytes))) {
            StringBuilder out = new StringBuilder();
            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    String text = paragraph.getText();
                    if (text != null && !text.isBlank()) {
                        if (out.length() > 0) {
                            out.append("\n\n");
                        }
                        out.append(text.trim());
                    }
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        String rowText = row.getTableCells().stream()
                                .map(XWPFTableCell::getText)
                                .map(cell -> cell == null ? "" : cell.replaceAll("\\s+", " ").trim())
                                .collect(Collectors.joining(" | "));
                        if (!rowText.replace("|", "").trim().isEmpty()) {
                            if (out.length() > 0) {
                                out.append('\n');
                            }
                            out.append(rowText);
                        }
                    }
                }
            }
            return out.toString();
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the Word (.docx) upload", exception);
        }
    }
}
