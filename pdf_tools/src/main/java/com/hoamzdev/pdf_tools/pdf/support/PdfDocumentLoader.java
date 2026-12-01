package com.hoamzdev.pdf_tools.pdf.support;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.RandomAccessReadBuffer;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.pdmodel.interactive.digitalsignature.PDSignature;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
public class PdfDocumentLoader {
    private final UploadValidator validator;

    public PdfDocumentLoader(UploadValidator validator) {
        this.validator = validator;
    }

    public PDDocument open(MultipartFile file) {
        return openWithPassword(file, null);
    }

    public PDDocument openWithPassword(MultipartFile file, String password) {
        validator.validatePdf(file);
        try {
            byte[] bytes = file.getBytes();
            return openBytesWithPassword(bytes, password);
        } catch (IOException ex) {
            throw PdfException.badRequest("unreadable_upload", "Could not read uploaded PDF.");
        }
    }

    public PDDocument openBytesWithPassword(byte[] bytes, String password) {
        try {
            if (password == null) {
                return Loader.loadPDF(new RandomAccessReadBuffer(bytes));
            }
            return Loader.loadPDF(new RandomAccessReadBuffer(bytes), password);
        } catch (InvalidPasswordException ex) {
            if (password == null || password.isEmpty()) {
                throw PdfException.passwordRequired();
            }
            throw PdfException.invalidPassword();
        } catch (IOException ex) {
            throw PdfException.badRequest("invalid_pdf", "Uploaded file is not a valid or readable PDF.");
        }
    }

    public boolean opensWithoutPassword(byte[] bytes) {
        try (PDDocument ignored = Loader.loadPDF(new RandomAccessReadBuffer(bytes), "")) {
            return true;
        } catch (IOException ex) {
            return false;
        }
    }

    public void checkPermissions(PDDocument document, boolean requireModify, boolean blockSigned) {
        AccessPermission permission = document.getCurrentAccessPermission();
        if (requireModify && permission != null && !permission.isOwnerPermission() && !permission.canModify()) {
            throw PdfException.permissionDenied("PDF owner permissions prohibit modifying this document.");
        }
        if (blockSigned && hasDigitalSignatures(document)) {
            throw PdfException.permissionDenied("Digitally signed PDFs cannot be modified without stripping signatures.");
        }
    }

    public boolean hasDigitalSignatures(PDDocument document) {
        List<PDSignature> signatures = document.getSignatureDictionaries();
        return signatures != null && !signatures.isEmpty();
    }

    public byte[] saveToBytes(PDDocument document) {
        return saveToBytes(document, CompressParameters.DEFAULT_COMPRESSION);
    }

    public byte[] saveToBytes(PDDocument document, CompressParameters compressParameters) {
        try (var out = new ByteArrayOutputStream()) {
            document.save(out, compressParameters);
            byte[] bytes = out.toByteArray();
            if (bytes.length == 0) {
                throw PdfException.internal("empty_pdf_output", "Generated PDF output was empty.", null);
            }
            return bytes;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_save_failed", "Failed to write output PDF.", ex);
        }
    }
}
