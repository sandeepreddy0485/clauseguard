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
