package com.hoamzdev.pdf_tools.pdf.support;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import org.springframework.stereotype.Component;

@Component
public class LibreOfficeProfileFactory {

    public ProfileLocation createIsolatedProfileUri(Path workspaceDir) {
        try {
            Path profileDir = Files.createDirectory(workspaceDir.resolve("lo-" + UUID.randomUUID()));
            return new ProfileLocation(profileDir, profileDir.toUri().toASCIIString());
        } catch (IOException ex) {
            throw PdfException.internal("libreoffice_profile_failed",
                    "Failed to create isolated LibreOffice user profile.", ex);
        }
    }

    public record ProfileLocation(Path directory, String uri) {}
}
