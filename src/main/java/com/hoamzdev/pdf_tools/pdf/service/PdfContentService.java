package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AutoRotatePageResult;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AutoRotateReport;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import com.hoamzdev.pdf_tools.pdf.support.TempWorkspaceService;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService.ZipEntryData;
import org.apache.pdfbox.contentstream.operator.Operator;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdfparser.PDFStreamParser;
import org.apache.pdfbox.pdfwriter.ContentStreamWriter;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PdfContentService {
    private final PdfDocumentLoader loader;
    private final PageSelectionParser pageParser;
    private final ZipOutputService zipService;
    private final TempWorkspaceService workspaceService;

    public PdfContentService(
            PdfDocumentLoader loader,
            PageSelectionParser pageParser,
            ZipOutputService zipService,
            TempWorkspaceService workspaceService) {
        this.loader = loader;
        this.pageParser = pageParser;
        this.zipService = zipService;
        this.workspaceService = workspaceService;
    }

    public byte[] addPageNumbers(
            MultipartFile file,
            String customMargin,
            Integer position,
            Float fontSize,
            String fontType,
            String fontColor,
            Integer startingNumber,
            String pagesToNumber,
            String pageNumbers,
            String customText,
            Integer zeroPad) {
        int pos = position == null ? 8 : position;
        if (pos < 1 || pos > 9) {
            throw PdfException.badRequest("invalid_position", "position must be between 1 and 9.");
        }
        float size = (fontSize == null || fontSize <= 0f) ? 12f : fontSize;
        int startNum = startingNumber == null ? 1 : startingNumber;
        int pad = zeroPad == null ? 0 : Math.max(0, Math.min(12, zeroPad));
        float margin = resolveMargin(customMargin);
        PDFont font = resolveStandardFont(fontType);
        Color color = parseOptionalColor(fontColor);
        String template = (customText == null || customText.isBlank()) ? "{n}" : customText;
        String selection = (pagesToNumber != null && !pagesToNumber.isBlank()) ? pagesToNumber : pageNumbers;

        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            int total = doc.getNumberOfPages();
            List<Integer> targetPages = pageParser.parseSelection(selection, total);
            Set<Integer> targetSet = new HashSet<>(targetPages);

            int counter = startNum;
            for (int p = 1; p <= total; p++) {
                if (!targetSet.contains(p)) {
                    continue;
                }
                PDPage page = doc.getPage(p - 1);
                PDRectangle box = page.getCropBox() != null ? page.getCropBox() : page.getMediaBox();
                String numStr = pad > 0 ? String.format("%0" + pad + "d", counter) : String.valueOf(counter);
                String label = template
                        .replace("{n}", numStr)
                        .replace("{total}", String.valueOf(total))
                        .replace("{p}", String.valueOf(p));
                counter++;

                float textW = (font.getStringWidth(label) / 1000f) * size;
                float textH = size * 0.85f;

                int col = (pos - 1) % 3; // 0=left, 1=center, 2=right
                int row = (pos - 1) / 3; // 0=top, 1=middle, 2=bottom
                float x = switch (col) {
                    case 0 -> box.getLowerLeftX() + margin;
                    case 1 -> box.getLowerLeftX() + (box.getWidth() - textW) / 2f;
                    default -> box.getUpperRightX() - margin - textW;
                };
                float y = switch (row) {
                    case 0 -> box.getUpperRightY() - margin - textH;
                    case 1 -> box.getLowerLeftY() + (box.getHeight() - textH) / 2f;
                    default -> box.getLowerLeftY() + margin;
                };

                try (PDPageContentStream cs = new PDPageContentStream(
                        doc, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                    cs.beginText();
                    cs.setFont(font, size);
                    cs.setNonStrokingColor(color);
                    cs.newLineAtOffset(x, y);
                    cs.showText(label);
                    cs.endText();
                }
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("page_numbers_failed", "Failed to add page numbers.", ex);
        }
    }

    public byte[] removeBlankPages(MultipartFile file, Integer threshold, Float whitePercent) {
        int brightnessThreshold = threshold == null ? 10 : Math.max(0, Math.min(255, threshold));
        float requiredWhitePct = whitePercent == null ? 99.9f : Math.max(0f, Math.min(100f, whitePercent));
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");

        try (PDDocument src = loader.open(file);
             PDDocument nonBlankDoc = new PDDocument();
             PDDocument blankDoc = new PDDocument()) {
            loader.checkPermissions(src, true, true);
            PDFRenderer renderer = new PDFRenderer(src);
            int total = src.getNumberOfPages();

            for (int i = 0; i < total; i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, 72f);
                if (isPageBlank(img, brightnessThreshold, requiredWhitePct)) {
                    blankDoc.importPage(src.getPage(i));
                } else {
                    nonBlankDoc.importPage(src.getPage(i));
                }
            }

            List<ZipEntryData> entries = new ArrayList<>();
            if (nonBlankDoc.getNumberOfPages() > 0) {
                entries.add(new ZipEntryData(base + "_non_blank.pdf", loader.saveToBytes(nonBlankDoc)));
            }
            if (blankDoc.getNumberOfPages() > 0) {
                entries.add(new ZipEntryData(base + "_blank_pages.pdf", loader.saveToBytes(blankDoc)));
            }
            if (entries.isEmpty()) {
                throw PdfException.unprocessable("empty_pdf", "Document has no pages.");
            }
            return zipService.zipPdfs(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("remove_blanks_failed", "Failed to process blank pages.", ex);
        }
    }

    public byte[] extractImages(MultipartFile file, String format) {
        String normalizedFormat = normalizeImageFormat(format);
        String fileExt = "jpeg".equals(normalizedFormat) && "jpg".equalsIgnoreCase(format) ? "jpg" : normalizedFormat;
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");

        try (PDDocument doc = loader.open(file)) {
            List<ZipEntryData> entries = new ArrayList<>();
            Set<org.apache.pdfbox.cos.COSBase> visited = new HashSet<>();
            int[] counter = new int[]{1};

            for (int p = 0; p < doc.getNumberOfPages(); p++) {
                extractImagesFromResources(
                        doc.getPage(p).getResources(), normalizedFormat, fileExt, base, p + 1, counter, visited, entries);
            }
            if (entries.isEmpty()) {
                throw PdfException.unprocessable("no_images_found", "No embedded images were found in this PDF.");
            }
            return zipService.zipImages(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("extract_images_failed", "Failed to extract images from PDF.", ex);
        }
    }

    public byte[] removeImages(MultipartFile file) {
        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            for (PDPage page : doc.getPages()) {
                Set<COSName> imageKeys = collectImageResourceNames(page.getResources());
                stripImagesFromContentStream(doc, page, imageKeys);
                removeImageResourcesRecursively(page.getResources());
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("remove_images_failed", "Failed to remove images from PDF.", ex);
        }
    }

    public byte[] compressPdf(
            MultipartFile file,
            Integer optimizeLevel,
            Boolean grayscale,
            Boolean lineArt,
            Integer lineArtThreshold,
            Integer lineArtEdgeLevel,
            Boolean linearize,
            Boolean normalize,
            String expectedOutputSize) {
        int level = optimizeLevel == null ? 5 : Math.max(1, Math.min(9, optimizeLevel));
        boolean toGray = Boolean.TRUE.equals(grayscale);
        boolean toLineArt = Boolean.TRUE.equals(lineArt);
        int laThreshold = lineArtThreshold == null ? 128 : Math.max(0, Math.min(255, lineArtThreshold));
        int laEdge = lineArtEdgeLevel == null ? 1 : Math.max(1, Math.min(3, lineArtEdgeLevel));
        boolean wantLinearize = Boolean.TRUE.equals(linearize);

        byte[] sourceBytes;
        try {
            sourceBytes = file.getBytes();
        } catch (IOException ex) {
            throw PdfException.badRequest("unreadable_upload", "Could not read uploaded PDF.");
        }

        try {
            byte[] compressed;
            if (expectedOutputSize != null && !expectedOutputSize.isBlank()) {
                long targetBytes = parseByteSize(expectedOutputSize);
                compressed = compressToTargetSize(sourceBytes, level, toGray, toLineArt, laThreshold, laEdge, targetBytes);
            } else {
                compressed = compressOnce(sourceBytes, level, toGray, toLineArt, laThreshold, laEdge);
            }

            if (wantLinearize) {
                compressed = linearizeWithQpdf(compressed);
            }
            return compressed;
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("compress_failed", "Failed to compress PDF.", ex);
        }
    }

    public Object analyzePageOrientation(
            MultipartFile file,
            String detectionMode,
            Double confidenceThreshold,
            Boolean inferUndetected,
            Boolean dryRun) {
        String mode = (detectionMode == null || detectionMode.isBlank())
                ? "auto"
                : detectionMode.trim().toLowerCase(Locale.ROOT);
        if (!"auto".equals(mode) && !"text".equals(mode)) {
            throw PdfException.badRequest("invalid_detection_mode", "detectionMode must be auto or text.");
        }

        double threshold = confidenceThreshold == null ? 50.0 : Math.max(0.0, Math.min(100.0, confidenceThreshold));
        boolean infer = inferUndetected == null || inferUndetected;
        boolean isDryRun = dryRun == null || dryRun;

        try (PDDocument doc = loader.open(file)) {
            int total = doc.getNumberOfPages();
            List<PageOrientationDetection> rawDetections = new ArrayList<>(total);

            for (int i = 0; i < total; i++) {
                PDPage page = doc.getPage(i);
                int currentRot = normalizeRightAngle(page.getRotation());
                rawDetections.add(detectPageTextOrientation(doc, i + 1, currentRot, threshold));
            }

            List<AutoRotatePageResult> results = new ArrayList<>(total);
            int pagesToRotate = 0;
            int byText = 0;
            int inferredCount = 0;
            int undetectedCount = 0;

            for (int i = 0; i < total; i++) {
                PageOrientationDetection det = rawDetections.get(i);
                if (det.detected()) {
                    byText++;
                    boolean apply = det.correction() != 0;
                    if (apply) {
                        pagesToRotate++;
                    }
                    results.add(new AutoRotatePageResult(
                            det.pageNumber(), det.currentRotation(), det.correction(),
                            det.confidence(), "text", apply, det.note()));
                } else if (infer) {
                    Integer neighborCorrection = findNearestDetectedCorrection(rawDetections, i);
                    if (neighborCorrection != null) {
                        inferredCount++;
                        boolean apply = neighborCorrection != 0;
                        if (apply) {
                            pagesToRotate++;
                        }
                        results.add(new AutoRotatePageResult(
                                det.pageNumber(), det.currentRotation(), neighborCorrection,
                                null, "inferred", apply, "Inferred from adjacent detected page"));
                    } else {
                        undetectedCount++;
                        results.add(new AutoRotatePageResult(
                                det.pageNumber(), det.currentRotation(), 0,
                                null, "none", false, det.note()));
                    }
                } else {
                    undetectedCount++;
                    results.add(new AutoRotatePageResult(
                            det.pageNumber(), det.currentRotation(), 0,
                            null, "none", false, det.note()));
                }
            }

            if (isDryRun) {
                return new AutoRotateReport(results, total, pagesToRotate, byText, 0, inferredCount, undetectedCount);
            }
            loader.checkPermissions(doc, true, true);
            for (AutoRotatePageResult r : results) {
                if (r.apply() && r.correction() != 0) {
                    PDPage page = doc.getPage(r.pageNumber() - 1);
                    page.setRotation((page.getRotation() + r.correction()) % 360);
                }
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("auto_rotate_failed", "Failed to analyze PDF orientation.", ex);
        }
    }

    private byte[] compressToTargetSize(
            byte[] sourceBytes,
            int startLevel,
            boolean grayscale,
            boolean lineArt,
            int laThreshold,
            int laEdge,
            long targetBytes) throws IOException {
        byte[] best = compressOnce(sourceBytes, startLevel, grayscale, lineArt, laThreshold, laEdge);
        if (best.length <= targetBytes) {
            return best;
        }
        for (int level = Math.max(startLevel + 1, 5); level <= 9; level++) {
            byte[] candidate = compressOnce(sourceBytes, level, grayscale, lineArt, laThreshold, laEdge);
            if (candidate.length < best.length) {
                best = candidate;
            }
            if (best.length <= targetBytes) {
                return best;
            }
        }
        return best;
    }

    private byte[] compressOnce(
            byte[] sourceBytes,
            int level,
            boolean grayscale,
            boolean lineArt,
            int laThreshold,
            int laEdge) throws IOException {
        float jpegQuality = Math.max(0.20f, 1.05f - level * 0.09f);
        float maxDpiScale = level >= 7 ? 0.50f : (level >= 4 ? 0.75f : 1.0f);

        try (PDDocument doc = loader.openBytesWithPassword(sourceBytes, null)) {
            loader.checkPermissions(doc, true, true);
            Set<org.apache.pdfbox.cos.COSBase> visited = new HashSet<>();
            for (PDPage page : doc.getPages()) {
                recompressImages(doc, page.getResources(), jpegQuality, maxDpiScale,
                        grayscale, lineArt, laThreshold, laEdge, visited);
            }
            return loader.saveToBytes(doc, new CompressParameters(500));
        }
    }

    private void recompressImages(
            PDDocument doc,
            PDResources resources,
            float jpegQuality,
            float scale,
            boolean grayscale,
            boolean lineArt,
            int laThreshold,
            int laEdge,
            Set<org.apache.pdfbox.cos.COSBase> visited) throws IOException {
        if (resources == null) {
            return;
        }
        List<COSName> names = new ArrayList<>();
        for (COSName n : resources.getXObjectNames()) {
            names.add(n);
        }
        for (COSName name : names) {
            PDXObject xobj = resources.getXObject(name);
            if (xobj instanceof PDFormXObject form) {
                if (visited.add(form.getCOSObject())) {
                    recompressImages(doc, form.getResources(), jpegQuality, scale,
                            grayscale, lineArt, laThreshold, laEdge, visited);
                }
            } else if (xobj instanceof PDImageXObject imgObj && visited.add(imgObj.getCOSObject())) {
                BufferedImage srcImg = imgObj.getImage();
                if (srcImg == null) {
                    continue;
                }
                BufferedImage transformed = transformImageForCompression(
                        srcImg, scale, grayscale, lineArt, laThreshold, laEdge);
                PDImageXObject replacement = lineArt
                        ? LosslessFactory.createFromImage(doc, transformed)
                        : JPEGFactory.createFromImage(doc, toRgbIfNeeded(transformed), jpegQuality);
                resources.put(name, replacement);
            }
        }
    }

    private byte[] linearizeWithQpdf(byte[] pdfBytes) {
        Process process = null;
        try (var ws = workspaceService.createWorkspace()) {
            Path in = workspaceService.resolveOutput(ws, "in.pdf");
            Path out = workspaceService.resolveOutput(ws, "out.pdf");
            Files.write(in, pdfBytes);
            process = new ProcessBuilder("qpdf", "--linearize", in.toString(), out.toString())
                    .redirectErrorStream(true)
                    .start();
            final Process started = process;
            var drainFuture = java.util.concurrent.CompletableFuture.runAsync(() -> {
                try (var stream = started.getInputStream()) {
                    byte[] buf = new byte[4096];
                    while (stream.read(buf) != -1) {
                        // Drain bounded output asynchronously so process.waitFor handles timeout.
                    }
                } catch (IOException ignored) {
                    // Process closed.
                }
            });
            boolean finished = process.waitFor(30, TimeUnit.SECONDS);
            if (!finished) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                throw PdfException.internal("linearize_timeout", "PDF linearization timed out.", null);
            }
            drainFuture.get(2, TimeUnit.SECONDS);
            if (process.exitValue() != 0 || !Files.isRegularFile(out) || Files.size(out) == 0) {
                throw PdfException.internal("linearize_failed", "qpdf linearization failed.", null);
            }
            return Files.readAllBytes(out);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.notImplemented("linearize_not_supported",
                    "PDF linearization requires 'qpdf' on PATH, which is not installed in this runtime.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
            }
            throw PdfException.internal("linearize_interrupted", "PDF linearization was interrupted.", ex);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException ex) {
            throw PdfException.internal("linearize_failed", "Failed reading qpdf output.", ex);
        }
    }

    private static BufferedImage transformImageForCompression(
            BufferedImage src,
            float scale,
            boolean grayscale,
            boolean lineArt,
            int laThreshold,
            int laEdge) {
        int targetW = Math.max(1, Math.round(src.getWidth() * scale));
        int targetH = Math.max(1, Math.round(src.getHeight() * scale));
        int imageType = grayscale ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_INT_RGB;

        BufferedImage resized = new BufferedImage(targetW, targetH, imageType);
        Graphics2D g = resized.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, targetW, targetH);
        g.drawImage(src, 0, 0, targetW, targetH, null);
        g.dispose();

        if (!lineArt) {
            return resized;
        }
        BufferedImage binary = new BufferedImage(targetW, targetH, BufferedImage.TYPE_BYTE_BINARY);
        int effectiveThreshold = Math.max(0, Math.min(255, laThreshold - (laEdge - 1) * 12));
        for (int y = 0; y < targetH; y++) {
            for (int x = 0; x < targetW; x++) {
                int rgb = resized.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int gCh = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                int luma = (r * 299 + gCh * 587 + b * 114) / 1000;
                binary.setRGB(x, y, luma < effectiveThreshold ? Color.BLACK.getRGB() : Color.WHITE.getRGB());
            }
        }
        return binary;
    }

    private static BufferedImage toRgbIfNeeded(BufferedImage img) {
        if (img.getType() == BufferedImage.TYPE_INT_RGB || img.getType() == BufferedImage.TYPE_BYTE_GRAY) {
            return img;
        }
        BufferedImage rgb = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, img.getWidth(), img.getHeight());
        g.drawImage(img, 0, 0, null);
        g.dispose();
        return rgb;
    }

    private void extractImagesFromResources(
            PDResources resources,
            String format,
            String fileExt,
            String base,
            int pageNumber,
            int[] counter,
            Set<org.apache.pdfbox.cos.COSBase> visited,
            List<ZipEntryData> out) throws IOException {
        if (resources == null) {
            return;
        }
        for (COSName name : resources.getXObjectNames()) {
            PDXObject xobj = resources.getXObject(name);
            if (xobj instanceof PDFormXObject form) {
                if (visited.add(form.getCOSObject())) {
                    extractImagesFromResources(form.getResources(), format, fileExt, base, pageNumber,
                            counter, visited, out);
                }
            } else if (xobj instanceof PDImageXObject image && visited.add(image.getCOSObject())) {
                BufferedImage buffered = image.getImage();
                if (buffered == null) {
                    continue;
                }
                byte[] encoded = encodeImage(buffered, format);
                String entryName = base + "_p" + pageNumber + "_img" + counter[0]++ + "." + fileExt;
                out.add(new ZipEntryData(entryName, encoded));
            }
        }
    }

    public static byte[] encodeImage(BufferedImage image, String format) throws IOException {
        BufferedImage prepared = "jpeg".equals(format) ? toRgbWithoutAlpha(image) : image;
        try (var baos = new ByteArrayOutputStream()) {
            if ("jpeg".equals(format)) {
                ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
                try (var ios = new MemoryCacheImageOutputStream(baos)) {
                    writer.setOutput(ios);
                    ImageWriteParam param = writer.getDefaultWriteParam();
                    param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                    param.setCompressionQuality(0.92f);
                    writer.write(null, new IIOImage(prepared, null, null), param);
                } finally {
                    writer.dispose();
                }
            } else if (!ImageIO.write(prepared, format, baos)) {
                throw PdfException.badRequest("unsupported_image_format", "Unsupported image output format: " + format);
            }
            return baos.toByteArray();
        }
    }

    private static BufferedImage toRgbWithoutAlpha(BufferedImage image) {
        if (!image.getColorModel().hasAlpha() && image.getType() == BufferedImage.TYPE_INT_RGB) {
            return image;
        }
        BufferedImage rgb = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return rgb;
    }

    private static Set<COSName> collectImageResourceNames(PDResources resources) throws IOException {
        Set<COSName> names = new HashSet<>();
        if (resources == null) {
            return names;
        }
        for (COSName name : resources.getXObjectNames()) {
            if (resources.getXObject(name) instanceof PDImageXObject) {
                names.add(name);
            }
        }
        return names;
    }

    private static void stripImagesFromContentStream(PDDocument doc, PDPage page, Set<COSName> imageKeys)
            throws IOException {
        PDFStreamParser parser = new PDFStreamParser(page);
        List<Object> tokens = parser.parse();
        List<Object> filtered = new ArrayList<>(tokens.size());
        for (int i = 0; i < tokens.size(); i++) {
            Object token = tokens.get(i);
            if (token instanceof Operator op) {
                String name = op.getName();
                if ("BI".equals(name)) {
                    // Inline image operator carries its image dictionary/bytes in PDFBox Operator.
                    continue;
                }
                if ("Do".equals(name) && !filtered.isEmpty() && filtered.get(filtered.size() - 1) instanceof COSName xName
                        && imageKeys.contains(xName)) {
                    filtered.remove(filtered.size() - 1);
                    continue;
                }
            }
            filtered.add(token);
        }
        PDStream updated = new PDStream(doc);
        try (var out = updated.createOutputStream()) {
            ContentStreamWriter writer = new ContentStreamWriter(out);
            writer.writeTokens(filtered);
        }
        page.setContents(updated);
    }

    private static void removeImageResourcesRecursively(PDResources resources) throws IOException {
        if (resources == null) {
            return;
        }
        List<COSName> toRemove = new ArrayList<>();
        for (COSName name : resources.getXObjectNames()) {
            PDXObject xobj = resources.getXObject(name);
            if (xobj instanceof PDImageXObject) {
                toRemove.add(name);
            } else if (xobj instanceof PDFormXObject form) {
                removeImageResourcesRecursively(form.getResources());
            }
        }
        for (COSName name : toRemove) {
            resources.getCOSObject().getCOSDictionary(COSName.XOBJECT).removeItem(name);
        }
    }

    private static PageOrientationDetection detectPageTextOrientation(
            PDDocument doc, int pageNumber, int currentRotation, double threshold) throws IOException {
        Map<Integer, Integer> angleCounts = new HashMap<>();
        int[] totalChars = new int[]{0};

        PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void writeString(String text, List<TextPosition> textPositions) {
                for (TextPosition tp : textPositions) {
                    String unicode = tp.getUnicode();
                    if (unicode == null || unicode.isBlank()) {
                        continue;
                    }
                    int visualDir = snapToRightAngle(tp.getDir());
                    int correctionNeeded = normalizeRightAngle(-visualDir);
                    angleCounts.merge(correctionNeeded, 1, Integer::sum);
                    totalChars[0]++;
                }
            }
        };
        stripper.setStartPage(pageNumber);
        stripper.setEndPage(pageNumber);
        stripper.getText(doc);

        if (totalChars[0] < 3 || angleCounts.isEmpty()) {
            return new PageOrientationDetection(pageNumber, currentRotation, 0, null, false,
                    "Insufficient selectable text on page (likely scanned or image-only)");
        }

        int bestCorrection = 0;
        int bestCount = 0;
        for (var entry : angleCounts.entrySet()) {
            if (entry.getValue() > bestCount) {
                bestCount = entry.getValue();
                bestCorrection = entry.getKey();
            }
        }
        int confidence = (int) Math.round((bestCount * 100.0) / totalChars[0]);
        if (confidence < threshold) {
            return new PageOrientationDetection(pageNumber, currentRotation, 0, confidence, false,
                    "Text orientation confidence below threshold");
        }
        return new PageOrientationDetection(pageNumber, currentRotation, bestCorrection, confidence, true, null);
    }

    private static Integer findNearestDetectedCorrection(List<PageOrientationDetection> list, int idx) {
        for (int offset = 1; offset < list.size(); offset++) {
            if (idx - offset >= 0 && list.get(idx - offset).detected()) {
                return list.get(idx - offset).correction();
            }
            if (idx + offset < list.size() && list.get(idx + offset).detected()) {
                return list.get(idx + offset).correction();
            }
        }
        return null;
    }

    private static int snapToRightAngle(float dirDeg) {
        float norm = ((dirDeg % 360f) + 360f) % 360f;
        return (Math.round(norm / 90f) * 90) % 360;
    }

    private static int normalizeRightAngle(int angle) {
        return ((angle % 360) + 360) % 360;
    }

    private static boolean isPageBlank(BufferedImage img, int threshold, float requiredWhitePct) {
        long total = (long) img.getWidth() * img.getHeight();
        if (total == 0) {
            return true;
        }
        long whitePixels = 0;
        int cutoff = 255 - threshold;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int rgb = img.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (r >= cutoff && g >= cutoff && b >= cutoff) {
                    whitePixels++;
                }
            }
        }
        double pct = (whitePixels * 100.0) / total;
        return pct >= requiredWhitePct;
    }

    private static String normalizeImageFormat(String format) {
        String f = (format == null || format.isBlank()) ? "png" : format.trim().toLowerCase(Locale.ROOT);
        if ("jpg".equals(f)) {
            return "jpeg";
        }
        if (Set.of("png", "jpeg", "gif", "bmp", "tiff", "tif").contains(f)) {
            return "tif".equals(f) ? "tiff" : f;
        }
        throw PdfException.badRequest("unsupported_image_format", "Unsupported image format: " + format);
    }

    private static PDFont resolveStandardFont(String fontType) {
        String key = (fontType == null || fontType.isBlank()) ? "helvetica" : fontType.trim().toLowerCase(Locale.ROOT);
        return switch (key) {
            case "courier" -> new PDType1Font(Standard14Fonts.FontName.COURIER);
            case "times" -> new PDType1Font(Standard14Fonts.FontName.TIMES_ROMAN);
            case "helvetica" -> new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            default -> throw PdfException.badRequest("invalid_font_type", "fontType must be helvetica, courier, or times.");
        };
    }

    private static float resolveMargin(String customMargin) {
        if (customMargin == null || customMargin.isBlank()) {
            return 28f;
        }
        return switch (customMargin.trim().toLowerCase(Locale.ROOT)) {
            case "small" -> 18f;
            case "medium" -> 28f;
            case "large" -> 42f;
            case "x-large" -> 60f;
            default -> throw PdfException.badRequest("invalid_margin",
                    "customMargin must be small, medium, large, or x-large.");
        };
    }

    private static Color parseOptionalColor(String fontColor) {
        if (fontColor == null || fontColor.isBlank()) {
            return Color.BLACK;
        }
        String clean = fontColor.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
        }
        try {
            return new Color(Integer.parseInt(clean, 16));
        } catch (NumberFormatException ex) {
            throw PdfException.badRequest("invalid_color", "Invalid hex fontColor: " + fontColor);
        }
    }

    private static long parseByteSize(String spec) {
        String clean = spec.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        long mult = 1L;
        String num = clean;
        if (clean.endsWith("MB")) {
            mult = 1024L * 1024L;
            num = clean.substring(0, clean.length() - 2);
        } else if (clean.endsWith("KB")) {
            mult = 1024L;
            num = clean.substring(0, clean.length() - 2);
        } else if (clean.endsWith("B")) {
            num = clean.substring(0, clean.length() - 1);
        }
        try {
            long bytes = Math.round(Double.parseDouble(num) * mult);
            if (bytes <= 0) {
                throw new NumberFormatException();
            }
            return bytes;
        } catch (NumberFormatException ex) {
            throw PdfException.badRequest("invalid_expected_size", "Invalid expectedOutputSize: " + spec);
        }
    }

    private record PageOrientationDetection(
            int pageNumber,
            int currentRotation,
            int correction,
            Integer confidence,
            boolean detected,
            String note) {}
}
