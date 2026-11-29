package com.hoamzdev.pdf_tools.pdf.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import org.springframework.stereotype.Service;

@Service
public class ZipOutputService {

    public byte[] zipPdfs(List<ZipEntryData> entries) {
        return zipEntries(entries);
    }

    public byte[] zipImages(List<ZipEntryData> entries) {
        return zipEntries(entries);
    }

    public byte[] zipAttachments(List<ZipEntryData> entries) {
        return zipEntries(entries);
    }

    public byte[] zipEntries(List<ZipEntryData> entries) {
        if (entries == null || entries.isEmpty()) {
            throw PdfException.unprocessable("empty_zip_result", "No output files were produced to archive.");
        }
        try (var baos = new ByteArrayOutputStream(); var zos = new ZipOutputStream(baos)) {
            Set<String> usedNames = new HashSet<>();
            for (ZipEntryData entry : entries) {
                if (entry == null || entry.bytes() == null || entry.bytes().length == 0) {
                    continue;
                }
                String uniqueName = deduplicateName(
                        TempWorkspaceService.sanitizeFilename(entry.filename(), "entry.bin"), usedNames);
                zos.putNextEntry(new ZipEntry(uniqueName));
                zos.write(entry.bytes());
                zos.closeEntry();
            }
            if (usedNames.isEmpty()) {
                throw PdfException.unprocessable("empty_zip_result", "No non-empty files were produced.");
            }
            zos.finish();
            byte[] zipBytes = baos.toByteArray();
            if (zipBytes.length == 0) {
                throw PdfException.internal("empty_zip", "Generated ZIP archive was empty.", null);
            }
            return zipBytes;
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("zip_creation_failed", "Failed to create ZIP archive.", ex);
        }
    }

    private static String deduplicateName(String name, Set<String> usedNames) {
        if (usedNames.add(name)) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : "";
        for (int i = 2; i < 10_000; i++) {
            String candidate = base + " (" + i + ")" + ext;
            if (usedNames.add(candidate)) {
                return candidate;
            }
        }
        throw PdfException.internal("zip_name_collision", "Too many duplicate entry names in ZIP.", null);
    }

    public record ZipEntryData(String filename, byte[] bytes) {}
}
