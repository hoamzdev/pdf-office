package com.hoamzdev.pdf_tools.pdf.dto;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

public final class PdfDtos {
    private PdfDtos() {}

    public record AutoRotatePageResult(
            int pageNumber,
            int currentRotation,
            int correction,
            Integer confidence,
            String method,
            boolean apply,
            String note) {}

    public record AutoRotateReport(
            List<AutoRotatePageResult> pages,
            int totalPages,
            int pagesToRotate,
            int detectedByText,
            int detectedByOsd,
            int inferred,
            int undetected) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AttachmentInfo(
            String filename,
            Long size,
            String contentType,
            String description,
            String creationDate,
            String modificationDate) {}

    public record AttachmentRenameOp(String oldName, String newName) {}

    public record BatchAttachmentOps(
            List<AttachmentRenameOp> renames,
            List<String> deletions) {}
}
