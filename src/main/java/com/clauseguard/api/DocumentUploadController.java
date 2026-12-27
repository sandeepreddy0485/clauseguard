package com.clauseguard.api;

import com.clauseguard.service.BankStatementIngestionService;
import com.clauseguard.service.RentalAgreementIngestionService;
import com.clauseguard.service.UploadResult;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/documents")
public class DocumentUploadController {
    private final BankStatementIngestionService bankStatementService;
    private final RentalAgreementIngestionService rentalAgreementService;

    public DocumentUploadController(BankStatementIngestionService bankStatementService,
                                    RentalAgreementIngestionService rentalAgreementService) {
        this.bankStatementService = bankStatementService;
        this.rentalAgreementService = rentalAgreementService;
    }

    @PostMapping(value = "/bank-statement", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadResult> uploadBankStatement(@RequestParam("file") MultipartFile file) {
        UploadResult result = bankStatementService.ingest(
                requiredFilename(file), file.getContentType(), readBytes(file));
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @PostMapping(value = "/rental-agreement", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadResult> uploadRentalAgreement(@RequestParam("file") MultipartFile file) {
        UploadResult result = rentalAgreementService.ingest(
                requiredFilename(file), file.getContentType(), readBytes(file));
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    private String requiredFilename(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank()) {
            throw new IllegalArgumentException("Uploaded file must have a filename");
        }
        return filename;
    }

    private String readUtf8(MultipartFile file) {
        return new String(readBytes(file), java.nio.charset.StandardCharsets.UTF_8);
    }

    private byte[] readBytes(MultipartFile file) {
        try {
            return file.getBytes();
        } catch (IOException exception) {
            throw new IllegalArgumentException("Could not read the uploaded file", exception);
        }
    }
}

@RestControllerAdvice
class UploadExceptionHandler {
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<UploadError> handleInvalidUpload(IllegalArgumentException exception) {
        return ResponseEntity.badRequest().body(new UploadError(exception.getMessage()));
    }

    record UploadError(String error) {
    }
}
