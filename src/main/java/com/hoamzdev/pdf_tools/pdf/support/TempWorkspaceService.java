package com.hoamzdev.pdf_tools.pdf.support;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.UUID;
import java.util.stream.Stream;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class TempWorkspaceService {
    private static final Logger log = LoggerFactory.getLogger(TempWorkspaceService.class);

    private final Path baseDirectory;

    public TempWorkspaceService(PdfProperties properties) {
        this.baseDirectory = properties.tempDirectory().toAbsolutePath().normalize();
    }

    public Workspace createWorkspace() {
        try {
            Files.createDirectories(baseDirectory);
            Path dir = Files.createDirectory(baseDirectory.resolve("req-" + UUID.randomUUID()));
            return new Workspace(dir, this);
        } catch (IOException ex) {
            throw PdfException.internal("workspace_creation_failed", "Failed to create temporary workspace.", ex);
        }
    }

    public Path resolveInput(Workspace workspace, MultipartFile file, String fallbackName) {
        String safeName = sanitizeFilename(file != null ? file.getOriginalFilename() : null, fallbackName);
        Path target = uniquePath(workspace.directory(), safeName);
        if (file != null) {
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                throw PdfException.internal("workspace_write_failed", "Failed to stage uploaded file.", ex);
            }
        }
        return target;
    }

    public Path resolveOutput(Workspace workspace, String filename) {
        String safeName = sanitizeFilename(filename, "output.bin");
        Path resolved = workspace.directory().resolve(safeName).normalize();
        if (!resolved.startsWith(workspace.directory())) {
            throw PdfException.badRequest("invalid_filename", "Invalid output filename.");
        }
        return resolved;
    }

    public void cleanup(Workspace workspace) {
        if (workspace == null) {
            return;
        }
        Path dir = workspace.directory();
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ex) {
                    log.warn("Failed to delete temporary path {}: {}", path, ex.getMessage());
                }
            });
        } catch (IOException ex) {
            log.warn("Failed to walk temporary workspace {}: {}", dir, ex.getMessage());
        }
    }

    public static String sanitizeFilename(String raw, String fallback) {
        String candidate = (raw == null || raw.isBlank()) ? fallback : raw;
        int slash = Math.max(candidate.lastIndexOf('/'), candidate.lastIndexOf('\\'));
        if (slash >= 0) {
            candidate = candidate.substring(slash + 1);
        }
        candidate = candidate.replaceAll("[\\p{Cntrl}\\\\/*?:\"<>|]", "_").trim();
        while (candidate.startsWith(".")) {
            candidate = candidate.substring(1);
        }
        if (candidate.isBlank()) {
            candidate = fallback;
        }
        if (candidate.length() > 160) {
            int dot = candidate.lastIndexOf('.');
            String ext = (dot > 0 && candidate.length() - dot <= 16) ? candidate.substring(dot) : "";
            candidate = candidate.substring(0, 160 - ext.length()) + ext;
        }
        return candidate;
    }

    private static Path uniquePath(Path dir, String filename) {
        Path candidate = dir.resolve(filename).normalize();
        if (!candidate.startsWith(dir)) {
            throw PdfException.badRequest("invalid_filename", "Invalid filename.");
        }
        if (!Files.exists(candidate)) {
            return candidate;
        }
        int dot = filename.lastIndexOf('.');
        String base = dot > 0 ? filename.substring(0, dot) : filename;
        String ext = dot > 0 ? filename.substring(dot) : "";
        for (int i = 2; i < 10_000; i++) {
            Path next = dir.resolve(base + "-" + i + ext).normalize();
            if (!Files.exists(next)) {
                return next;
            }
        }
        return dir.resolve(UUID.randomUUID() + ext);
    }

    public record Workspace(Path directory, TempWorkspaceService owner) implements AutoCloseable {
        @Override
        public void close() {
            owner.cleanup(this);
        }
    }
}
