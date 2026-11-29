package com.hoamzdev.pdf_tools.pdf.controller;

import java.util.List;

import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AttachmentInfo;
import com.hoamzdev.pdf_tools.pdf.service.PdfAttachmentService;
import com.hoamzdev.pdf_tools.pdf.service.PdfContentService;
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
@RequestMapping("/api/v1/misc")
public class PdfMiscController {
    private final PdfContentService contentService;
    private final PdfAttachmentService attachmentService;
    private final PdfResponseFactory responses;

    public PdfMiscController(
            PdfContentService contentService,
            PdfAttachmentService attachmentService,
            PdfResponseFactory responses) {
        this.contentService = contentService;
        this.attachmentService = attachmentService;
        this.responses = responses;
    }

    @PostMapping(value = "/add-page-numbers", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> addPageNumbers(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String customMargin,
            @RequestParam(required = false) Integer position,
            @RequestParam(required = false) Float fontSize,
            @RequestParam(required = false) String fontType,
            @RequestParam(required = false) String fontColor,
            @RequestParam(required = false) Integer startingNumber,
            @RequestParam(required = false) String pagesToNumber,
            @RequestParam(required = false) String pageNumbers,
            @RequestParam(required = false) String customText,
            @RequestParam(required = false) Integer zeroPad) {
        byte[] pdf = contentService.addPageNumbers(fileInput, customMargin, position, fontSize, fontType,
                fontColor, startingNumber, pagesToNumber, pageNumbers, customText, zeroPad);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-numbered", ".pdf"));
    }

    @PostMapping(value = "/remove-blanks", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> removeBlanks(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Integer threshold,
            @RequestParam(required = false) Float whitePercent) {
        byte[] zip = contentService.removeBlankPages(fileInput, threshold, whitePercent);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-no-blanks", ".zip"));
    }

    @PostMapping(value = "/extract-images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> extractImages(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String format) {
        byte[] zip = contentService.extractImages(fileInput, format);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-images", ".zip"));
    }

    @PostMapping(value = "/compress-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> compressPdf(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Integer optimizeLevel,
            @RequestParam(required = false) Boolean grayscale,
            @RequestParam(required = false) Boolean lineArt,
            @RequestParam(required = false) Integer lineArtThreshold,
            @RequestParam(required = false) Integer lineArtEdgeLevel,
            @RequestParam(required = false) Boolean linearize,
            @RequestParam(required = false) Boolean normalize,
            @RequestParam(required = false) String expectedOutputSize) {
        byte[] pdf = contentService.compressPdf(fileInput, optimizeLevel, grayscale, lineArt,
                lineArtThreshold, lineArtEdgeLevel, linearize, normalize, expectedOutputSize);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-compressed", ".pdf"));
    }

    @PostMapping(value = "/auto-rotate-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> autoRotatePdf(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String detectionMode,
            @RequestParam(required = false) Double confidenceThreshold,
            @RequestParam(required = false) Boolean inferUndetected,
            @RequestParam(required = false) Boolean dryRun) {
        Object result = contentService.analyzePageOrientation(fileInput, detectionMode, confidenceThreshold,
                inferUndetected, dryRun);
        if (result instanceof byte[] pdfBytes) {
            return responses.pdf(pdfBytes, PdfResponseFactory.outputFilename(fileInput, "-rotated", ".pdf"));
        }
        return ResponseEntity.ok(result);
    }

    @PostMapping(value = "/list-attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public List<AttachmentInfo> listAttachments(@RequestPart("fileInput") MultipartFile fileInput) {
        return attachmentService.listAttachments(fileInput);
    }

    @PostMapping(value = "/add-attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> addAttachments(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestPart("attachments") List<MultipartFile> attachments) {
        byte[] pdf = attachmentService.addAttachments(fileInput, attachments);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-with-attachments", ".pdf"));
    }

    @PostMapping(value = "/rename-attachment", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> renameAttachment(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam String attachmentName,
            @RequestParam String newName) {
        byte[] pdf = attachmentService.renameAttachment(fileInput, attachmentName, newName);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-renamed-attachment", ".pdf"));
    }

    @PostMapping(value = "/delete-attachment", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> deleteAttachment(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam String attachmentName) {
        byte[] pdf = attachmentService.deleteAttachment(fileInput, attachmentName);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-deleted-attachment", ".pdf"));
    }

    @PostMapping(value = "/extract-attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> extractAttachments(@RequestPart("fileInput") MultipartFile fileInput) {
        byte[] zip = attachmentService.extractAttachments(fileInput);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-attachments", ".zip"));
    }

    @PostMapping(value = "/extract-single-attachment", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> extractSingleAttachment(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam String attachmentName) {
        var extracted = attachmentService.extractSingleAttachment(fileInput, attachmentName);
        return responses.binary(extracted.bytes(), extracted.mediaType(), extracted.filename());
    }

    @PostMapping(value = "/batch-process-attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> batchProcessAttachments(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String opsJson,
            @RequestPart(value = "attachments", required = false) List<MultipartFile> attachments) {
        byte[] pdf = attachmentService.applyBatchAttachmentOperations(fileInput, opsJson, attachments);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-attachments-updated", ".pdf"));
    }
}
