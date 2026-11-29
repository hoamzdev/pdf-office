package com.hoamzdev.pdf_tools.pdf.support;

import java.nio.charset.StandardCharsets;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class PdfResponseFactory {
    public static final MediaType APPLICATION_ZIP = MediaType.parseMediaType("application/zip");

    public ResponseEntity<byte[]> pdf(byte[] bytes, String filename) {
        return binary(bytes, MediaType.APPLICATION_PDF, ensureExtension(filename, ".pdf"));
    }

    public ResponseEntity<byte[]> zip(byte[] bytes, String filename) {
        return binary(bytes, APPLICATION_ZIP, ensureExtension(filename, ".zip"));
    }

    public ResponseEntity<byte[]> binary(byte[] bytes, MediaType mediaType, String filename) {
        if (bytes == null || bytes.length == 0) {
            throw PdfException.internal("empty_output", "Generated output file was empty.", null);
        }
        MediaType effectiveType = mediaType == null ? MediaType.APPLICATION_OCTET_STREAM : mediaType;
        return ResponseEntity.ok()
                .headers(downloadHeaders(filename))
                .contentType(effectiveType)
                .contentLength(bytes.length)
                .body(bytes);
    }

    public HttpHeaders downloadHeaders(String filename) {
        String safe = TempWorkspaceService.sanitizeFilename(filename, "output.bin");
        String asciiFallback = toAsciiFallback(safe);
        HttpHeaders headers = new HttpHeaders();
        // Always include quoted ASCII filename for legacy parsers plus UTF-8 filename* when needed.
        if (asciiFallback.equals(safe)) {
            headers.setContentDisposition(ContentDisposition.attachment().filename(asciiFallback).build());
        } else {
            String encoded = ContentDisposition.attachment()
                    .filename(safe, StandardCharsets.UTF_8)
                    .build()
                    .toString();
            // Ensure classic filename="..." is also present alongside filename*=UTF-8''.
            headers.set(HttpHeaders.CONTENT_DISPOSITION,
                    "attachment; filename=\"" + asciiFallback + "\"; " + encoded.substring("attachment; ".length()));
        }
        return headers;
    }

    public static String outputFilename(MultipartFile source, String suffix, String newExtension) {
        String base = baseName(source != null ? source.getOriginalFilename() : null, "document");
        String ext = newExtension.startsWith(".") ? newExtension : "." + newExtension;
        return (suffix == null || suffix.isBlank()) ? base + ext : base + suffix + ext;
    }

    public static String baseName(String filename, String fallback) {
        String safe = TempWorkspaceService.sanitizeFilename(filename, fallback);
        int dot = safe.lastIndexOf('.');
        return dot > 0 ? safe.substring(0, dot) : safe;
    }

    private static String ensureExtension(String filename, String ext) {
        String safe = TempWorkspaceService.sanitizeFilename(filename, "output" + ext);
        return safe.toLowerCase().endsWith(ext) ? safe : safe + ext;
    }

    private static String toAsciiFallback(String filename) {
        StringBuilder sb = new StringBuilder(filename.length());
        for (int i = 0; i < filename.length(); i++) {
            char c = filename.charAt(i);
            if (c >= 32 && c <= 126 && c != '"' && c != '\\') {
                sb.append(c);
            } else {
                sb.append('_');
            }
        }
        String result = sb.toString().trim();
        return result.isEmpty() ? "output.bin" : result;
    }
}
