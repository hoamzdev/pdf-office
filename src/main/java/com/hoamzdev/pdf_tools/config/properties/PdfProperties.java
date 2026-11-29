package com.hoamzdev.pdf_tools.config.properties;

import java.nio.file.Path;

import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.pdf")
public record PdfProperties(@NotNull Path tempDirectory) {
}
