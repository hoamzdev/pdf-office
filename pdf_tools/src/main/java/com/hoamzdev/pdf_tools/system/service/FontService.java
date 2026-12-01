package com.hoamzdev.pdf_tools.system.service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import com.hoamzdev.pdf_tools.config.properties.PdfProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;

@Service
public class FontService {
    private static final Set<String> ALLOWED_EXTENSIONS = Set.of(".ttf", ".otf", ".woff", ".woff2", ".ttc");

    private final List<Path> fontDirectories;
    private volatile Map<String, Path> indexedFonts;

    public FontService(PdfProperties properties) {
        this.fontDirectories = properties.fontDirectories();
    }

    public Optional<FontAsset> loadFont(String filename) {
        if (!isSafeFontFilename(filename)) {
            return Optional.empty();
        }
        MediaType mediaType = mediaTypeFor(filename);
        if (mediaType == null) {
            return Optional.empty();
        }
        Path path = fontIndex().get(filename);
        if (path != null && Files.isRegularFile(path) && Files.isReadable(path)) {
            try {
                return Optional.of(new FontAsset(Files.readAllBytes(path), mediaType));
            } catch (IOException ignored) {
                return Optional.empty();
            }
        }
        ClassPathResource resource = new ClassPathResource("fonts/" + filename);
        if (resource.exists() && resource.isReadable()) {
            try (var in = resource.getInputStream()) {
                return Optional.of(new FontAsset(in.readAllBytes(), mediaType));
            } catch (IOException ignored) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    public Optional<Path> findSystemFont(String... candidateFilenames) {
        Map<String, Path> index = fontIndex();
        for (String candidate : candidateFilenames) {
            if (candidate == null || candidate.isBlank()) {
                continue;
            }
            Path path = index.get(candidate);
            if (path != null && Files.isRegularFile(path)) {
                return Optional.of(path);
            }
        }
        return Optional.empty();
    }

    private Map<String, Path> fontIndex() {
        Map<String, Path> current = indexedFonts;
        if (current != null) {
            return current;
        }
        Map<String, Path> scanned = new ConcurrentHashMap<>();
        for (Path dir : fontDirectories) {
            if (dir == null || !Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> walk = Files.walk(dir)) {
                walk.filter(Files::isRegularFile).forEach(file -> {
                    String name = file.getFileName().toString();
                    if (mediaTypeFor(name) != null) {
                        scanned.putIfAbsent(name, file);
                    }
                });
            } catch (IOException ignored) {
                // Skip unreadable directories without failing startup or requests.
            }
        }
        indexedFonts = Map.copyOf(scanned);
        return indexedFonts;
    }

    private static boolean isSafeFontFilename(String filename) {
        return filename != null
                && !filename.isBlank()
                && !filename.contains("/")
                && !filename.contains("\\")
                && !filename.contains("..")
                && filename.indexOf('\0') < 0;
    }

    private static MediaType mediaTypeFor(String filename) {
        String lower = filename.toLowerCase(Locale.ROOT);
        int dot = lower.lastIndexOf('.');
        if (dot < 0) {
            return null;
        }
        String ext = lower.substring(dot);
        if (!ALLOWED_EXTENSIONS.contains(ext)) {
            return null;
        }
        return switch (ext) {
            case ".ttf" -> MediaType.parseMediaType("font/ttf");
            case ".otf" -> MediaType.parseMediaType("font/otf");
            case ".woff" -> MediaType.parseMediaType("font/woff");
            case ".woff2" -> MediaType.parseMediaType("font/woff2");
            case ".ttc" -> MediaType.parseMediaType("font/collection");
            default -> null;
        };
    }

    public record FontAsset(byte[] bytes, MediaType mediaType) {}
}
