package com.hoamzdev.pdf_tools.pdf.controller;

import com.hoamzdev.pdf_tools.pdf.service.PdfSecurityService;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/security")
public class PdfSecurityController {
    private final PdfSecurityService securityService;
    private final PdfResponseFactory responses;

    public PdfSecurityController(PdfSecurityService securityService, PdfResponseFactory responses) {
        this.securityService = securityService;
        this.responses = responses;
    }

    @PostMapping(value = "/prepare-pdf-session", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> prepareSession(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) String endpoint) {
        byte[] pdf = securityService.prepareSession(fileInput, password, endpoint);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-unlocked", ".pdf"));
    }

    @PostMapping(value = "/restore-pdf-protection", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> restoreProtection(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestPart("sourceFile") MultipartFile sourceFile,
            @RequestParam(required = false) String password) {
        byte[] pdf = securityService.restoreProtection(fileInput, sourceFile, password);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-protected", ".pdf"));
    }

    @PostMapping(value = "/add-password", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> addPassword(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) String ownerPassword,
            @RequestParam(required = false) Integer keyLength,
            @RequestParam(required = false) String sourcePassword,
            @RequestParam(required = false) Boolean preserveExisting,
            @RequestParam(required = false) Boolean preventAssembly,
            @RequestParam(required = false) Boolean preventExtractContent,
            @RequestParam(required = false) Boolean preventExtractForAccessibility,
            @RequestParam(required = false) Boolean preventFillInForm,
            @RequestParam(required = false) Boolean preventModify,
            @RequestParam(required = false) Boolean preventModifyAnnotations,
            @RequestParam(required = false) Boolean preventPrinting,
            @RequestParam(required = false) Boolean preventPrintingFaithful) {
        byte[] pdf = securityService.addPassword(fileInput, password, ownerPassword, keyLength, sourcePassword,
                preserveExisting, preventAssembly, preventExtractContent, preventExtractForAccessibility,
                preventFillInForm, preventModify, preventModifyAnnotations, preventPrinting,
                preventPrintingFaithful);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-encrypted", ".pdf"));
    }

    @PostMapping(value = "/remove-password", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> removePassword(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String password,
            @RequestParam(required = false) String ownerPassword,
            @RequestParam(required = false) String sourcePassword,
            @RequestParam(required = false) String retainedOpeningPassword,
            @RequestParam(required = false) Boolean removeAll) {
        byte[] pdf = securityService.removePassword(fileInput, password, ownerPassword, sourcePassword,
                retainedOpeningPassword, removeAll);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-decrypted", ".pdf"));
    }

    @PostMapping(value = "/add-watermark", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> addWatermark(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String watermarkType,
            @RequestParam(required = false) String watermarkText,
            @RequestPart(value = "watermarkImage", required = false) MultipartFile watermarkImage,
            @RequestParam(required = false) Float fontSize,
            @RequestParam(required = false) Float rotation,
            @RequestParam(required = false) Float opacity,
            @RequestParam(required = false) Integer widthSpacer,
            @RequestParam(required = false) Integer heightSpacer,
            @RequestParam(required = false) String alphabet,
            @RequestParam(required = false) String customColor,
            @RequestParam(required = false) Boolean convertPDFToImage) {
        byte[] pdf = securityService.addWatermark(fileInput, watermarkType, watermarkText, watermarkImage,
                fontSize, rotation, opacity, widthSpacer, heightSpacer, alphabet, customColor, convertPDFToImage);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-watermarked", ".pdf"));
    }
}
