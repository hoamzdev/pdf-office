package com.hoamzdev.pdf_tools.config.properties;

import java.time.Duration;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.libre-office")
public record LibreOfficeProperties(
        @NotBlank String executable,
        @Min(1) @Max(4) int maxConcurrentProcesses,
        @NotNull @DurationMin(seconds = 1) Duration processTimeout,
        @NotNull @DurationMin(seconds = 1) Duration acquireTimeout) {
}
