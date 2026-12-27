package com.clauseguard.api;

import com.clauseguard.model.Clause;
import com.clauseguard.model.FinancialTransaction;
import com.clauseguard.repository.ClauseRepository;
import com.clauseguard.repository.DocumentRepository;
import com.clauseguard.repository.TransactionRepository;
import com.clauseguard.service.UploadResult;
import com.clauseguard.util.PiiRedactor;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class DocumentUploadIntegrationTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private TransactionRepository transactionRepository;

    @Autowired
    private ClauseRepository clauseRepository;

    @Test
    void bankStatementUploadPersistsRedactedTransactions() throws Exception {
        String csv = "date,merchant,amount,category\n"
                + "2025-01-02,Corner Market,\"₹1,250.50\",Groceries\n"
                + "2025-01-03,Mobile 9876543210,500,Utilities\n"
                + "2025-01-04,Account 123456789012,9876543210.00,Transfer\n";
        MockMultipartFile file = new MockMultipartFile(
                "file", "statement.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8));

        var result = mockMvc.perform(multipart("/documents/bank-statement").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rowsStored").value(3))
                .andReturn();

        UploadResult response = objectMapper.readValue(
                result.getResponse().getContentAsString(), UploadResult.class);
        var document = documentRepository.findById(response.documentId()).orElseThrow();
        List<FinancialTransaction> rows = transactionRepository.findByDocumentId(document.getId());
        assertThat(document.getType().name()).isEqualTo("bank_statement");
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).getAmount()).isEqualByComparingTo(new BigDecimal("1250.50"));
        assertThat(rows.get(1).getMerchant()).isEqualTo("Mobile [REDACTED]");
        assertThat(rows.get(2).getAmount()).isEqualByComparingTo(new BigDecimal("9876543210.00"));
        assertThat(rows.get(2).getMerchant()).isEqualTo("Account [REDACTED]");
        assertThat(PiiRedactor.redact("9876543210.00")).isEqualTo("[REDACTED].00");
    }

    @Test
    void rentalAgreementUploadPersistsRedactedParagraphsAndGeneratedSearchVector() throws Exception {
        String text = "The monthly rent is 25,000 rupees.\n\n"
                + "The tenant may terminate this agreement with 60 days notice. Contact 9876543210.";
        MockMultipartFile file = new MockMultipartFile(
                "file", "lease.txt", "text/plain", text.getBytes(StandardCharsets.UTF_8));

        var result = mockMvc.perform(multipart("/documents/rental-agreement").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rowsStored").value(2))
                .andReturn();

        UploadResult response = objectMapper.readValue(
                result.getResponse().getContentAsString(), UploadResult.class);
        var document = documentRepository.findById(response.documentId()).orElseThrow();
        List<Clause> rows = clauseRepository.findByDocumentId(document.getId());
        assertThat(document.getType().name()).isEqualTo("rental_agreement");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).getPageNumber()).isEqualTo(1);
        assertThat(rows.get(1).getText()).contains("[REDACTED]");

        assertThat(clauseRepository.findSearchVectorsByDocumentId(document.getId()))
                .hasSize(2)
                .allSatisfy(vector -> assertThat(vector).isNotBlank());
    }

    @Test
    void rentalAgreementPdfUsesActualPageBoundaries() throws Exception {
        byte[] pdfBytes;
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            writePdfPage(pdf, "Landlord shall maintain the heating system.");
            writePdfPage(pdf, "Tenant owes rent on the fifth day each month.");
            pdf.save(output);
            pdfBytes = output.toByteArray();
        }
        MockMultipartFile file = new MockMultipartFile(
                "file", "agreement.pdf", "application/pdf", pdfBytes);

        var result = mockMvc.perform(multipart("/documents/rental-agreement").file(file))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rowsStored").value(2))
                .andReturn();

        UploadResult response = objectMapper.readValue(
                result.getResponse().getContentAsString(), UploadResult.class);
        List<Clause> rows = clauseRepository.findByDocumentId(response.documentId());
        assertThat(rows).extracting(Clause::getPageNumber).containsExactlyInAnyOrder(1, 2);
    }

    @Test
    void bankStatementPdfAndDocxUploadPersistRedactedTransactions() throws Exception {
        byte[] pdfBytes;
        try (PDDocument pdf = new PDDocument(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            writePdfLines(pdf, List.of(
                    "16 Jun 19 16 Jun 19 BALANCE FORWARD 114,453.65",
                    "17 Jun 19 16 Jun 19 ATM WITHDRAWAL SELF-SWITCH",
                    "1,500.00 112,953.65",
                    "18 Jun 19 18 Jun 19 ATM WITHDRAWAL SELF-SWITCH 1,500.00 111,453.65",
                    "PURCHASE ANANDA VILAS HOTEL 966.00 110,487.65",
                    "CRADJ/UPI/AXB/REFUND 1,035.49 111,523.14",
                    "TOTAL 1,035.49 3,966.00 111,523.14"));
            pdf.save(output);
            pdfBytes = output.toByteArray();
        }
        MockMultipartFile pdfFile = new MockMultipartFile(
                "file", "statement.pdf", "application/pdf", pdfBytes);

        var pdfResult = mockMvc.perform(multipart("/documents/bank-statement").file(pdfFile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rowsStored").value(4))
                .andReturn();
        UploadResult pdfUpload = objectMapper.readValue(
                pdfResult.getResponse().getContentAsString(), UploadResult.class);
        List<FinancialTransaction> pdfRows = transactionRepository.findByDocumentId(pdfUpload.documentId());
        assertThat(pdfRows).hasSize(4);
        assertThat(pdfRows).extracting(FinancialTransaction::getAmount)
                .containsExactlyInAnyOrder(
                        new BigDecimal("-1500.00"),
                        new BigDecimal("-1500.00"),
                        new BigDecimal("-966.00"),
                        new BigDecimal("1035.49"));
        assertThat(pdfRows).extracting(FinancialTransaction::getBalance)
                .contains(new BigDecimal("111523.14"));

        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFTable table = doc.createTable(2, 4);
            setRow(table.getRow(0), "2025-02-01", "BigBasket", "1250.00", "Groceries");
            setRow(table.getRow(1), "2025-02-05", "Mobile 9876543210", "500.00", "Utilities");
            doc.write(out);
            docxBytes = out.toByteArray();
        }
        MockMultipartFile docxFile = new MockMultipartFile(
                "file",
                "statement.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                docxBytes);

        var docxResult = mockMvc.perform(multipart("/documents/bank-statement").file(docxFile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rowsStored").value(2))
                .andReturn();
        UploadResult docxUpload = objectMapper.readValue(
                docxResult.getResponse().getContentAsString(), UploadResult.class);
        List<FinancialTransaction> docxRows = transactionRepository.findByDocumentId(docxUpload.documentId());
        assertThat(docxRows).hasSize(2);
        assertThat(docxRows).anyMatch(tx -> tx.getMerchant().contains("[REDACTED]"));
    }

    @Test
    void rentalAgreementDocxUploadPersistsRedactedClauses() throws Exception {
        byte[] docxBytes;
        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            XWPFParagraph p1 = doc.createParagraph();
            p1.createRun().setText("Monthly rent is INR 25,000.00 due on the 5th.");
            XWPFParagraph p2 = doc.createParagraph();
            p2.createRun().setText("Tenant may terminate with 60 days written notice. Call 9876543210.");
            doc.write(out);
            docxBytes = out.toByteArray();
        }
        MockMultipartFile docxFile = new MockMultipartFile(
                "file",
                "lease.docx",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                docxBytes);

        var result = mockMvc.perform(multipart("/documents/rental-agreement").file(docxFile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.rowsStored").value(2))
                .andReturn();
        UploadResult upload = objectMapper.readValue(
                result.getResponse().getContentAsString(), UploadResult.class);
        List<Clause> clauses = clauseRepository.findByDocumentId(upload.documentId());
        assertThat(clauses).hasSize(2);
        assertThat(clauses).anyMatch(c -> c.getText().contains("[REDACTED]"));
    }

    private void setRow(XWPFTableRow row, String c0, String c1, String c2, String c3) {
        row.getCell(0).setText(c0);
        row.getCell(1).setText(c1);
        row.getCell(2).setText(c2);
        row.getCell(3).setText(c3);
    }

    private void writePdfLines(PDDocument pdf, List<String> lines) throws IOException {
        PDPage page = new PDPage();
        pdf.addPage(page);
        try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
            content.beginText();
            content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
            content.newLineAtOffset(50, 700);
            for (String line : lines) {
                content.showText(line);
                content.newLineAtOffset(0, -18);
            }
            content.endText();
        }
    }

    private void writePdfPage(PDDocument pdf, String text) throws IOException {
        PDPage page = new PDPage();
        pdf.addPage(page);
        try (PDPageContentStream content = new PDPageContentStream(pdf, page)) {
            content.beginText();
            content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
            content.newLineAtOffset(50, 700);
            content.showText(text);
            content.endText();
        }
    }
}
