package com.hoamzdev.pdf_tools.pdf.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.support.LibreOfficeProcessRunner;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import com.hoamzdev.pdf_tools.pdf.support.TempWorkspaceService;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class OfficeConversionService {
    private final UploadValidator validator;
    private final TempWorkspaceService workspaceService;
    private final LibreOfficeProcessRunner processRunner;

    public OfficeConversionService(
            UploadValidator validator,
            TempWorkspaceService workspaceService,
            LibreOfficeProcessRunner processRunner) {
        this.validator = validator;
        this.workspaceService = workspaceService;
        this.processRunner = processRunner;
    }

    public byte[] convertOfficeToPdf(MultipartFile file, Boolean useStirlingOfficeConvert) {
        if (Boolean.TRUE.equals(useStirlingOfficeConvert)) {
            throw PdfException.badRequest("stirling_office_not_supported",
                    "Stirling Office cloud/external engine is disabled in this backend. Omit useStirlingOfficeConvert or set false.");
        }
        validator.validateOffice(file);
        String ext = UploadValidator.extensionOf(file.getOriginalFilename());
        String exportFilter = resolveExportFilter(ext);

        try (var ws = workspaceService.createWorkspace()) {
            Path inputPath = workspaceService.resolveInput(ws, file, "document." + ext);
            Path outputDir = Files.createDirectory(ws.directory().resolve("out"));

            processRunner.runConversion(ws.directory(), inputPath, outputDir, exportFilter);

            Path expectedPdf = outputDir.resolve(PdfResponseFactory.baseName(
                    inputPath.getFileName().toString(), "document") + ".pdf");
            Path actualPdf = Files.isRegularFile(expectedPdf) ? expectedPdf : findSinglePdf(outputDir);
            if (actualPdf == null || !Files.isRegularFile(actualPdf) || Files.size(actualPdf) == 0) {
                throw PdfException.unprocessable("libreoffice_empty_output",
                        "LibreOffice did not produce a non-empty PDF output file.");
            }
            byte[] bytes = Files.readAllBytes(actualPdf);
            if (!startsWithPdfHeader(bytes)) {
                throw PdfException.unprocessable("libreoffice_invalid_output",
                        "LibreOffice output is not a valid PDF document.");
            }
            return bytes;
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("office_conversion_failed", "Failed to convert Office file to PDF.", ex);
        }
    }

    public static String resolveExportFilter(String ext) {
        return switch (ext.toLowerCase(Locale.ROOT)) {
            case "xls", "xlsx", "ods", "csv" -> "pdf:calc_pdf_Export";
            case "ppt", "pptx", "odp" -> "pdf:impress_pdf_Export";
            default -> "pdf:writer_pdf_Export";
        };
    }

    private static Path findSinglePdf(Path outputDir) throws IOException {
        try (Stream<Path> list = Files.list(outputDir)) {
            return list
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf"))
                    .findFirst()
                    .orElse(null);
        }
    }

    private static boolean startsWithPdfHeader(byte[] bytes) {
        if (bytes.length < 5) {
            return false;
        }
        String head = new String(bytes, 0, Math.min(bytes.length, 1024), StandardCharsets.US_ASCII);
        return head.contains("%PDF-");
    }
}
