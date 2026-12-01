package com.hoamzdev.pdf_tools.pdf.controller;

import java.util.List;

import com.hoamzdev.pdf_tools.pdf.service.PdfContentService;
import com.hoamzdev.pdf_tools.pdf.service.PdfPageService;
import com.hoamzdev.pdf_tools.pdf.service.PdfSplitService;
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
@RequestMapping("/api/v1/general")
public class PdfGeneralController {
    private final PdfPageService pageService;
    private final PdfSplitService splitService;
    private final PdfContentService contentService;
    private final PdfResponseFactory responses;

    public PdfGeneralController(
            PdfPageService pageService,
            PdfSplitService splitService,
            PdfContentService contentService,
            PdfResponseFactory responses) {
        this.pageService = pageService;
        this.splitService = splitService;
        this.contentService = contentService;
        this.responses = responses;
    }

    @PostMapping(value = "/merge-pdfs", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> mergePdfs(
            @RequestPart("fileInput") List<MultipartFile> fileInput,
            @RequestParam(required = false) String sortType,
            @RequestParam(required = false) Boolean removeCertSign,
            @RequestParam(required = false) Boolean generateToc,
            @RequestParam(required = false) String clientFileIds,
            @RequestParam(required = false) String fileOrder) {
        byte[] pdf = pageService.mergePdfs(fileInput, sortType, removeCertSign, generateToc);
        return responses.pdf(pdf, "merged.pdf");
    }

    @PostMapping(value = "/rearrange-pages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> rearrangePages(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String customMode,
            @RequestParam(required = false) String pageNumbers) {
        byte[] pdf = pageService.rearrangePages(fileInput, customMode, pageNumbers);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-rearranged", ".pdf"));
    }

    @PostMapping(value = "/remove-pages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> removePages(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam String pageNumbers) {
        byte[] pdf = pageService.removePages(fileInput, pageNumbers);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-removed-pages", ".pdf"));
    }

    @PostMapping(value = "/rotate-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> rotatePdf(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam int angle,
            @RequestParam(required = false) String pageNumbers) {
        byte[] pdf = pageService.rotatePages(fileInput, angle, pageNumbers);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-rotated", ".pdf"));
    }

    @PostMapping(value = "/crop", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> crop(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Boolean autoCrop,
            @RequestParam(required = false) String pageNumbers,
            @RequestParam(required = false) Float x,
            @RequestParam(required = false) Float y,
            @RequestParam(required = false) Float width,
            @RequestParam(required = false) Float height,
            @RequestParam(required = false) Boolean removeDataOutsideCrop) {
        byte[] pdf = pageService.cropPages(fileInput, autoCrop, pageNumbers, x, y, width, height,
                removeDataOutsideCrop);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-cropped", ".pdf"));
    }

    @PostMapping(value = "/scale-pages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> scalePages(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Float scaleFactor,
            @RequestParam(required = false) String pageSize,
            @RequestParam(required = false) String orientation,
            @RequestParam(required = false) Float customWidth,
            @RequestParam(required = false) Float customHeight,
            @RequestParam(required = false) String customUnit) {
        byte[] pdf = pageService.scalePages(fileInput, scaleFactor, pageSize, orientation,
                customWidth, customHeight, customUnit);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-scaled", ".pdf"));
    }

    @PostMapping(value = "/multi-page-layout", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> multiPageLayout(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) Integer pagesPerSheet,
            @RequestParam(required = false) Integer rows,
            @RequestParam(required = false) Integer cols,
            @RequestParam(required = false) String orientation,
            @RequestParam(required = false) String arrangement,
            @RequestParam(required = false) String readingDirection,
            @RequestParam(required = false) Float innerMargin,
            @RequestParam(required = false) Float topMargin,
            @RequestParam(required = false) Float bottomMargin,
            @RequestParam(required = false) Float leftMargin,
            @RequestParam(required = false) Float rightMargin,
            @RequestParam(required = false) Boolean addBorder,
            @RequestParam(required = false) Float borderWidth) {
        byte[] pdf = pageService.createPageLayout(fileInput, mode, pagesPerSheet, rows, cols, orientation,
                arrangement, readingDirection, innerMargin, topMargin, bottomMargin, leftMargin, rightMargin,
                addBorder, borderWidth);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-layout", ".pdf"));
    }

    @PostMapping(value = "/booklet-imposition", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> bookletImposition(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Integer pagesPerSheet,
            @RequestParam(required = false) Boolean addBorder,
            @RequestParam(required = false) String spineLocation,
            @RequestParam(required = false) Boolean addGutter,
            @RequestParam(required = false) Float gutterSize,
            @RequestParam(required = false) Boolean doubleSided,
            @RequestParam(required = false) String duplexPass,
            @RequestParam(required = false) Boolean flipOnShortEdge) {
        byte[] pdf = pageService.imposeBooklet(fileInput, pagesPerSheet, addBorder, spineLocation, addGutter,
                gutterSize, doubleSided, duplexPass, flipOnShortEdge);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-booklet", ".pdf"));
    }

    @PostMapping(value = "/pdf-to-single-page", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> pdfToSinglePage(@RequestPart("fileInput") MultipartFile fileInput) {
        byte[] pdf = pageService.combineIntoSinglePage(fileInput);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-single-page", ".pdf"));
    }

    @PostMapping(value = "/remove-image-pdf", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> removeImages(@RequestPart("fileInput") MultipartFile fileInput) {
        byte[] pdf = contentService.removeImages(fileInput);
        return responses.pdf(pdf, PdfResponseFactory.outputFilename(fileInput, "-no-images", ".pdf"));
    }

    @PostMapping(value = "/split-pages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> splitPages(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) String pageNumbers) {
        byte[] zip = splitService.splitByPageBoundaries(fileInput, pageNumbers);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-split", ".zip"));
    }

    @PostMapping(value = "/split-pdf-by-sections", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> splitBySections(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Integer horizontalDivisions,
            @RequestParam(required = false) Integer verticalDivisions,
            @RequestParam(required = false) Boolean merge,
            @RequestParam(required = false) String splitMode,
            @RequestParam(required = false) String pageNumbers) {
        byte[] zip = splitService.splitBySections(fileInput, horizontalDivisions, verticalDivisions,
                merge, splitMode, pageNumbers);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-sections", ".zip"));
    }

    @PostMapping(value = "/split-by-size-or-count", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> splitBySizeOrCount(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Integer splitType,
            @RequestParam(required = false) String splitValue) {
        byte[] zip = splitService.splitBySizeOrCount(fileInput, splitType, splitValue);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-split", ".zip"));
    }

    @PostMapping(value = "/split-pdf-by-chapters", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> splitByChapters(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(required = false) Integer bookmarkLevel,
            @RequestParam(required = false) Boolean includeMetadata,
            @RequestParam(required = false) Boolean allowDuplicates) {
        byte[] zip = splitService.splitByBookmarks(fileInput, bookmarkLevel, includeMetadata, allowDuplicates);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-chapters", ".zip"));
    }

    @PostMapping(value = "/split-for-poster-print", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<byte[]> splitForPosterPrint(
            @RequestPart("fileInput") MultipartFile fileInput,
            @RequestParam(defaultValue = "A4") String pageSize,
            @RequestParam(required = false) Integer xFactor,
            @RequestParam(required = false) Integer yFactor,
            @RequestParam(required = false) Boolean rightToLeft) {
        byte[] zip = splitService.splitForPosterPrint(fileInput, pageSize, xFactor, yFactor, rightToLeft);
        return responses.zip(zip, PdfResponseFactory.outputFilename(fileInput, "-poster", ".zip"));
    }
}
