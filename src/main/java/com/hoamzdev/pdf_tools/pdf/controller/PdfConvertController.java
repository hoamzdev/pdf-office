package com.hoamzdev.pdf_tools.pdf.controller;

import java.nio.charset.StandardCharsets;
import java.util.List;

import com.hoamzdev.pdf_tools.pdf.service.OfficeConversionService;
import com.hoamzdev.pdf_tools.pdf.service.PdfImageAndDocumentConvertService;
import com.hoamzdev.pdf_tools.pdf.service.PdfTextAndTableConvertService;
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
@RequestMapping("/api/v1/convert")
public class PdfConvertController {
    private static final MediaType MEDIA_DOCX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
    private static final MediaType MEDIA_XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    private static final MediaType MEDIA_PPTX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation");
    private static final MediaType MEDIA_CSV = MediaType.parseMediaType("text/csv");
    private static final MediaType MEDIA_MARKDOWN = MediaType.parseMediaType("text/markdown");
    private static final MediaType MEDIA_RTF = MediaType.parseMediaType("application/rtf");

    private final OfficeConversionService officeService;
    private final PdfImageAndDocumentConvertService imageAndDocService;
    private final PdfTextAndTableConvertService textAndTableService;
    private final PdfResponseFactory responses;

    public PdfConvertController(
            OfficeConversionService officeService,
            PdfImageAndDocumentConvertService imageAndDocService,
            PdfTextAndTableConvertService textAndTableService,
            PdfResponseFactory responses) {
        this.officeService = officeService;
        this.imageAndDocService = imageAndDocService;
        this.textAndTableService = textAndTableService;
        this.responses = responses;
    }

    @PostMapping(value = "/file/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> convertOfficeToPdf(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Boolean useStirlingOfficeConvert) {
        byte[] pdf = officeService.convertOfficeToPdf(fileInput, useStirlingOfficeConvert);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "", ".pdf"));
    }

    @PostMapping(value = "/img/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> imagesToPdf(
            @RequestPart("fileInput") List<MultipartFile> fileInput,
            @RequestParam(required = false) String fitOption,
            @RequestParam(required = false) String colorType,
            @RequestParam(required = false) Boolean autoRotate) {
        byte[] pdf = imageAndDocService.imagesToPdf(fileInput, fitOption, colorType, autoRotate);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput.get(0), "", ".pdf"));
    }

    @PostMapping(value = "/pdf/img", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToImages(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String imageFormat,
            @RequestParam(required = false) String colorType,
            @RequestParam(required = false) Integer dpi,
            @RequestParam(required = false) Boolean includeAnnotations,
            @RequestParam(required = false) String pageNumbers,
            @RequestParam(required = false) String singleOrMultiple) {
        var result = imageAndDocService.pdfToImages(
                fileInput, imageFormat, colorType, dpi, includeAnnotations, pageNumbers, singleOrMultiple);
        return responses.binary(result.bytes(), result.mediaType(), result.filename());
    }

    @PostMapping(value = "/pdf/text", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToTextOrRtf(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(defaultValue = "txt") String outputFormat) {
        byte[] bytes = textAndTableService.pdfToTextOrRtf(fileInput, outputFormat);
        boolean isRtf = "rtf".equalsIgnoreCase(outputFormat);
        MediaType type = isRtf ? MEDIA_RTF : new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);
        return responses.binary(bytes, type, PdfResponseFactory.outputFilename(fileInput, "", isRtf ? ".rtf" : ".txt"));
    }

    @PostMapping(value = "/pdf/word", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToWord(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(defaultValue = "docx") String outputFormat) {
        byte[] bytes = textAndTableService.pdfToWord(fileInput, outputFormat);
        return responses.binary(bytes, MEDIA_DOCX, PdfResponseFactory.outputFilename(fileInput, "", ".docx"));
    }

    @PostMapping(value = "/pdf/presentation", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToPresentation(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(defaultValue = "pptx") String outputFormat) {
        byte[] bytes = textAndTableService.pdfToPresentation(fileInput, outputFormat);
        return responses.binary(bytes, MEDIA_PPTX, PdfResponseFactory.outputFilename(fileInput, "", ".pptx"));
    }

    @PostMapping(value = "/pdf/csv", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToCsv(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String pageNumbers) {
        byte[] bytes = textAndTableService.pdfToCsv(fileInput, pageNumbers);
        return responses.binary(bytes, MEDIA_CSV, PdfResponseFactory.outputFilename(fileInput, "", ".csv"));
    }

    @PostMapping(value = "/pdf/xlsx", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToSpreadsheet(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String pageNumbers) {
        byte[] bytes = textAndTableService.pdfToSpreadsheet(fileInput, pageNumbers);
        return responses.binary(bytes, MEDIA_XLSX, PdfResponseFactory.outputFilename(fileInput, "", ".xlsx"));
    }

    @PostMapping(value = "/pdf/markdown", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToMarkdown(@RequestPart("fileInput") MultipartFile fileInput) {
        byte[] bytes = textAndTableService.pdfToMarkdown(fileInput);
        return responses.binary(bytes, MEDIA_MARKDOWN, PdfResponseFactory.outputFilename(fileInput, "", ".md"));
    }

    @PostMapping(value = "/pdf/xml", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToXml(@RequestPart("fileInput") MultipartFile fileInput) {
        byte[] bytes = textAndTableService.pdfToXml(fileInput);
        return responses.binary(bytes, MediaType.APPLICATION_XML, PdfResponseFactory.outputFilename(fileInput, "", ".xml"));
    }

    @PostMapping(value = "/svg/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> svgToPdf(
            @RequestPart("fileInput") List<MultipartFile> fileInput,
            @RequestParam(required = false) Boolean combineIntoSinglePdf) {
        var result = imageAndDocService.svgToPdf(fileInput, combineIntoSinglePdf);
        return responses.binary(result.bytes(), result.mediaType(), result.filename());
    }

    @PostMapping(value = "/markdown/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> markdownToPdf(@RequestPart("fileInput") MultipartFile fileInput) {
        byte[] pdf = imageAndDocService.markdownToPdf(fileInput);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "", ".pdf"));
    }

    @PostMapping(value = "/cbz/pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> cbzToPdf(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Boolean optimizeForEbook) {
        byte[] pdf = imageAndDocService.cbzToPdf(fileInput, optimizeForEbook);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "", ".pdf"));
    }

    @PostMapping(value = "/pdf/cbz", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToCbz(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Integer dpi) {
        byte[] cbz = imageAndDocService.pdfToCbz(fileInput, dpi);
        return responses.binary(cbz, MediaType.parseMediaType("application/vnd.comicbook+zip"),
                PdfResponseFactory.outputFilename(fileInput, "", ".cbz"));
    }
}
