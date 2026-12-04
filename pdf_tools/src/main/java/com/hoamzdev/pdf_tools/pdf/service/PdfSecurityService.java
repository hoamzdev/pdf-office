package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import javax.imageio.ImageIO;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.system.service.FontService;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSString;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.PDEncryption;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.encryption.StandardSecurityHandler;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PdfSecurityService {
    private static final Set<String> READ_ONLY_ENDPOINTS = Set.of(
            "view-pdf",
            "list-attachments", "misc/list-attachments",
            "extract-attachments", "misc/extract-attachments",
            "extract-single-attachment", "misc/extract-single-attachment",
            "extract-images", "misc/extract-images",
            "auto-rotate-pdf", "misc/auto-rotate-pdf",
            "pdf-to-img", "pdf/img", "convert/pdf/img",
            "pdf-to-text", "pdf/text", "convert/pdf/text",
            "pdf-to-word", "pdf/word", "convert/pdf/word",
            "pdf-to-presentation", "pdf/presentation", "convert/pdf/presentation",
            "pdf-to-csv", "pdf/csv", "convert/pdf/csv",
            "pdf-to-xlsx", "pdf/xlsx", "convert/pdf/xlsx",
            "pdf-to-markdown", "pdf/markdown", "convert/pdf/markdown",
            "pdf-to-xml", "pdf/xml", "convert/pdf/xml",
            "pdf-to-cbz", "pdf/cbz", "convert/pdf/cbz");

    private static final Set<String> VALID_ALPHABETS = Set.of(
            "roman", "arabic", "japanese", "korean", "chinese", "thai");

    private final PdfDocumentLoader loader;
    private final UploadValidator validator;
    private final FontService fontService;

    public PdfSecurityService(PdfDocumentLoader loader, UploadValidator validator, FontService fontService) {
        this.loader = loader;
        this.validator = validator;
        this.fontService = fontService;
    }

    public byte[] prepareSession(MultipartFile file, String password, String endpoint) {
        try (PDDocument doc = loader.openWithPassword(file, password)) {
            boolean modifying = !isReadOnlyEndpoint(endpoint);
            loader.checkPermissions(doc, modifying, modifying);
            doc.setAllSecurityToBeRemoved(true);
            return loader.saveToBytes(doc);
        } catch (IOException ex) {
            throw PdfException.internal("prepare_session_failed", "Failed to prepare PDF session.", ex);
        }
    }

    public byte[] restoreProtection(MultipartFile file, MultipartFile sourceFile, String password) {
        validator.validatePdf(file);
        validator.validatePdf(sourceFile);
        byte[] sourceBytes;
        try {
            sourceBytes = sourceFile.getBytes();
        } catch (IOException ex) {
            throw PdfException.badRequest("unreadable_upload", "Could not read source PDF.");
        }

        try (PDDocument sourceDoc = loader.openBytesWithPassword(sourceBytes, password);
             PDDocument targetDoc = loader.open(file)) {
            if (loader.hasDigitalSignatures(sourceDoc)) {
                throw PdfException.unprocessable("cannot_restore_signature",
                        "Digital signatures cannot be restored after modifying the PDF.");
            }
            if (!sourceDoc.isEncrypted()) {
                return loader.saveToBytes(targetDoc);
            }
            AccessPermission sourcePerm = sourceDoc.getCurrentAccessPermission();
            if (sourcePerm == null || !sourcePerm.isOwnerPermission()) {
                throw PdfException.unprocessable("cannot_restore_protection",
                        "Owner password is required to faithfully restore original PDF protection.");
            }

            PDEncryption enc = sourceDoc.getEncryption();
            String suppliedPwd = password != null ? password : "";
            boolean openWithoutPassword = loader.opensWithoutPassword(sourceBytes);
            String userPwd;
            if (openWithoutPassword) {
                userPwd = "";
            } else if (matchesUserPassword(sourceDoc, enc, suppliedPwd)) {
                userPwd = suppliedPwd;
            } else {
                throw PdfException.unprocessable("cannot_restore_protection",
                        "Source PDF has a separate opening password that cannot be recovered from the owner password.");
            }

            // Read actual encrypted /P restriction flags instead of getCurrentAccessPermission(),
            // because owner unlock sets all current permissions to true in memory.
            AccessPermission restored = enc != null
                    ? copyPermissionFlags(new AccessPermission(enc.getPermissions()))
                    : copyPermissionFlags(sourcePerm);
            int keyLength = resolveExistingKeyLength(enc);
            var policy = new StandardProtectionPolicy(suppliedPwd, userPwd, restored);
            policy.setEncryptionKeyLength(keyLength);
            policy.setPreferAES(keyLength >= 128);
            targetDoc.protect(policy);
            return loader.saveToBytes(targetDoc);
        } catch (IOException ex) {
            throw PdfException.internal("restore_protection_failed", "Failed to restore PDF protection.", ex);
        }
    }

    public byte[] addPassword(
            MultipartFile file,
            String password,
            String ownerPassword,
            Integer keyLength,
            String sourcePassword,
            Boolean preserveExisting,
            Boolean preventAssembly,
            Boolean preventExtractContent,
            Boolean preventExtractForAccessibility,
            Boolean preventFillInForm,
            Boolean preventModify,
            Boolean preventModifyAnnotations,
            Boolean preventPrinting,
            Boolean preventPrintingFaithful) {
        int bits = keyLength == null ? 256 : keyLength;
        if (bits != 40 && bits != 128 && bits != 256) {
            throw PdfException.badRequest("invalid_key_length", "keyLength must be 40, 128, or 256.");
        }
        String userPwd = password == null ? "" : password;
        String ownerPwd = ownerPassword == null ? "" : ownerPassword;
        boolean hasRestrictions = isTrue(preventAssembly) || isTrue(preventExtractContent)
                || isTrue(preventExtractForAccessibility) || isTrue(preventFillInForm)
                || isTrue(preventModify) || isTrue(preventModifyAnnotations)
                || isTrue(preventPrinting) || isTrue(preventPrintingFaithful);

        if (userPwd.isEmpty() && ownerPwd.isEmpty() && !hasRestrictions) {
            throw PdfException.badRequest("missing_password", "Provide a password, ownerPassword, or permission restriction.");
        }

        String openPwd = firstNonBlank(sourcePassword, ownerPassword, password);
        try (PDDocument doc = loader.openWithPassword(file, openPwd)) {
            AccessPermission permission;
            if (isTrue(preserveExisting) && doc.isEncrypted()) {
                AccessPermission existing = doc.getCurrentAccessPermission();
                if (existing == null || !existing.isOwnerPermission()) {
                    throw PdfException.permissionDenied("Owner password is required to modify existing protection.");
                }
                permission = copyPermissionFlags(existing);
            } else {
                permission = new AccessPermission();
            }

            if (preventAssembly != null) {
                permission.setCanAssembleDocument(!preventAssembly);
            }
            if (preventExtractContent != null) {
                permission.setCanExtractContent(!preventExtractContent);
            }
            if (preventExtractForAccessibility != null) {
                permission.setCanExtractForAccessibility(!preventExtractForAccessibility);
            }
            if (preventFillInForm != null) {
                permission.setCanFillInForm(!preventFillInForm);
            }
            if (preventModify != null) {
                permission.setCanModify(!preventModify);
            }
            if (preventModifyAnnotations != null) {
                permission.setCanModifyAnnotations(!preventModifyAnnotations);
            }
            if (preventPrinting != null) {
                permission.setCanPrint(!preventPrinting);
            }
            if (preventPrintingFaithful != null) {
                permission.setCanPrintFaithful(!preventPrintingFaithful);
            }

            String effectiveOwner = !ownerPwd.isEmpty() ? ownerPwd : userPwd;
            var policy = new StandardProtectionPolicy(effectiveOwner, userPwd, permission);
            policy.setEncryptionKeyLength(bits);
            policy.setPreferAES(bits >= 128);
            doc.protect(policy);
            return loader.saveToBytes(doc);
        } catch (IOException ex) {
            throw PdfException.internal("add_password_failed", "Failed to encrypt PDF.", ex);
        }
    }

    public byte[] removePassword(
            MultipartFile file,
            String password,
            String ownerPassword,
            String sourcePassword,
            String retainedOpeningPassword,
            Boolean removeAll) {
        String effectivePwd = firstNonBlank(sourcePassword, ownerPassword, password);
        try (PDDocument doc = loader.openWithPassword(file, effectivePwd)) {
            if (!doc.isEncrypted()) {
                return loader.saveToBytes(doc);
            }
            AccessPermission current = doc.getCurrentAccessPermission();
            if (current != null && !current.isOwnerPermission()) {
                throw PdfException.permissionDenied("Owner password is required to remove PDF protection.");
            }
            boolean keepOpening = !isTrue(removeAll)
                    && retainedOpeningPassword != null
                    && !retainedOpeningPassword.isEmpty();
            if (keepOpening) {
                var policy = new StandardProtectionPolicy(
                        retainedOpeningPassword, retainedOpeningPassword, new AccessPermission());
                policy.setEncryptionKeyLength(256);
                policy.setPreferAES(true);
                doc.protect(policy);
            } else {
                doc.setAllSecurityToBeRemoved(true);
            }
            return loader.saveToBytes(doc);
        } catch (IOException ex) {
            throw PdfException.internal("remove_password_failed", "Failed to remove PDF password.", ex);
        }
    }

    public byte[] addWatermark(
            MultipartFile file,
            String watermarkType,
            String watermarkText,
            MultipartFile watermarkImage,
            Float fontSize,
            Float rotation,
            Float opacity,
            Integer widthSpacer,
            Integer heightSpacer,
            String alphabet,
            String customColor,
            Boolean convertPDFToImage) {
        String type = (watermarkType == null || watermarkType.isBlank())
                ? "text"
                : watermarkType.trim().toLowerCase(Locale.ROOT);
        float alpha = opacity == null ? 0.5f : opacity;
        if (alpha < 0.0f || alpha > 1.0f) {
            throw PdfException.badRequest("invalid_opacity", "Opacity must be between 0.0 and 1.0.");
        }
        float size = fontSize == null ? 30f : Math.max(4f, fontSize);
        float angleDeg = rotation == null ? 45f : rotation;
        int stepX = widthSpacer == null ? 50 : Math.max(10, widthSpacer);
        int stepY = heightSpacer == null ? 50 : Math.max(10, heightSpacer);
        String normalizedAlphabet = normalizeAlphabet(alphabet);
        Color color = parseColor(customColor);

        BufferedImage imageData = null;
        if ("image".equals(type)) {
            if (watermarkImage == null || watermarkImage.isEmpty()) {
                throw PdfException.badRequest("missing_watermark_image", "watermarkImage is required for image watermarks.");
            }
            imageData = validator.validateImage(watermarkImage);
        } else if ("text".equals(type)) {
            if (watermarkText == null || watermarkText.isBlank()) {
                throw PdfException.badRequest("missing_watermark_text", "watermarkText is required for text watermarks.");
            }
        } else {
            throw PdfException.badRequest("invalid_watermark_type", "watermarkType must be 'text' or 'image'.");
        }

        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            PDFont font = "text".equals(type) ? resolveFont(doc, normalizedAlphabet) : null;
            PDImageXObject pdImage = imageData != null ? LosslessFactory.createFromImage(doc, imageData) : null;

            PDExtendedGraphicsState gs = new PDExtendedGraphicsState();
            gs.setNonStrokingAlphaConstant(alpha);
            gs.setStrokingAlphaConstant(alpha);

            for (PDPage page : doc.getPages()) {
                PDRectangle mediaBox = page.getMediaBox();
                try (PDPageContentStream cs = new PDPageContentStream(
                        doc, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                    cs.saveGraphicsState();
                    cs.setGraphicsStateParameters(gs);
                    if ("text".equals(type)) {
                        drawTiledTextWatermark(cs, mediaBox, font, watermarkText, size, angleDeg, stepX, stepY, color);
                    } else {
                        drawTiledImageWatermark(cs, mediaBox, pdImage, angleDeg, stepX, stepY);
                    }
                    cs.restoreGraphicsState();
                }
            }

            if (isTrue(convertPDFToImage)) {
                return rasterizeDocument(doc);
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("watermark_failed", "Failed to apply watermark.", ex);
        }
    }

    private void drawTiledTextWatermark(
            PDPageContentStream cs,
            PDRectangle box,
            PDFont font,
            String text,
            float fontSize,
            float angleDeg,
            int stepX,
            int stepY,
            Color color) throws IOException {
        cs.setNonStrokingColor(color);
        float textWidth = estimateTextWidth(font, text, fontSize);
        float cellW = Math.max(textWidth + stepX, fontSize * 2f);
        float cellH = Math.max(fontSize + stepY, fontSize * 2f);
        double rad = Math.toRadians(angleDeg);

        float diag = (float) Math.hypot(box.getWidth(), box.getHeight());
        for (float y = -diag * 0.5f; y < box.getHeight() + diag * 0.5f; y += cellH) {
            for (float x = -diag * 0.5f; x < box.getWidth() + diag * 0.5f; x += cellW) {
                cs.beginText();
                cs.setFont(font, fontSize);
                Matrix m = Matrix.getRotateInstance(rad, x, y);
                cs.setTextMatrix(m);
                cs.showText(text);
                cs.endText();
            }
        }
    }

    private void drawTiledImageWatermark(
            PDPageContentStream cs,
            PDRectangle box,
            PDImageXObject image,
            float angleDeg,
            int stepX,
            int stepY) throws IOException {
        float w = Math.min(image.getWidth(), box.getWidth() * 0.4f);
        float h = w * ((float) image.getHeight() / Math.max(1, image.getWidth()));
        float cellW = w + stepX;
        float cellH = h + stepY;
        double rad = Math.toRadians(angleDeg);

        for (float y = 0; y < box.getHeight(); y += cellH) {
            for (float x = 0; x < box.getWidth(); x += cellW) {
                cs.saveGraphicsState();
                cs.transform(Matrix.getRotateInstance(rad, x + w / 2f, y + h / 2f));
                cs.drawImage(image, -w / 2f, -h / 2f, w, h);
                cs.restoreGraphicsState();
            }
        }
    }

    private byte[] rasterizeDocument(PDDocument source) throws IOException {
        PDFRenderer renderer = new PDFRenderer(source);
        try (PDDocument out = new PDDocument()) {
            for (int i = 0; i < source.getNumberOfPages(); i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, 150f);
                PDRectangle rect = source.getPage(i).getMediaBox();
                PDPage page = new PDPage(new PDRectangle(rect.getWidth(), rect.getHeight()));
                out.addPage(page);
                PDImageXObject pdImg = LosslessFactory.createFromImage(out, img);
                try (PDPageContentStream cs = new PDPageContentStream(out, page)) {
                    cs.drawImage(pdImg, 0, 0, rect.getWidth(), rect.getHeight());
                }
            }
            return loader.saveToBytes(out);
        }
    }

    private PDFont resolveFont(PDDocument doc, String alphabet) throws IOException {
        String[] candidates = switch (alphabet) {
            case "arabic" -> new String[]{"NotoSansArabic-Regular.ttf", "DejaVuSans.ttf"};
            case "japanese" -> new String[]{"NotoSansJP-Regular.ttf", "DejaVuSans.ttf"};
            case "korean" -> new String[]{"NotoSansKR-Regular.ttf", "DejaVuSans.ttf"};
            case "chinese" -> new String[]{"NotoSansSC-Regular.ttf", "NotoSansTC-Regular.ttf", "DejaVuSans.ttf"};
            case "thai" -> new String[]{"NotoSansThai-Regular.ttf", "DejaVuSans.ttf"};
            default -> new String[]{"LiberationSans-Regular.ttf", "DejaVuSans.ttf", "NotoSans-Regular.ttf"};
        };
        Optional<Path> fontPath = fontService.findSystemFont(candidates);
        if (fontPath.isPresent()) {
            return PDType0Font.load(doc, fontPath.get().toFile());
        }
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    }

    private static float estimateTextWidth(PDFont font, String text, float fontSize) {
        try {
            return (font.getStringWidth(text) / 1000f) * fontSize;
        } catch (Exception ex) {
            return text.length() * fontSize * 0.5f;
        }
    }

    private static String normalizeAlphabet(String alphabet) {
        if (alphabet == null || alphabet.isBlank()) {
            return "roman";
        }
        String normalized = alphabet.trim().toLowerCase(Locale.ROOT);
        if (!VALID_ALPHABETS.contains(normalized)) {
            throw PdfException.badRequest("invalid_alphabet", "Unsupported watermark alphabet: " + alphabet);
        }
        return normalized;
    }

    private static Color parseColor(String customColor) {
        if (customColor == null || customColor.isBlank()) {
            return new Color(128, 128, 128);
        }
        String clean = customColor.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        if (clean.length() == 6) {
            try {
                return new Color(Integer.parseInt(clean, 16));
            } catch (NumberFormatException ignored) {
                // Fall through to validation error below.
            }
        }
        throw PdfException.badRequest("invalid_color", "customColor must be a 6-digit hex color such as #d3d3d3.");
    }

    private static boolean matchesUserPassword(PDDocument doc, PDEncryption enc, String candidate)
            throws IOException {
        if (enc == null) {
            return false;
        }
        Object rawHandler = enc.getSecurityHandler();
        if (!(rawHandler instanceof StandardSecurityHandler handler)) {
            return false;
        }
        COSArray idArray = doc.getDocument().getDocumentID();
        byte[] idBytes = (idArray != null && idArray.size() > 0 && idArray.getObject(0) instanceof COSString str)
                ? str.getBytes()
                : new byte[0];
        int keyLenBytes = Math.max(5, enc.getLength() / 8);
        return handler.isUserPassword(
                candidate, enc.getUserKey(), enc.getOwnerKey(), enc.getPermissions(),
                idBytes, enc.getRevision(), keyLenBytes, enc.isEncryptMetaData());
    }

    private static AccessPermission copyPermissionFlags(AccessPermission src) {
        AccessPermission copy = new AccessPermission();
        copy.setCanAssembleDocument(src.canAssembleDocument());
        copy.setCanExtractContent(src.canExtractContent());
        copy.setCanExtractForAccessibility(src.canExtractForAccessibility());
        copy.setCanFillInForm(src.canFillInForm());
        copy.setCanModify(src.canModify());
        copy.setCanModifyAnnotations(src.canModifyAnnotations());
        copy.setCanPrint(src.canPrint());
        copy.setCanPrintFaithful(src.canPrintFaithful());
        return copy;
    }

    private static int resolveExistingKeyLength(PDEncryption encryption) {
        if (encryption == null) {
            return 256;
        }
        int length = encryption.getLength();
        if (length == 40 || length == 128 || length == 256) {
            return length;
        }
        return encryption.getVersion() >= 5 ? 256 : 128;
    }

    /** Returns true only for known read-only PDF endpoints/tools that never modify the file. */
    public static boolean isReadOnlyEndpoint(String endpoint) {
        if (endpoint == null || endpoint.isBlank()) {
            return false;
        }
        String normalized = endpoint.trim().toLowerCase(Locale.ROOT);
        int queryIdx = normalized.indexOf('?');
        if (queryIdx >= 0) {
            String query = normalized.substring(queryIdx + 1);
            if (query.contains("dryrun=false")) {
                return false;
            }
            normalized = normalized.substring(0, queryIdx);
        }
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (normalized.startsWith("api/v1/")) {
            normalized = normalized.substring("api/v1/".length());
        }
        return READ_ONLY_ENDPOINTS.contains(normalized);
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isEmpty()) {
                return v;
            }
        }
        return null;
    }

    private static boolean isTrue(Boolean value) {
        return Boolean.TRUE.equals(value);
    }
}
