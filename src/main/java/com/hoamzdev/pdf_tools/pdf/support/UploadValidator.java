package com.hoamzdev.pdf_tools.pdf.support;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import javax.imageio.ImageIO;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class UploadValidator {
    public static final long MAX_BYTES = 100L * 1024 * 1024;
    private static final int PDF_HEADER_SCAN_LIMIT = 1024;
    private static final Set<String> OFFICE_EXTENSIONS = Set.of(
            "doc", "docx", "odt", "rtf", "xls", "xlsx", "ods", "csv",
            "ppt", "pptx", "odp", "txt");

    public void validatePdf(MultipartFile file) {
        validateNonEmpty(file, "fileInput");
        byte[] head = readHead(file, PDF_HEADER_SCAN_LIMIT);
        String header = new String(head, StandardCharsets.US_ASCII);
        if (!header.contains("%PDF-")) {
            throw PdfException.badRequest("invalid_pdf", "Uploaded file is not a valid PDF.");
        }
    }

    public void validatePdfs(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw PdfException.badRequest("missing_files", "At least one PDF file is required.");
        }
        validateBatchSize(files);
        for (MultipartFile file : files) {
            validatePdf(file);
        }
    }

    public BufferedImage validateImage(MultipartFile file) {
        validateNonEmpty(file, "fileInput");
        try (InputStream in = file.getInputStream()) {
            BufferedImage image = ImageIO.read(in);
            if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
                throw PdfException.badRequest("invalid_image",
                        "Unsupported or corrupted image file: " + safeName(file));
            }
            return image;
        } catch (IOException ex) {
            throw PdfException.badRequest("invalid_image", "Failed to read image file: " + safeName(file));
        }
    }

    public void validateImages(List<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw PdfException.badRequest("missing_files", "At least one image file is required.");
        }
        validateBatchSize(files);
        for (MultipartFile file : files) {
            validateImage(file);
        }
    }

    public void validateOffice(MultipartFile file) {
        validateNonEmpty(file, "fileInput");
        String ext = extensionOf(file.getOriginalFilename());
        if (!OFFICE_EXTENSIONS.contains(ext)) {
            throw PdfException.badRequest("unsupported_office_format",
                    "Unsupported document extension: " + (ext.isEmpty() ? "<none>" : ext));
        }
    }

    public void validateZip(MultipartFile file, String fieldName) {
        validateNonEmpty(file, fieldName);
        byte[] head = readHead(file, 4);
        if (head.length < 2 || head[0] != 'P' || head[1] != 'K') {
            throw PdfException.badRequest("invalid_zip", "Uploaded file is not a valid ZIP archive.");
        }
    }

    public void validateBatchSize(Collection<MultipartFile> files) {
        if (files == null || files.isEmpty()) {
            throw PdfException.badRequest("missing_files", "No files uploaded.");
        }
        long total = 0L;
        for (MultipartFile file : files) {
            if (file == null) {
                continue;
            }
            if (file.getSize() > MAX_BYTES) {
                throw new PdfException(HttpStatus.PAYLOAD_TOO_LARGE, "upload_too_large",
                        "File exceeds the 100 MB limit.");
            }
            total += file.getSize();
            if (total > MAX_BYTES) {
                throw new PdfException(HttpStatus.PAYLOAD_TOO_LARGE, "upload_too_large",
                        "Combined uploaded files exceed the 100 MB limit.");
            }
        }
    }

    public void validateNonEmpty(MultipartFile file, String fieldName) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw PdfException.badRequest("empty_file", "Uploaded file '" + fieldName + "' must not be empty.");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new PdfException(HttpStatus.PAYLOAD_TOO_LARGE, "upload_too_large",
                    "File exceeds the 100 MB limit.");
        }
    }

    public static boolean looksLikeImageBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return false;
        }
        try (var in = new ByteArrayInputStream(bytes)) {
            return ImageIO.read(in) != null;
        } catch (IOException ex) {
            return false;
        }
    }

    public static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static byte[] readHead(MultipartFile file, int maxBytes) {
        try (InputStream in = file.getInputStream()) {
            return in.readNBytes(maxBytes);
        } catch (IOException ex) {
            throw PdfException.badRequest("unreadable_upload", "Could not read uploaded file.");
        }
    }

    private static String safeName(MultipartFile file) {
        return file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
    }
}
