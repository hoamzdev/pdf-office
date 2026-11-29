package com.hoamzdev.pdf_tools.config.properties;

import java.nio.file.Path;
import java.util.List;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.pdf")
public record PdfProperties(
        @NotNull Path tempDirectory,
        List<Path> fontDirectories) {

    public PdfProperties {
        fontDirectories = (fontDirectories == null || fontDirectories.isEmpty())
                ? List.of(Path.of("/usr/share/fonts"))
                : List.copyOf(fontDirectories);
    }
}
