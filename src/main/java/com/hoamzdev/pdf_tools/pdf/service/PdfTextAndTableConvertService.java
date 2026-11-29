package com.hoamzdev.pdf_tools.pdf.service;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.support.PageSelectionParser;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PdfTextAndTableConvertService {
    private final PdfDocumentLoader loader;
    private final PageSelectionParser pageParser;

    public PdfTextAndTableConvertService(PdfDocumentLoader loader, PageSelectionParser pageParser) {
        this.loader = loader;
        this.pageParser = pageParser;
    }

    public byte[] pdfToTextOrRtf(MultipartFile file, String outputFormat) {
        String fmt = (outputFormat == null || outputFormat.isBlank())
                ? "txt"
                : outputFormat.trim().toLowerCase(Locale.ROOT);
        if (!"txt".equals(fmt) && !"rtf".equals(fmt)) {
            throw PdfException.badRequest("invalid_output_format", "outputFormat must be txt or rtf.");
        }
        try (PDDocument doc = loader.open(file)) {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            String text = stripper.getText(doc);
            if ("txt".equals(fmt)) {
                return text.getBytes(StandardCharsets.UTF_8);
            }
            return toRtfBytes(text);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_text_failed", "Failed to extract text from PDF.", ex);
        }
    }

    public byte[] pdfToCsv(MultipartFile file, String pageNumbers) {
        try (PDDocument doc = loader.open(file)) {
            List<Integer> pages = pageParser.parseSelection(pageNumbers, doc.getNumberOfPages());
            StringBuilder csv = new StringBuilder();
            for (int i = 0; i < pages.size(); i++) {
                List<List<String>> rows = extractTableRows(doc, pages.get(i));
                for (List<String> row : rows) {
                    for (int c = 0; c < row.size(); c++) {
                        if (c > 0) {
                            csv.append(',');
                        }
                        csv.append(escapeCsv(row.get(c)));
                    }
                    csv.append('\n');
                }
            }
            if (csv.isEmpty()) {
                csv.append('\n');
            }
            return csv.toString().getBytes(StandardCharsets.UTF_8);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_csv_failed", "Failed to extract table CSV from PDF.", ex);
        }
    }

    public byte[] pdfToSpreadsheet(MultipartFile file, String pageNumbers) {
        try (PDDocument doc = loader.open(file)) {
            List<Integer> pages = pageParser.parseSelection(pageNumbers, doc.getNumberOfPages());
            List<List<List<String>>> sheets = new ArrayList<>(pages.size());
            for (int pageNum : pages) {
                sheets.add(extractTableRows(doc, pageNum));
            }
            return buildXlsxArchive(sheets);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_xlsx_failed", "Failed to convert PDF tables to XLSX.", ex);
        }
    }

    public byte[] pdfToMarkdown(MultipartFile file) {
        try (PDDocument doc = loader.open(file)) {
            List<ExtractedPage> pages = extractStructuredPages(doc);
            StringBuilder md = new StringBuilder();
            for (int i = 0; i < pages.size(); i++) {
                if (i > 0) {
                    md.append("\n---\n\n");
                }
                for (TextLine line : pages.get(i).lines()) {
                    String text = line.text().trim();
                    if (text.isEmpty()) {
                        continue;
                    }
                    if (line.avgFontSize() >= 18f) {
                        md.append("# ").append(text).append("\n\n");
                    } else if (line.avgFontSize() >= 14f) {
                        md.append("## ").append(text).append("\n\n");
                    } else if (line.bold() && text.length() < 90) {
                        md.append("**").append(text).append("**\n\n");
                    } else if (line.italic()) {
                        md.append("*").append(text).append("*\n\n");
                    } else {
                        md.append(text).append("\n\n");
                    }
                }
            }
            if (md.isEmpty()) {
                md.append("\n");
            }
            return md.toString().getBytes(StandardCharsets.UTF_8);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_markdown_failed", "Failed to convert PDF to Markdown.", ex);
        }
    }

    public byte[] pdfToXml(MultipartFile file) {
        try (PDDocument doc = loader.open(file)) {
            List<ExtractedPage> pages = extractStructuredPages(doc);
            StringBuilder xml = new StringBuilder();
            xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<document pages=\"")
               .append(pages.size()).append("\">\n");
            for (ExtractedPage page : pages) {
                xml.append("  <page number=\"").append(page.pageNumber())
                   .append("\" width=\"").append(page.width())
                   .append("\" height=\"").append(page.height()).append("\">\n");
                for (TextLine line : page.lines()) {
                    String escaped = escapeXml(line.text().trim());
                    if (escaped.isEmpty()) {
                        continue;
                    }
                    xml.append("    <line y=\"").append(String.format(Locale.ROOT, "%.2f", line.y()))
                       .append("\" fontSize=\"").append(String.format(Locale.ROOT, "%.2f", line.avgFontSize()))
                       .append("\" bold=\"").append(line.bold())
                       .append("\" italic=\"").append(line.italic()).append("\">")
                       .append(escaped).append("</line>\n");
                }
                xml.append("  </page>\n");
            }
            xml.append("</document>\n");
            return xml.toString().getBytes(StandardCharsets.UTF_8);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_xml_failed", "Failed to convert PDF to XML.", ex);
        }
    }

    public byte[] pdfToWord(MultipartFile file, String outputFormat) {
        String fmt = (outputFormat == null || outputFormat.isBlank())
                ? "docx"
                : outputFormat.trim().toLowerCase(Locale.ROOT);
        if (!"docx".equals(fmt)) {
            throw PdfException.notImplemented("unsupported_word_format",
                    "Only DOCX export is supported without an external Office converter (got '" + fmt + "').");
        }
        try (PDDocument doc = loader.open(file)) {
            List<ExtractedPage> pages = extractStructuredPages(doc);
            return buildDocxArchive(pages);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_docx_failed", "Failed to convert PDF to DOCX.", ex);
        }
    }

    public byte[] pdfToPresentation(MultipartFile file, String outputFormat) {
        String fmt = (outputFormat == null || outputFormat.isBlank())
                ? "pptx"
                : outputFormat.trim().toLowerCase(Locale.ROOT);
        if (!"pptx".equals(fmt)) {
            throw PdfException.notImplemented("unsupported_presentation_format",
                    "Only PPTX export is supported without an external Office converter (got '" + fmt + "').");
        }
        try (PDDocument doc = loader.open(file)) {
            PDFRenderer renderer = new PDFRenderer(doc);
            List<byte[]> slideImages = new ArrayList<>(doc.getNumberOfPages());
            for (int i = 0; i < doc.getNumberOfPages(); i++) {
                BufferedImage img = renderer.renderImageWithDPI(i, 150f);
                ByteArrayOutputStream imgOut = new ByteArrayOutputStream();
                ImageIO.write(img, "png", imgOut);
                slideImages.add(imgOut.toByteArray());
            }
            return buildPptxArchive(slideImages);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("pdf_pptx_failed", "Failed to convert PDF to PPTX.", ex);
        }
    }

    public List<ExtractedPage> extractStructuredPages(PDDocument doc) throws IOException {
        List<ExtractedPage> pages = new ArrayList<>(doc.getNumberOfPages());
        for (int p = 1; p <= doc.getNumberOfPages(); p++) {
            PDPage pdPage = doc.getPage(p - 1);
            PDRectangle box = PdfPageService.effectiveRotatedBox(pdPage);
            List<GlyphCluster> glyphs = collectGlyphs(doc, p);
            List<TextLine> lines = clusterLines(glyphs);
            pages.add(new ExtractedPage(p, box.getWidth(), box.getHeight(), lines));
        }
        return pages;
    }

    private List<List<String>> extractTableRows(PDDocument doc, int pageNumber) throws IOException {
        List<GlyphCluster> glyphs = collectGlyphs(doc, pageNumber);
        if (glyphs.isEmpty()) {
            return List.of();
        }
        List<List<GlyphCluster>> rawRows = groupGlyphsByRow(glyphs);
        List<Float> columnStarts = detectColumnAnchors(rawRows);
        List<List<String>> table = new ArrayList<>(rawRows.size());
        for (List<GlyphCluster> rowGlyphs : rawRows) {
            String[] cells = new String[columnStarts.size()];
            for (int i = 0; i < cells.length; i++) {
                cells[i] = "";
            }
            List<List<GlyphCluster>> cellBuckets = new ArrayList<>(columnStarts.size());
            for (int i = 0; i < columnStarts.size(); i++) {
                cellBuckets.add(new ArrayList<>());
            }
            for (GlyphCluster g : rowGlyphs) {
                int colIdx = findClosestColumn(g.x(), columnStarts);
                cellBuckets.get(colIdx).add(g);
            }
            for (int i = 0; i < columnStarts.size(); i++) {
                cells[i] = joinWords(cellBuckets.get(i));
            }
            table.add(List.of(cells));
        }
        return table;
    }

    private List<GlyphCluster> collectGlyphs(PDDocument doc, int pageNumber) throws IOException {
        List<GlyphCluster> list = new ArrayList<>();
        PDFTextStripper stripper = new PDFTextStripper() {
            @Override
            protected void writeString(String text, List<TextPosition> textPositions) {
                for (TextPosition tp : textPositions) {
                    String u = tp.getUnicode();
                    if (u == null || u.isEmpty()) {
                        continue;
                    }
                    String fontName = tp.getFont() != null && tp.getFont().getName() != null
                            ? tp.getFont().getName().toLowerCase(Locale.ROOT) : "";
                    boolean bold = fontName.contains("bold") || fontName.contains("black") || fontName.contains("heavy");
                    boolean italic = fontName.contains("italic") || fontName.contains("oblique");
                    list.add(new GlyphCluster(
                            u, tp.getXDirAdj(), tp.getYDirAdj(), tp.getWidthDirAdj(),
                            tp.getFontSizeInPt() > 0 ? tp.getFontSizeInPt() : 10f, bold, italic));
                }
            }
        };
        stripper.setSortByPosition(true);
        stripper.setStartPage(pageNumber);
        stripper.setEndPage(pageNumber);
        stripper.getText(doc);
        return list;
    }

    private static List<List<GlyphCluster>> groupGlyphsByRow(List<GlyphCluster> glyphs) {
        List<GlyphCluster> sorted = new ArrayList<>(glyphs);
        sorted.sort(Comparator.comparingDouble(GlyphCluster::y).thenComparingDouble(GlyphCluster::x));
        List<List<GlyphCluster>> rows = new ArrayList<>();
        for (GlyphCluster g : sorted) {
            if (rows.isEmpty()) {
                rows.add(new ArrayList<>(List.of(g)));
                continue;
            }
            List<GlyphCluster> lastRow = rows.get(rows.size() - 1);
            float avgY = lastRow.get(0).y();
            if (Math.abs(g.y() - avgY) <= Math.max(3.0f, lastRow.get(0).fontSize() * 0.45f)) {
                lastRow.add(g);
            } else {
                rows.add(new ArrayList<>(List.of(g)));
            }
        }
        for (List<GlyphCluster> row : rows) {
            row.sort(Comparator.comparingDouble(GlyphCluster::x));
        }
        return rows;
    }

    private static List<TextLine> clusterLines(List<GlyphCluster> glyphs) {
        List<List<GlyphCluster>> rows = groupGlyphsByRow(glyphs);
        List<TextLine> lines = new ArrayList<>(rows.size());
        for (List<GlyphCluster> row : rows) {
            String text = joinWords(row);
            float avgSize = 0f;
            int boldCount = 0;
            int italicCount = 0;
            for (GlyphCluster g : row) {
                avgSize += g.fontSize();
                if (g.bold()) {
                    boldCount++;
                }
                if (g.italic()) {
                    italicCount++;
                }
            }
            avgSize /= Math.max(1, row.size());
            lines.add(new TextLine(
                    text,
                    row.get(0).y(),
                    avgSize,
                    boldCount > row.size() / 2,
                    italicCount > row.size() / 2));
        }
        return lines;
    }

    private static List<Float> detectColumnAnchors(List<List<GlyphCluster>> rows) {
        List<Float> segmentStarts = new ArrayList<>();
        for (List<GlyphCluster> row : rows) {
            GlyphCluster prev = null;
            for (GlyphCluster g : row) {
                if (g.text().isBlank()) {
                    continue;
                }
                if (prev == null || (g.x() - (prev.x() + prev.width())) > Math.max(10f, g.fontSize() * 1.1f)) {
                    segmentStarts.add(g.x());
                }
                prev = g;
            }
        }
        if (segmentStarts.isEmpty()) {
            return List.of(0f);
        }
        segmentStarts.sort(Float::compare);
        List<Float> anchors = new ArrayList<>();
        for (float x : segmentStarts) {
            if (anchors.isEmpty() || (x - anchors.get(anchors.size() - 1)) > 16f) {
                anchors.add(x);
            }
        }
        return anchors;
    }

    private static int findClosestColumn(float x, List<Float> anchors) {
        int idx = 0;
        for (int i = 1; i < anchors.size(); i++) {
            if (x >= anchors.get(i) - 6f) {
                idx = i;
            }
        }
        return idx;
    }

    private static String joinWords(List<GlyphCluster> glyphs) {
        if (glyphs.isEmpty()) {
            return "";
        }
        glyphs.sort(Comparator.comparingDouble(GlyphCluster::x));
        StringBuilder sb = new StringBuilder();
        GlyphCluster prev = null;
        for (GlyphCluster g : glyphs) {
            if (prev != null) {
                float gap = g.x() - (prev.x() + prev.width());
                if (gap > Math.max(1.8f, g.fontSize() * 0.22f) && !sb.toString().endsWith(" ") && !g.text().equals(" ")) {
                    sb.append(' ');
                }
            }
            sb.append(g.text());
            prev = g;
        }
        return sb.toString().trim();
    }

    private static byte[] toRtfBytes(String text) {
        StringBuilder rtf = new StringBuilder();
        rtf.append("{\\rtf1\\ansi\\deff0{\\fonttbl{\\f0\\fswiss Helvetica;}}\\f0\\fs22 ");
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' || c == '{' || c == '}') {
                rtf.append('\\').append(c);
            } else if (c == '\n') {
                rtf.append("\\par\n");
            } else if (c == '\r') {
                // Skip CR; LF emits \par.
            } else if (c < 128) {
                rtf.append(c);
            } else {
                rtf.append("\\u").append((int) c).append('?');
            }
        }
        rtf.append('}');
        return rtf.toString().getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] buildXlsxArchive(List<List<List<String>>> sheets) throws IOException {
        try (var baos = new ByteArrayOutputStream(); var zos = new ZipOutputStream(baos)) {
            StringBuilder ct = new StringBuilder();
            ct.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
              .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
              .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
              .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
              .append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
              .append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>");
            for (int i = 1; i <= sheets.size(); i++) {
                ct.append("<Override PartName=\"/xl/worksheets/sheet").append(i)
                  .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
            }
            ct.append("</Types>");
            writeZipText(zos, "[Content_Types].xml", ct.toString());

            writeZipText(zos, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
                    + "</Relationships>");

            StringBuilder wb = new StringBuilder();
            wb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
              .append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
              .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>");
            StringBuilder wbRels = new StringBuilder();
            wbRels.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                  .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
            for (int i = 1; i <= sheets.size(); i++) {
                wb.append("<sheet name=\"Page ").append(i).append("\" sheetId=\"").append(i)
                  .append("\" r:id=\"rId").append(i).append("\"/>");
                wbRels.append("<Relationship Id=\"rId").append(i)
                      .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
                      .append(i).append(".xml\"/>");
            }
            wbRels.append("<Relationship Id=\"rId").append(sheets.size() + 1)
                  .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
                  .append("</Relationships>");
            wb.append("</sheets></workbook>");
            writeZipText(zos, "xl/workbook.xml", wb.toString());
            writeZipText(zos, "xl/_rels/workbook.xml.rels", wbRels.toString());
            writeZipText(zos, "xl/styles.xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                    + "<fonts count=\"1\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font></fonts>"
                    + "<fills count=\"1\"><fill><patternFill patternType=\"none\"/></fill></fills>"
                    + "<borders count=\"1\"><border/></borders>"
                    + "<cellStyleXfs count=\"1\"><xf/></cellStyleXfs>"
                    + "<cellXfs count=\"1\"><xf xfId=\"0\"/></cellXfs></styleSheet>");

            for (int i = 0; i < sheets.size(); i++) {
                StringBuilder ws = new StringBuilder();
                ws.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                  .append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>");
                List<List<String>> rows = sheets.get(i);
                for (int r = 0; r < rows.size(); r++) {
                    ws.append("<row r=\"").append(r + 1).append("\">");
                    List<String> row = rows.get(r);
                    for (int c = 0; c < row.size(); c++) {
                        String ref = colName(c) + (r + 1);
                        ws.append("<c r=\"").append(ref).append("\" t=\"inlineStr\"><is><t>")
                          .append(escapeXml(row.get(c))).append("</t></is></c>");
                    }
                    ws.append("</row>");
                }
                ws.append("</sheetData></worksheet>");
                writeZipText(zos, "xl/worksheets/sheet" + (i + 1) + ".xml", ws.toString());
            }
            zos.finish();
            return baos.toByteArray();
        }
    }

    private static byte[] buildDocxArchive(List<ExtractedPage> pages) throws IOException {
        try (var baos = new ByteArrayOutputStream(); var zos = new ZipOutputStream(baos)) {
            writeZipText(zos, "[Content_Types].xml",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                    + "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
                    + "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
                    + "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>"
                    + "</Types>");
            writeZipText(zos, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>"
                    + "</Relationships>");
            StringBuilder docXml = new StringBuilder();
            docXml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                  .append("<w:document xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\"><w:body>");
            for (int p = 0; p < pages.size(); p++) {
                if (p > 0) {
                    docXml.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>");
                }
                for (TextLine line : pages.get(p).lines()) {
                    String text = line.text().trim();
                    if (text.isEmpty()) {
                        continue;
                    }
                    docXml.append("<w:p><w:r><w:rPr>");
                    if (line.bold()) {
                        docXml.append("<w:b/>");
                    }
                    if (line.italic()) {
                        docXml.append("<w:i/>");
                    }
                    int halfPts = Math.max(16, Math.round(line.avgFontSize() * 2f));
                    docXml.append("<w:sz w:val=\"").append(halfPts).append("\"/>");
                    docXml.append("</w:rPr><w:t xml:space=\"preserve\">")
                          .append(escapeXml(text)).append("</w:t></w:r></w:p>");
                }
            }
            docXml.append("<w:sectPr/></w:body></w:document>");
            writeZipText(zos, "word/document.xml", docXml.toString());
            zos.finish();
            return baos.toByteArray();
        }
    }

    private static byte[] buildPptxArchive(List<byte[]> slidePngs) throws IOException {
        try (var baos = new ByteArrayOutputStream(); var zos = new ZipOutputStream(baos)) {
            StringBuilder ct = new StringBuilder();
            ct.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
              .append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
              .append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
              .append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
              .append("<Default Extension=\"png\" ContentType=\"image/png\"/>")
              .append("<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>");
            for (int i = 1; i <= slidePngs.size(); i++) {
                ct.append("<Override PartName=\"/ppt/slides/slide").append(i)
                  .append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>");
            }
            ct.append("</Types>");
            writeZipText(zos, "[Content_Types].xml", ct.toString());
            writeZipText(zos, "_rels/.rels",
                    "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>"
                    + "</Relationships>");

            StringBuilder pres = new StringBuilder();
            pres.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                .append("<p:presentation xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" ")
                .append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><p:sldIdLst>");
            StringBuilder presRels = new StringBuilder();
            presRels.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                    .append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");

            for (int i = 1; i <= slidePngs.size(); i++) {
                pres.append("<p:sldId id=\"").append(255 + i).append("\" r:id=\"rId").append(i).append("\"/>");
                presRels.append("<Relationship Id=\"rId").append(i)
                        .append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide\" Target=\"slides/slide")
                        .append(i).append(".xml\"/>");
            }
            pres.append("</p:sldIdLst><p:sldSz cx=\"9144000\" cy=\"6858000\"/></p:presentation>");
            presRels.append("</Relationships>");
            writeZipText(zos, "ppt/presentation.xml", pres.toString());
            writeZipText(zos, "ppt/_rels/presentation.xml.rels", presRels.toString());

            for (int i = 1; i <= slidePngs.size(); i++) {
                zos.putNextEntry(new ZipEntry("ppt/media/image" + i + ".png"));
                zos.write(slidePngs.get(i - 1));
                zos.closeEntry();

                writeZipText(zos, "ppt/slides/_rels/slide" + i + ".xml.rels",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                        + "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/image"
                        + i + ".png\"/></Relationships>");

                writeZipText(zos, "ppt/slides/slide" + i + ".xml",
                        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                        + "<p:sld xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\" "
                        + "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" "
                        + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                        + "<p:cSld><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>"
                        + "<p:grpSpPr/><p:pic><p:nvPicPr><p:cNvPr id=\"2\" name=\"Slide" + i + "\"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr>"
                        + "<p:blipFill><a:blip r:embed=\"rId1\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>"
                        + "<p:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"9144000\" cy=\"6858000\"/></a:xfrm>"
                        + "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></p:spPr></p:pic></p:spTree></p:cSld></p:sld>");
            }
            zos.finish();
            return baos.toByteArray();
        }
    }

    private static void writeZipText(ZipOutputStream zos, String name, String content) throws IOException {
        zos.putNextEntry(new ZipEntry(name));
        zos.write(content.getBytes(StandardCharsets.UTF_8));
        zos.closeEntry();
    }

    private static String colName(int index) {
        StringBuilder sb = new StringBuilder();
        int n = index;
        while (n >= 0) {
            sb.insert(0, (char) ('A' + (n % 26)));
            n = (n / 26) - 1;
        }
        return sb.toString();
    }

    private static String escapeCsv(String value) {
        if (value.contains(",") || value.contains("\"") || value.contains("\n") || value.contains("\r")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    public static String escapeXml(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&apos;");
                default -> {
                    if (c == 0x9 || c == 0xA || c == 0xD || (c >= 0x20 && c <= 0xD7FF) || (c >= 0xE000 && c <= 0xFFFD)) {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    private record GlyphCluster(String text, float x, float y, float width, float fontSize, boolean bold, boolean italic) {}

    public record TextLine(String text, float y, float avgFontSize, boolean bold, boolean italic) {}

    public record ExtractedPage(int pageNumber, float width, float height, List<TextLine> lines) {}
}
