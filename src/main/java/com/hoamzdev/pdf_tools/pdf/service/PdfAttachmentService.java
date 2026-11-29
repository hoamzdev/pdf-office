package com.hoamzdev.pdf_tools.pdf.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.hoamzdev.pdf_tools.common.exception.PdfException;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AttachmentInfo;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.AttachmentRenameOp;
import com.hoamzdev.pdf_tools.pdf.dto.PdfDtos.BatchAttachmentOps;
import com.hoamzdev.pdf_tools.pdf.support.PdfDocumentLoader;
import com.hoamzdev.pdf_tools.pdf.support.TempWorkspaceService;
import com.hoamzdev.pdf_tools.pdf.support.UploadValidator;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService;
import com.hoamzdev.pdf_tools.pdf.support.ZipOutputService.ZipEntryData;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentNameDictionary;
import org.apache.pdfbox.pdmodel.PDEmbeddedFilesNameTreeNode;
import org.apache.pdfbox.pdmodel.common.PDNameTreeNode;
import org.apache.pdfbox.pdmodel.common.filespecification.PDComplexFileSpecification;
import org.apache.pdfbox.pdmodel.common.filespecification.PDEmbeddedFile;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class PdfAttachmentService {
    private final PdfDocumentLoader loader;
    private final UploadValidator validator;
    private final ZipOutputService zipService;
    private final ObjectMapper objectMapper;

    public PdfAttachmentService(
            PdfDocumentLoader loader,
            UploadValidator validator,
            ZipOutputService zipService,
            ObjectMapper objectMapper) {
        this.loader = loader;
        this.validator = validator;
        this.zipService = zipService;
        this.objectMapper = objectMapper;
    }

    public List<AttachmentInfo> listAttachments(MultipartFile file) {
        try (PDDocument doc = loader.open(file)) {
            Map<String, PDComplexFileSpecification> map = getEmbeddedFiles(doc);
            List<AttachmentInfo> result = new ArrayList<>(map.size());
            for (var entry : map.entrySet()) {
                PDComplexFileSpecification spec = entry.getValue();
                PDEmbeddedFile ef = spec.getEmbeddedFile();
                Long size = ef != null ? (long) ef.getSize() : null;
                String subtype = ef != null ? ef.getSubtype() : null;
                String created = ef != null && ef.getCreationDate() != null
                        ? ef.getCreationDate().toInstant().toString() : null;
                String modified = ef != null && ef.getModDate() != null
                        ? ef.getModDate().toInstant().toString() : null;
                result.add(new AttachmentInfo(
                        entry.getKey(),
                        size,
                        subtype,
                        spec.getFileDescription(),
                        created,
                        modified));
            }
            return result;
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("list_attachments_failed", "Failed to list PDF attachments.", ex);
        }
    }

    public byte[] addAttachments(MultipartFile file, List<MultipartFile> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            throw PdfException.badRequest("missing_attachments", "At least one attachment file is required.");
        }
        validator.validateBatchSize(attachments);
        for (MultipartFile att : attachments) {
            validator.validateNonEmpty(att, "attachments");
        }
        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            Map<String, PDComplexFileSpecification> existing = new LinkedHashMap<>(getEmbeddedFiles(doc));
            for (MultipartFile att : attachments) {
                addAttachmentEntry(doc, existing, att);
            }
            saveEmbeddedFiles(doc, existing);
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("add_attachments_failed", "Failed to add attachments.", ex);
        }
    }

    public byte[] renameAttachment(MultipartFile file, String attachmentName, String newName) {
        if (attachmentName == null || attachmentName.isBlank() || newName == null || newName.isBlank()) {
            throw PdfException.badRequest("invalid_attachment_name", "attachmentName and newName are required.");
        }
        String cleanNewName = TempWorkspaceService.sanitizeFilename(newName, "attachment");
        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            Map<String, PDComplexFileSpecification> map = new LinkedHashMap<>(getEmbeddedFiles(doc));
            if (!map.containsKey(attachmentName)) {
                throw PdfException.badRequest("attachment_not_found", "Attachment not found: " + attachmentName);
            }
            if (!attachmentName.equals(cleanNewName) && map.containsKey(cleanNewName)) {
                throw PdfException.badRequest("attachment_already_exists",
                        "An attachment named '" + cleanNewName + "' already exists.");
            }
            PDComplexFileSpecification spec = map.remove(attachmentName);
            spec.setFile(cleanNewName);
            spec.setFileUnicode(cleanNewName);
            map.put(cleanNewName, spec);
            saveEmbeddedFiles(doc, map);
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("rename_attachment_failed", "Failed to rename attachment.", ex);
        }
    }

    public byte[] deleteAttachment(MultipartFile file, String attachmentName) {
        if (attachmentName == null || attachmentName.isBlank()) {
            throw PdfException.badRequest("invalid_attachment_name", "attachmentName is required.");
        }
        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            Map<String, PDComplexFileSpecification> map = new LinkedHashMap<>(getEmbeddedFiles(doc));
            if (map.remove(attachmentName) == null) {
                throw PdfException.badRequest("attachment_not_found", "Attachment not found: " + attachmentName);
            }
            saveEmbeddedFiles(doc, map);
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("delete_attachment_failed", "Failed to delete attachment.", ex);
        }
    }

    public byte[] extractAttachments(MultipartFile file) {
        try (PDDocument doc = loader.open(file)) {
            Map<String, PDComplexFileSpecification> map = getEmbeddedFiles(doc);
            if (map.isEmpty()) {
                throw PdfException.unprocessable("no_attachments_found", "PDF contains no attachments.");
            }
            List<ZipEntryData> entries = new ArrayList<>(map.size());
            for (var entry : map.entrySet()) {
                PDEmbeddedFile ef = entry.getValue().getEmbeddedFile();
                if (ef != null) {
                    entries.add(new ZipEntryData(entry.getKey(), ef.toByteArray()));
                }
            }
            return zipService.zipAttachments(entries);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("extract_attachments_failed", "Failed to extract attachments.", ex);
        }
    }

    public ExtractedAttachment extractSingleAttachment(MultipartFile file, String attachmentName) {
        if (attachmentName == null || attachmentName.isBlank()) {
            throw PdfException.badRequest("invalid_attachment_name", "attachmentName is required.");
        }
        try (PDDocument doc = loader.open(file)) {
            Map<String, PDComplexFileSpecification> map = getEmbeddedFiles(doc);
            PDComplexFileSpecification spec = map.get(attachmentName);
            if (spec == null || spec.getEmbeddedFile() == null) {
                throw PdfException.badRequest("attachment_not_found", "Attachment not found: " + attachmentName);
            }
            PDEmbeddedFile ef = spec.getEmbeddedFile();
            byte[] bytes = ef.toByteArray();
            MediaType mediaType = parseMediaType(ef.getSubtype());
            return new ExtractedAttachment(attachmentName, mediaType, bytes);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("extract_single_attachment_failed", "Failed to extract attachment.", ex);
        }
    }

    public byte[] applyBatchAttachmentOperations(
            MultipartFile file,
            String opsJson,
            List<MultipartFile> attachments) {
        BatchAttachmentOps ops = parseBatchOps(opsJson);
        if (attachments != null && !attachments.isEmpty()) {
            validator.validateBatchSize(attachments);
        }
        try (PDDocument doc = loader.open(file)) {
            loader.checkPermissions(doc, true, true);
            Map<String, PDComplexFileSpecification> map = new LinkedHashMap<>(getEmbeddedFiles(doc));

            if (ops != null && ops.deletions() != null) {
                for (String name : ops.deletions()) {
                    if (name != null) {
                        map.remove(name);
                    }
                }
            }
            if (ops != null && ops.renames() != null) {
                for (AttachmentRenameOp rename : ops.renames()) {
                    if (rename == null || rename.oldName() == null || rename.newName() == null || rename.newName().isBlank()) {
                        continue;
                    }
                    if (!map.containsKey(rename.oldName())) {
                        continue;
                    }
                    String safeNew = TempWorkspaceService.sanitizeFilename(rename.newName(), "attachment");
                    if (!rename.oldName().equals(safeNew) && map.containsKey(safeNew)) {
                        throw PdfException.badRequest("attachment_already_exists",
                                "Cannot rename '" + rename.oldName() + "' to '" + safeNew + "': target name already exists.");
                    }
                    PDComplexFileSpecification spec = map.remove(rename.oldName());
                    spec.setFile(safeNew);
                    spec.setFileUnicode(safeNew);
                    map.put(safeNew, spec);
                }
            }
            if (attachments != null) {
                for (MultipartFile att : attachments) {
                    if (att != null && !att.isEmpty()) {
                        addAttachmentEntry(doc, map, att);
                    }
                }
            }
            saveEmbeddedFiles(doc, map);
            return loader.saveToBytes(doc);
        } catch (PdfException ex) {
            throw ex;
        } catch (IOException ex) {
            throw PdfException.internal("batch_attachments_failed", "Failed to batch process attachments.", ex);
        }
    }

    private void addAttachmentEntry(
            PDDocument doc, Map<String, PDComplexFileSpecification> map, MultipartFile att) throws IOException {
        String filename = TempWorkspaceService.sanitizeFilename(att.getOriginalFilename(), "attachment.bin");
        byte[] bytes = att.getBytes();
        PDEmbeddedFile ef = new PDEmbeddedFile(doc, new ByteArrayInputStream(bytes));
        ef.setSize(bytes.length);
        ef.setSubtype(att.getContentType() != null ? att.getContentType() : MediaType.APPLICATION_OCTET_STREAM_VALUE);
        Calendar now = GregorianCalendar.from(Instant.now().atZone(java.time.ZoneOffset.UTC));
        ef.setCreationDate(now);
        ef.setModDate(now);

        PDComplexFileSpecification spec = new PDComplexFileSpecification();
        spec.setFile(filename);
        spec.setFileUnicode(filename);
        spec.setEmbeddedFile(ef);
        map.put(filename, spec);
    }

    private static Map<String, PDComplexFileSpecification> getEmbeddedFiles(PDDocument doc) throws IOException {
        PDDocumentNameDictionary names = new PDDocumentNameDictionary(doc.getDocumentCatalog());
        PDEmbeddedFilesNameTreeNode efTree = names.getEmbeddedFiles();
        if (efTree == null) {
            return Map.of();
        }
        Map<String, PDComplexFileSpecification> collected = new LinkedHashMap<>();
        collectTreeNames(efTree, collected);
        return collected;
    }

    private static void collectTreeNames(
            PDNameTreeNode<PDComplexFileSpecification> node, Map<String, PDComplexFileSpecification> out)
            throws IOException {
        Map<String, PDComplexFileSpecification> names = node.getNames();
        if (names != null) {
            out.putAll(names);
        }
        if (node.getKids() != null) {
            for (var kid : node.getKids()) {
                collectTreeNames(kid, out);
            }
        }
    }

    private static void saveEmbeddedFiles(PDDocument doc, Map<String, PDComplexFileSpecification> map) {
        PDDocumentNameDictionary names = new PDDocumentNameDictionary(doc.getDocumentCatalog());
        PDEmbeddedFilesNameTreeNode efTree = new PDEmbeddedFilesNameTreeNode();
        efTree.setNames(map);
        names.setEmbeddedFiles(efTree);
        doc.getDocumentCatalog().setNames(names);
    }

    private BatchAttachmentOps parseBatchOps(String opsJson) {
        if (opsJson == null || opsJson.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(opsJson, BatchAttachmentOps.class);
        } catch (IOException ex) {
            throw PdfException.badRequest("invalid_ops_json", "Invalid opsJson payload.");
        }
    }

    private static MediaType parseMediaType(String raw) {
        if (raw == null || raw.isBlank()) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
        try {
            return MediaType.parseMediaType(raw);
        } catch (Exception ex) {
            return MediaType.APPLICATION_OCTET_STREAM;
        }
    }

    public record ExtractedAttachment(String filename, MediaType mediaType, byte[] bytes) {}
}
