package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.imageio.ImageIO;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.PdfResponseFactory;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService.ZipEntryData;
import com.hoamzdev.pdf_tools.system.service.FontService;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.JPEGFactory;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

@Service
public class PdfImageAndDocumentConvertService {
    private static final Set<String> IMAGE_EXTS = Set.of("png", "jpg", "jpeg", "gif", "bmp", "tif", "tiff");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("[-+]?(?:\\d*\\.\\d+|\\d+)(?:[eE][-+]?\\d+)?");
    private static final int MAX_ZIP_ENTRIES = 2000;
    private static final long MAX_ZIP_ENTRY_BYTES = 50L * 1024 * 1024;
    private static final long MAX_ZIP_TOTAL_BYTES = 200L * 1024 * 1024;
    private static final long MAX_SINGLE_IMAGE_PIXELS = 100_000_000L;
    private static final int MAX_SINGLE_IMAGE_HEIGHT = 65_500;

    private final PdfDocumentLoader loader;
    private final UploadValidator validator;
    private final PageSelectionParser pageParser;
    private final ZipOutputService zipService;
    private final FontService fontService;

    public PdfImageAndDocumentConvertService(
            PdfDocumentLoader loader,
            UploadValidator validator,
            PageSelectionParser pageParser,
            ZipOutputService zipService,
            FontService fontService) {
        this.loader = loader;
        this.validator = validator;
        this.pageParser = pageParser;
        this.zipService = zipService;
        this.fontService = fontService;
    }

    public byte[] imagesToPdf(
            List<MultipartFile> files,
            String fitOption,
            String colorType,
            Boolean autoRotate) {
        validator.validateImages(files);
        String fit = (fitOption == null || fitOption.isBlank()) ? "maintainAspectRatio" : fitOption.trim();
        String color = normalizeColorType(colorType);
        boolean rotate = Boolean.TRUE.equals(autoRotate);

        try (PDDocument doc = new PDDocument()) {
            for (MultipartFile file : files) {
                BufferedImage img = validator.validateImage(file);
                appendImagePage(doc, img, fit, color, rotate, false);
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("images_to_pdf_failed", "Failed to convert images to PDF.", ex);
        }
    }

    public PdfToImagesResult pdfToImages(
            MultipartFile file,
            String imageFormat,
            String colorType,
            Integer dpi,
            Boolean includeAnnotations,
            String pageNumbers,
            String singleOrMultiple) {
        String rawFmt = (imageFormat == null || imageFormat.isBlank())
                ? "png"
                : imageFormat.trim().toLowerCase(Locale.ROOT);
        if ("webp".equals(rawFmt)) {
            throw PdfException.notImplemented("unsupported_image_format",
                    "WebP output is not supported in this runtime; use png, jpeg, gif, tiff, or bmp.");
        }
        String format = "jpg".equals(rawFmt) ? "jpeg" : rawFmt;
        if (!Set.of("png", "jpeg", "gif", "tiff", "tif", "bmp").contains(format)) {
            throw PdfException.badRequest("unsupported_image_format", "Unsupported imageFormat: " + imageFormat);
        }
        if ("tif".equals(format)) {
            format = "tiff";
        }
        String fileExt = "jpg".equals(rawFmt) ? "jpg" : format;
        String color = normalizeColorType(colorType);
        int renderDpi = dpi == null ? 150 : Math.max(36, Math.min(600, dpi));
        boolean multiple = !"single".equalsIgnoreCase(singleOrMultiple);
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "document");

        ImageType imageType = switch (color) {
            case "greyscale" -> ImageType.GRAY;
            case "blackwhite" -> ImageType.BINARY;
            default -> ImageType.RGB;
        };

        try (PDDocument doc = loader.open(file)) {
            List<Integer> pages = pageParser.parseSelection(pageNumbers, doc.getNumberOfPages());
            PDFRenderer renderer = new PDFRenderer(doc);
            if (!Boolean.TRUE.equals(includeAnnotations)) {
                // PDFBox renders annotations by default; disable if requested by hiding page annotations in memory.
                for (int p : pages) {
                    doc.getPage(p - 1).setAnnotations(List.of());
                }
            }

            if (!multiple) {
                BufferedImage stitched = renderStitchedSingleImage(doc, renderer, pages, renderDpi, imageType);
                byte[] imgBytes = PdfContentService.encodeImage(stitched, format);
                return new PdfToImagesResult(imgBytes, mediaTypeForImage(format), base + "." + fileExt);
            }

            List<ZipEntryData> entries = new ArrayList<>(pages.size());
            for (int p : pages) {
                BufferedImage img = renderer.renderImageWithDPI(p - 1, renderDpi, imageType);
                byte[] imgBytes = PdfContentService.encodeImage(img, format);
                entries.add(new ZipEntryData(base + "_page_" + p + "." + fileExt, imgBytes));
            }
            return new PdfToImagesResult(zipService.zipImages(entries), PdfResponseFactory.APPLICATION_ZIP,
                    base + "_images.zip");
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_to_images_failed", "Failed to render PDF to images.", ex);
        }
    }

    public byte[] cbzToPdf(MultipartFile file, Boolean optimizeForEbook) {
        validator.validateZip(file, "fileInput");
        boolean optimize = Boolean.TRUE.equals(optimizeForEbook);
        List<NamedBytes> images = new ArrayList<>();
        try (var zis = new ZipInputStream(file.getInputStream())) {
            int entryCount = 0;
            long totalUncompressed = 0L;
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (++entryCount > MAX_ZIP_ENTRIES) {
                    throw new PdfException(HttpStatus.PAYLOAD_TOO_LARGE, "zip_limit_exceeded",
                            "CBZ archive exceeds the maximum entry count (" + MAX_ZIP_ENTRIES + ").");
                }
                if (entry.isDirectory()) {
                    continue;
                }
                String name = entry.getName().replace('\\', '/');
                if (name.contains("..")) {
                    continue;
                }
                String ext = UploadValidator.extensionOf(name);
                if (IMAGE_EXTS.contains(ext)) {
                    byte[] data = readZipEntryBounded(zis, MAX_ZIP_TOTAL_BYTES - totalUncompressed);
                    totalUncompressed += data.length;
                    images.add(new NamedBytes(name, data));
                }
            }
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.badRequest("invalid_cbz", "Could not read CBZ archive.");
        }
        if (images.isEmpty()) {
            throw PdfException.badRequest("empty_cbz", "No supported images found in CBZ archive.");
        }
        images.sort(Comparator.comparing(n -> n.name().toLowerCase(Locale.ROOT)));

        try (PDDocument doc = new PDDocument()) {
            for (NamedBytes item : images) {
                BufferedImage img = ImageIO.read(new ByteArrayInputStream(item.bytes()));
                if (img == null) {
                    continue;
                }
                appendImagePage(doc, img, "fitDocumentToImage", "color", false, optimize);
            }
            if (doc.getNumberOfPages() == 0) {
                throw PdfException.badRequest("invalid_cbz_images", "CBZ contained no decodable images.");
            }
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("cbz_to_pdf_failed", "Failed to convert CBZ to PDF.", ex);
        }
    }

    public byte[] pdfToCbz(MultipartFile file, Integer dpi) {
        int renderDpi = dpi == null ? 150 : Math.max(36, Math.min(400, dpi));
        String base = PdfResponseFactory.baseName(file.getOriginalFilename(), "comic");
        try (PDDocument doc = loader.open(file)) {
            PDFRenderer renderer = new PDFRenderer(doc);
            List<ZipEntryData> entries = new ArrayList<>(doc.getNumberOfPages());
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, renderDpi, ImageType.RGB);
                byte[] jpg = PdfContentService.encodeImage(img, "jpeg");
                entries.add(new ZipEntryData(String.format("%s_%04d.jpg", base, i + 1), jpg));
            }
            return zipService.zipImages(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_to_cbz_failed", "Failed to convert PDF to CBZ.", ex);
        }
    }

    public byte[] markdownToPdf(MultipartFile file) {
        validator.validateNonEmpty(file, "fileInput");
        try {
            String markdown = new String(file.getBytes(), StandardCharsets.UTF_8);
            List<StyledBlock> blocks = parseMarkdownBlocks(markdown);
            return renderStyledBlocksToPdf(blocks);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("markdown_to_pdf_failed", "Failed to convert Markdown to PDF.", ex);
        }
    }

    public SvgConversionResult svgToPdf(List<MultipartFile> files, Boolean combineIntoSinglePdf) {
        if (files == null || files.isEmpty()) {
            throw PdfException.badRequest("missing_files", "At least one SVG file is required.");
        }
        validator.validateBatchSize(files);
        boolean combine = Boolean.TRUE.equals(combineIntoSinglePdf) || files.size() == 1;

        try {
            if (combine) {
                try (PDDocument doc = new PDDocument()) {
                    for (MultipartFile svgFile : files) {
                        validator.validateNonEmpty(svgFile, "fileInput");
                        renderSvgIntoDocument(doc, svgFile.getInputStream());
                    }
                    return new SvgConversionResult(loader.saveToBytes(doc), MediaType.APPLICATION_PDF,
                            PdfResponseFactory.outputFilename(files.get(0), "", ".pdf"));
                }
            }
            List<ZipEntryData> entries = new ArrayList<>(files.size());
            for (int i = 0; i < files.size(); i++) {
                MultipartFile svgFile = files.get(i);
                validator.validateNonEmpty(svgFile, "fileInput");
                try (PDDocument doc = new PDDocument()) {
                    renderSvgIntoDocument(doc, svgFile.getInputStream());
                    String name = PdfResponseFactory.baseName(svgFile.getOriginalFilename(), "svg_" + (i + 1)) + ".pdf";
                    entries.add(new ZipEntryData(name, loader.saveToBytes(doc)));
                }
            }
            return new SvgConversionResult(zipService.zipPdfs(entries), PdfResponseFactory.APPLICATION_ZIP, "svgs.zip");
        } catch (PdfException ex) {
            throw ex;
        } catch (Exception ex) {
            throw PdfException.badRequest("invalid_svg", "Failed to parse or render SVG: " + ex.getMessage());
        }
    }

    private void appendImagePage(
            PDDocument doc,
            BufferedImage sourceImg,
            String fitOption,
            String colorType,
            boolean autoRotate,
            boolean optimizeForEbook) throws IOException {
        BufferedImage img = convertImageColor(sourceImg, colorType);
        if (optimizeForEbook && img.getWidth() > 1600) {
            int newH = Math.max(1, (int) Math.round(img.getHeight() * (1600.0 / img.getWidth())));
            BufferedImage scaled = new BufferedImage(1600, newH,
                    img.getType() == BufferedImage.TYPE_BYTE_GRAY ? BufferedImage.TYPE_BYTE_GRAY : BufferedImage.TYPE_INT_RGB);
            Graphics2D g = scaled.createGraphics();
            g.drawImage(img, 0, 0, 1600, newH, null);
            g.dispose();
            img = scaled;
        }
        float imgW = img.getWidth();
        float imgH = img.getHeight();
        PDRectangle pageSize;
        if ("fitDocumentToImage".equalsIgnoreCase(fitOption)) {
            pageSize = new PDRectangle(imgW, imgH);
        } else {
            pageSize = PDRectangle.A4;
            if (autoRotate && imgW > imgH && pageSize.getWidth() < pageSize.getHeight()) {
                pageSize = new PDRectangle(pageSize.getHeight(), pageSize.getWidth());
            }
        }
        PDPage page = new PDPage(pageSize);
        doc.addPage(page);

        PDImageXObject pdImage = optimizeForEbook
                ? JPEGFactory.createFromImage(doc, toRgb(img), 0.80f)
                : LosslessFactory.createFromImage(doc, img);

        float drawX = 0f;
        float drawY = 0f;
        float drawW = pageSize.getWidth();
        float drawH = pageSize.getHeight();

        if (!"fillPage".equalsIgnoreCase(fitOption) && !"fitDocumentToImage".equalsIgnoreCase(fitOption)) {
            float scale = Math.min(pageSize.getWidth() / imgW, pageSize.getHeight() / imgH);
            drawW = imgW * scale;
            drawH = imgH * scale;
            drawX = (pageSize.getWidth() - drawW) / 2f;
            drawY = (pageSize.getHeight() - drawH) / 2f;
        }
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            cs.drawImage(pdImage, drawX, drawY, drawW, drawH);
        }
    }

    private byte[] renderStyledBlocksToPdf(List<StyledBlock> blocks) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            PDFont regular = loadFontOrDefault(doc, false);
            PDFont bold = loadFontOrDefault(doc, true);
            float margin = 50f;
            float pageW = PDRectangle.A4.getWidth();
            float pageH = PDRectangle.A4.getHeight();
            float maxW = pageW - 2 * margin;

            PDPage page = new PDPage(PDRectangle.A4);
            doc.addPage(page);
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            float cursorY = pageH - margin;

            try {
                for (StyledBlock block : blocks) {
                    if (block.kind() == BlockKind.RULE) {
                        if (cursorY < margin + 20f) {
                            cs.close();
                            page = new PDPage(PDRectangle.A4);
                            doc.addPage(page);
                            cs = new PDPageContentStream(doc, page);
                            cursorY = pageH - margin;
                        }
                        cs.setStrokingColor(Color.LIGHT_GRAY);
                        cs.moveTo(margin, cursorY);
                        cs.lineTo(pageW - margin, cursorY);
                        cs.stroke();
                        cursorY -= 14f;
                        continue;
                    }
                    PDFont font = switch (block.kind()) {
                        case H1, H2, H3 -> bold;
                        default -> regular;
                    };
                    float baseSize = switch (block.kind()) {
                        case H1 -> 18f;
                        case H2 -> 14f;
                        case H3 -> 12f;
                        case CODE -> 9.5f;
                        default -> 11f;
                    };
                    float fontSize = Math.max(6f, baseSize);
                    float lineHeight = fontSize * 1.4f;
                    float indent = block.kind() == BlockKind.LIST_ITEM ? 16f : (block.kind() == BlockKind.CODE ? 12f : 0f);
                    String content = block.kind() == BlockKind.LIST_ITEM ? "• " + block.text() : block.text();
                    List<String> wrapped = wrapText(content, font, fontSize, maxW - indent);

                    for (String line : wrapped) {
                        if (cursorY - lineHeight < margin) {
                            cs.close();
                            page = new PDPage(PDRectangle.A4);
                            doc.addPage(page);
                            cs = new PDPageContentStream(doc, page);
                            cursorY = pageH - margin;
                        }
                        cs.beginText();
                        cs.setFont(font, fontSize);
                        cs.setNonStrokingColor(Color.BLACK);
                        cs.newLineAtOffset(margin + indent, cursorY);
                        cs.showText(sanitizeForFont(line, font));
                        cs.endText();
                        cursorY -= lineHeight;
                    }
                    cursorY -= fontSize * 0.45f;
                }
            } finally {
                cs.close();
            }
            return loader.saveToBytes(doc);
        }
    }

    private PDFont loadFontOrDefault(PDDocument doc, boolean bold) throws IOException {
        Optional<Path> fontPath = bold
                ? fontService.findSystemFont("LiberationSans-Bold.ttf", "DejaVuSans-Bold.ttf")
                : fontService.findSystemFont("LiberationSans-Regular.ttf", "DejaVuSans.ttf", "NotoSans-Regular.ttf");
        if (fontPath.isPresent()) {
            return PDType0Font.load(doc, fontPath.get().toFile());
        }
        return new PDType1Font(bold ? Standard14Fonts.FontName.HELVETICA_BOLD : Standard14Fonts.FontName.HELVETICA);
    }

    private void renderSvgIntoDocument(PDDocument doc, InputStream svgStream) throws Exception {
        DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
        dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        dbf.setExpandEntityReferences(false);
        Document xmlDoc = dbf.newDocumentBuilder().parse(svgStream);
        Element svg = xmlDoc.getDocumentElement();
        if (!"svg".equalsIgnoreCase(svg.getLocalName() != null ? svg.getLocalName() : svg.getTagName())) {
            throw PdfException.badRequest("invalid_svg", "Root element must be <svg>.");
        }

        float vbX = 0f;
        float vbY = 0f;
        float width = parseSvgDimension(svg.getAttribute("width"), 595f);
        float height = parseSvgDimension(svg.getAttribute("height"), 842f);
        String viewBox = svg.getAttribute("viewBox");
        if (viewBox != null && !viewBox.isBlank()) {
            List<Float> nums = parseNumbers(viewBox);
            if (nums.size() == 4 && nums.get(2) > 0 && nums.get(3) > 0) {
                vbX = nums.get(0);
                vbY = nums.get(1);
                width = nums.get(2);
                height = nums.get(3);
            }
        }

        PDPage page = new PDPage(new PDRectangle(width, height));
        doc.addPage(page);
        PDFont font = loadFontOrDefault(doc, false);
        try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
            renderSvgChildren(cs, svg, vbX, vbY, height, font);
        }
    }

    private void renderSvgChildren(
            PDPageContentStream cs, Element parent, float vbX, float vbY, float pageH, PDFont font)
            throws IOException {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node n = children.item(i);
            if (!(n instanceof Element el)) {
                continue;
            }
            String tag = (el.getLocalName() != null ? el.getLocalName() : el.getTagName()).toLowerCase(Locale.ROOT);
            switch (tag) {
                case "g" -> renderSvgChildren(cs, el, vbX, vbY, pageH, font);
                case "rect" -> {
                    float x = parseSvgDimension(el.getAttribute("x"), 0f) - vbX;
                    float y = pageH - (parseSvgDimension(el.getAttribute("y"), 0f) - vbY)
                            - parseSvgDimension(el.getAttribute("height"), 0f);
                    float w = parseSvgDimension(el.getAttribute("width"), 0f);
                    float h = parseSvgDimension(el.getAttribute("height"), 0f);
                    if (w > 0 && h > 0) {
                        cs.addRect(x, y, w, h);
                        paintSvgShape(cs, el);
                    }
                }
                case "circle" -> {
                    float cx = parseSvgDimension(el.getAttribute("cx"), 0f) - vbX;
                    float cy = pageH - (parseSvgDimension(el.getAttribute("cy"), 0f) - vbY);
                    float r = parseSvgDimension(el.getAttribute("r"), 0f);
                    if (r > 0) {
                        appendEllipsePath(cs, cx, cy, r, r);
                        paintSvgShape(cs, el);
                    }
                }
                case "ellipse" -> {
                    float cx = parseSvgDimension(el.getAttribute("cx"), 0f) - vbX;
                    float cy = pageH - (parseSvgDimension(el.getAttribute("cy"), 0f) - vbY);
                    float rx = parseSvgDimension(el.getAttribute("rx"), 0f);
                    float ry = parseSvgDimension(el.getAttribute("ry"), 0f);
                    if (rx > 0 && ry > 0) {
                        appendEllipsePath(cs, cx, cy, rx, ry);
                        paintSvgShape(cs, el);
                    }
                }
                case "line" -> {
                    float x1 = parseSvgDimension(el.getAttribute("x1"), 0f) - vbX;
                    float y1 = pageH - (parseSvgDimension(el.getAttribute("y1"), 0f) - vbY);
                    float x2 = parseSvgDimension(el.getAttribute("x2"), 0f) - vbX;
                    float y2 = pageH - (parseSvgDimension(el.getAttribute("y2"), 0f) - vbY);
                    cs.moveTo(x1, y1);
                    cs.lineTo(x2, y2);
                    applyStroke(cs, el, Color.BLACK);
                    cs.stroke();
                }
                case "polyline", "polygon" -> {
                    List<Float> pts = parseNumbers(el.getAttribute("points"));
                    if (pts.size() >= 4) {
                        cs.moveTo(pts.get(0) - vbX, pageH - (pts.get(1) - vbY));
                        for (int p = 2; p + 1 < pts.size(); p += 2) {
                            cs.lineTo(pts.get(p) - vbX, pageH - (pts.get(p + 1) - vbY));
                        }
                        if ("polygon".equals(tag)) {
                            cs.closePath();
                        }
                        paintSvgShape(cs, el);
                    }
                }
                case "path" -> {
                    drawBasicSvgPath(cs, el.getAttribute("d"), vbX, vbY, pageH);
                    paintSvgShape(cs, el);
                }
                case "text" -> {
                    String txt = el.getTextContent();
                    if (txt != null && !txt.isBlank()) {
                        float x = parseSvgDimension(el.getAttribute("x"), 0f) - vbX;
                        float y = pageH - (parseSvgDimension(el.getAttribute("y"), 16f) - vbY);
                        float fs = parseSvgDimension(el.getAttribute("font-size"), 14f);
                        Color fill = parseSvgColor(el.getAttribute("fill"), Color.BLACK);
                        cs.beginText();
                        cs.setFont(font, fs);
                        cs.setNonStrokingColor(fill);
                        cs.newLineAtOffset(x, y);
                        cs.showText(sanitizeForFont(txt.trim(), font));
                        cs.endText();
                    }
                }
                default -> {
                    // Ignore non-visual metadata tags like <title>, <desc>, <defs>.
                }
            }
        }
    }

    private static void paintSvgShape(PDPageContentStream cs, Element el) throws IOException {
        String fillAttr = el.getAttribute("fill");
        String strokeAttr = el.getAttribute("stroke");
        boolean hasFill = !"none".equalsIgnoreCase(fillAttr);
        boolean hasStroke = strokeAttr != null && !strokeAttr.isBlank() && !"none".equalsIgnoreCase(strokeAttr);

        if (hasFill) {
            cs.setNonStrokingColor(parseSvgColor(fillAttr, Color.BLACK));
        }
        if (hasStroke) {
            applyStroke(cs, el, Color.BLACK);
        }
        if (hasFill && hasStroke) {
            cs.fillAndStroke();
        } else if (hasFill) {
            cs.fill();
        } else if (hasStroke) {
            cs.stroke();
        } else {
            cs.fill();
        }
    }

    private static void applyStroke(PDPageContentStream cs, Element el, Color fallback) throws IOException {
        cs.setStrokingColor(parseSvgColor(el.getAttribute("stroke"), fallback));
        cs.setLineWidth(Math.max(0.5f, parseSvgDimension(el.getAttribute("stroke-width"), 1f)));
    }

    private static void appendEllipsePath(PDPageContentStream cs, float cx, float cy, float rx, float ry)
            throws IOException {
        float k = 0.55228475f;
        cs.moveTo(cx + rx, cy);
        cs.curveTo(cx + rx, cy + k * ry, cx + k * rx, cy + ry, cx, cy + ry);
        cs.curveTo(cx - k * rx, cy + ry, cx - rx, cy + k * ry, cx - rx, cy);
        cs.curveTo(cx - rx, cy - k * ry, cx - k * rx, cy - ry, cx, cy - ry);
        cs.curveTo(cx + k * rx, cy - ry, cx + rx, cy - k * ry, cx + rx, cy);
        cs.closePath();
    }

    private static void drawBasicSvgPath(
            PDPageContentStream cs, String d, float vbX, float vbY, float pageH) throws IOException {
        if (d == null || d.isBlank()) {
            return;
        }
        Matcher m = Pattern.compile("([MmLlHhVvCcZz])|([-+]?(?:\\d*\\.\\d+|\\d+)(?:[eE][-+]?\\d+)?)").matcher(d);
        List<String> tokens = new ArrayList<>();
        while (m.find()) {
            tokens.add(m.group());
        }
        float curX = 0f;
        float curY = 0f;
        char cmd = 'M';
        int i = 0;
        while (i < tokens.size()) {
            String tok = tokens.get(i);
            if (tok.length() == 1 && Character.isLetter(tok.charAt(0))) {
                cmd = tok.charAt(0);
                i++;
                if (cmd == 'Z' || cmd == 'z') {
                    cs.closePath();
                }
                continue;
            }
            switch (cmd) {
                case 'M', 'm' -> {
                    if (i + 1 >= tokens.size()) {
                        return;
                    }
                    float nx = Float.parseFloat(tokens.get(i++));
                    float ny = Float.parseFloat(tokens.get(i++));
                    curX = cmd == 'm' ? curX + nx : nx;
                    curY = cmd == 'm' ? curY + ny : ny;
                    cs.moveTo(curX - vbX, pageH - (curY - vbY));
                    cmd = cmd == 'm' ? 'l' : 'L';
                }
                case 'L', 'l' -> {
                    if (i + 1 >= tokens.size()) {
                        return;
                    }
                    float nx = Float.parseFloat(tokens.get(i++));
                    float ny = Float.parseFloat(tokens.get(i++));
                    curX = cmd == 'l' ? curX + nx : nx;
                    curY = cmd == 'l' ? curY + ny : ny;
                    cs.lineTo(curX - vbX, pageH - (curY - vbY));
                }
                case 'H', 'h' -> {
                    float nx = Float.parseFloat(tokens.get(i++));
                    curX = cmd == 'h' ? curX + nx : nx;
                    cs.lineTo(curX - vbX, pageH - (curY - vbY));
                }
                case 'V', 'v' -> {
                    float ny = Float.parseFloat(tokens.get(i++));
                    curY = cmd == 'v' ? curY + ny : ny;
                    cs.lineTo(curX - vbX, pageH - (curY - vbY));
                }
                case 'C', 'c' -> {
                    if (i + 5 >= tokens.size()) {
                        return;
                    }
                    boolean rel = cmd == 'c';
                    float x1 = Float.parseFloat(tokens.get(i++)) + (rel ? curX : 0);
                    float y1 = Float.parseFloat(tokens.get(i++)) + (rel ? curY : 0);
                    float x2 = Float.parseFloat(tokens.get(i++)) + (rel ? curX : 0);
                    float y2 = Float.parseFloat(tokens.get(i++)) + (rel ? curY : 0);
                    float x3 = Float.parseFloat(tokens.get(i++)) + (rel ? curX : 0);
                    float y3 = Float.parseFloat(tokens.get(i++)) + (rel ? curY : 0);
                    cs.curveTo(x1 - vbX, pageH - (y1 - vbY), x2 - vbX, pageH - (y2 - vbY),
                            x3 - vbX, pageH - (y3 - vbY));
                    curX = x3;
                    curY = y3;
                }
                default -> i++;
            }
        }
    }

    private static List<StyledBlock> parseMarkdownBlocks(String markdown) {
        List<StyledBlock> blocks = new ArrayList<>();
        String[] lines = markdown.split("\\r?\\n");
        boolean inCode = false;
        StringBuilder codeBuf = new StringBuilder();
        StringBuilder paraBuf = new StringBuilder();

        for (String line : lines) {
            if (line.trim().startsWith("```")) {
                flushParagraph(paraBuf, blocks);
                if (inCode) {
                    blocks.add(new StyledBlock(BlockKind.CODE, codeBuf.toString().trim()));
                    codeBuf.setLength(0);
                    inCode = false;
                } else {
                    inCode = true;
                }
                continue;
            }
            if (inCode) {
                codeBuf.append(line).append(' ');
                continue;
            }
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                flushParagraph(paraBuf, blocks);
            } else if (trimmed.equals("---") || trimmed.equals("***")) {
                flushParagraph(paraBuf, blocks);
                blocks.add(new StyledBlock(BlockKind.RULE, ""));
            } else if (trimmed.startsWith("### ")) {
                flushParagraph(paraBuf, blocks);
                blocks.add(new StyledBlock(BlockKind.H3, stripInlineMarkdown(trimmed.substring(4))));
            } else if (trimmed.startsWith("## ")) {
                flushParagraph(paraBuf, blocks);
                blocks.add(new StyledBlock(BlockKind.H2, stripInlineMarkdown(trimmed.substring(3))));
            } else if (trimmed.startsWith("# ")) {
                flushParagraph(paraBuf, blocks);
                blocks.add(new StyledBlock(BlockKind.H1, stripInlineMarkdown(trimmed.substring(2))));
            } else if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
                flushParagraph(paraBuf, blocks);
                blocks.add(new StyledBlock(BlockKind.LIST_ITEM, stripInlineMarkdown(trimmed.substring(2))));
            } else {
                if (!paraBuf.isEmpty()) {
                    paraBuf.append(' ');
                }
                paraBuf.append(stripInlineMarkdown(trimmed));
            }
        }
        flushParagraph(paraBuf, blocks);
        if (!codeBuf.isEmpty()) {
            blocks.add(new StyledBlock(BlockKind.CODE, codeBuf.toString().trim()));
        }
        return blocks;
    }

    private static byte[] readZipEntryBounded(ZipInputStream zis, long remainingTotalBudget) throws IOException {
        long limit = Math.min(MAX_ZIP_ENTRY_BYTES, remainingTotalBudget);
        if (limit <= 0) {
            throw new PdfException(HttpStatus.PAYLOAD_TOO_LARGE, "zip_limit_exceeded",
                    "ZIP archive decompressed size exceeds the 200 MB safety limit.");
        }
        byte[] buf = new byte[8192];
        var out = new ByteArrayOutputStream();
        long readTotal = 0L;
        int n;
        while ((n = zis.read(buf)) != -1) {
            readTotal += n;
            if (readTotal > limit) {
                throw new PdfException(HttpStatus.PAYLOAD_TOO_LARGE, "zip_limit_exceeded",
                        "ZIP archive decompressed content exceeds safe memory limits.");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static List<String> wrapText(String text, PDFont font, float fontSize, float maxWidth) {
        if (text == null || text.isEmpty()) {
            return List.of("");
        }
        String[] words = text.split("\\s+");
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String word : words) {
            String candidate = current.isEmpty() ? word : current + " " + word;
            if (safeTextWidth(font, candidate, fontSize) <= maxWidth || current.isEmpty()) {
                current.setLength(0);
                current.append(candidate);
            } else {
                lines.add(current.toString());
                current.setLength(0);
                current.append(word);
            }
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    private static float safeTextWidth(PDFont font, String text, float fontSize) {
        try {
            return (font.getStringWidth(sanitizeForFont(text, font)) / 1000f) * fontSize;
        } catch (Exception ex) {
            return text.length() * fontSize * 0.55f;
        }
    }

    private static String sanitizeForFont(String text, PDFont font) {
        if (font instanceof PDType0Font) {
            return text;
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            sb.append(c >= 32 && c <= 255 ? c : '?');
        }
        return sb.toString();
    }

    private static void flushParagraph(StringBuilder paraBuf, List<StyledBlock> blocks) {
        if (!paraBuf.isEmpty()) {
            blocks.add(new StyledBlock(BlockKind.PARAGRAPH, paraBuf.toString().trim()));
            paraBuf.setLength(0);
        }
    }

    private static String stripInlineMarkdown(String text) {
        return text
                .replaceAll("\\*\\*(.+?)\\*\\*", "$1")
                .replaceAll("__(.+?)__", "$1")
                .replaceAll("\\*(.+?)\\*", "$1")
                .replaceAll("_(.+?)_", "$1")
                .replaceAll("`([^`]+)`", "$1")
                .replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1");
    }

    private static BufferedImage renderStitchedSingleImage(
            PDDocument doc,
            PDFRenderer renderer,
            List<Integer> pages,
            int renderDpi,
            ImageType imageType) throws IOException {
        double scale = renderDpi / 72.0;
        int maxW = 1;
        long totalH = 0L;
        for (int p : pages) {
            PDRectangle box = PdfPageService.effectiveRotatedBox(doc.getPage(p - 1));
            int pw = Math.max(1, (int) Math.round(box.getWidth() * scale));
            int ph = Math.max(1, (int) Math.round(box.getHeight() * scale));
            maxW = Math.max(maxW, pw);
            totalH += ph;
            if (totalH > MAX_SINGLE_IMAGE_HEIGHT || (long) maxW * totalH > MAX_SINGLE_IMAGE_PIXELS) {
                throw PdfException.unprocessable("image_too_large",
                        "Combined single image exceeds safe memory limit (100 MP / 65500 px). "
                                + "Reduce DPI, select fewer pages, or use singleOrMultiple=multiple.");
            }
        }

        int bufType = imageType == ImageType.GRAY ? BufferedImage.TYPE_BYTE_GRAY
                : (imageType == ImageType.BINARY ? BufferedImage.TYPE_BYTE_BINARY : BufferedImage.TYPE_INT_RGB);
        BufferedImage combined = new BufferedImage(maxW, (int) totalH, bufType);
        Graphics2D g = combined.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, combined.getWidth(), combined.getHeight());
        int y = 0;
        for (int p : pages) {
            BufferedImage pageImg = renderer.renderImageWithDPI(p - 1, renderDpi, imageType);
            int x = Math.max(0, (maxW - pageImg.getWidth()) / 2);
            g.drawImage(pageImg, x, y, null);
            y += pageImg.getHeight();
        }
        g.dispose();
        return combined;
    }

    private static BufferedImage convertImageColor(BufferedImage src, String colorType) {
        if ("greyscale".equals(colorType)) {
            BufferedImage gray = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_GRAY);
            Graphics2D g = gray.createGraphics();
            g.drawImage(src, 0, 0, null);
            g.dispose();
            return gray;
        }
        if ("blackwhite".equals(colorType)) {
            BufferedImage bw = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_BYTE_BINARY);
            Graphics2D g = bw.createGraphics();
            g.drawImage(src, 0, 0, null);
            g.dispose();
            return bw;
        }
        return src;
    }

    private static BufferedImage toRgb(BufferedImage src) {
        if (src.getType() == BufferedImage.TYPE_INT_RGB || src.getType() == BufferedImage.TYPE_BYTE_GRAY) {
            return src;
        }
        BufferedImage rgb = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = rgb.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, src.getWidth(), src.getHeight());
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return rgb;
    }

    private static String normalizeColorType(String colorType) {
        if (colorType == null || colorType.isBlank()) {
            return "color";
        }
        String norm = colorType.trim().toLowerCase(Locale.ROOT);
        if ("grayscale".equals(norm) || "greyscale".equals(norm)) {
            return "greyscale";
        }
        if ("color".equals(norm) || "blackwhite".equals(norm)) {
            return norm;
        }
        throw PdfException.badRequest("invalid_color_type",
                "colorType must be color, greyscale/grayscale, or blackwhite.");
    }

    private static MediaType mediaTypeForImage(String format) {
        return switch (format) {
            case "jpeg" -> MediaType.IMAGE_JPEG;
            case "gif" -> MediaType.IMAGE_GIF;
            case "tiff" -> MediaType.parseMediaType("image/tiff");
            case "bmp" -> MediaType.parseMediaType("image/bmp");
            default -> MediaType.IMAGE_PNG;
        };
    }

    private static float parseSvgDimension(String raw, float fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        Matcher m = NUMBER_PATTERN.matcher(raw);
        return m.find() ? Float.parseFloat(m.group()) : fallback;
    }

    private static List<Float> parseNumbers(String raw) {
        List<Float> list = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return list;
        }
        Matcher m = NUMBER_PATTERN.matcher(raw);
        while (m.find()) {
            list.add(Float.parseFloat(m.group()));
        }
        return list;
    }

    private static Color parseSvgColor(String raw, Color fallback) {
        if (raw == null || raw.isBlank() || "none".equalsIgnoreCase(raw)) {
            return fallback;
        }
        String clean = raw.trim();
        if (clean.startsWith("#")) {
            clean = clean.substring(1);
            if (clean.length() == 3) {
                clean = "" + clean.charAt(0) + clean.charAt(0)
                        + clean.charAt(1) + clean.charAt(1)
                        + clean.charAt(2) + clean.charAt(2);
            }
            if (clean.length() == 6) {
                try {
                    return new Color(Integer.parseInt(clean, 16));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
            }
        }
        return switch (clean.toLowerCase(Locale.ROOT)) {
            case "black" -> Color.BLACK;
            case "white" -> Color.WHITE;
            case "red" -> Color.RED;
            case "green" -> Color.GREEN;
            case "blue" -> Color.BLUE;
            case "gray", "grey" -> Color.GRAY;
            default -> fallback;
        };
    }

    private enum BlockKind { H1, H2, H3, PARAGRAPH, LIST_ITEM, CODE, RULE }

    private record StyledBlock(BlockKind kind, String text) {}

    private record NamedBytes(String name, byte[] bytes) {}

    public record PdfToImagesResult(byte[] bytes, MediaType mediaType, String filename) {}

    public record SvgConversionResult(byte[] bytes, MediaType mediaType, String filename) {}
}
