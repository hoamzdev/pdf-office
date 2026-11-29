package com.hoamzdev.pdf_tools.config.properties;

import java.net.URI;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.auth.google")
public record GoogleAuthProperties(
        @DefaultValue("") @NotNull
        @Pattern(regexp = "(?:[A-Za-z0-9_-]+\\.apps\\.googleusercontent\\.com)?",
                message = "must be empty or a Google OAuth client ID")
        String clientId,
        @DefaultValue("") @NotNull String clientSecret,
        @NotNull URI redirectUri,
        @NotNull URI frontendUrl) {

    @Override
    public String toString() {
        return "GoogleAuthProperties[clientId=" + clientId + ", clientSecret=REDACTED, redirectUri="
                + redirectUri + ", frontendUrl=" + frontendUrl + "]";
    }
}
