package com.hoamzdev.pdf_tools.pdf.support;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.hoamzdev.pdf_tools.common.exception.PdfException;
import org.springframework.stereotype.Component;

@Component
public class PageSelectionParser {

    /**
     * Parses 1-based page selections (e.g. "1,3-5,2", "all", "odd", "even", "5-1"),
     * preserving caller order and duplicates.
     */
    public List<Integer> parseSelection(String selection, int totalPages) {
        if (totalPages <= 0) {
            throw PdfException.badRequest("empty_pdf", "Document has no pages.");
        }
        if (selection == null || selection.isBlank() || "all".equalsIgnoreCase(selection.trim())) {
            return allPages(totalPages);
        }
        List<Integer> pages = new ArrayList<>();
        String[] tokens = selection.split(",");
        for (String rawToken : tokens) {
            String token = rawToken.trim();
            if (token.isEmpty()) {
                continue;
            }
            String lower = token.toLowerCase(Locale.ROOT);
            switch (lower) {
                case "all" -> pages.addAll(allPages(totalPages));
                case "odd" -> {
                    for (int p = 1; p <= totalPages; p += 2) {
                        pages.add(p);
                    }
                }
                case "even" -> {
                    for (int p = 2; p <= totalPages; p += 2) {
                        pages.add(p);
                    }
                }
                case "first" -> pages.add(1);
                case "last" -> pages.add(totalPages);
                default -> parseRangeOrNumber(token, totalPages, pages);
            }
        }
        if (pages.isEmpty()) {
            throw PdfException.badRequest("invalid_page_selection", "Page selection did not match any pages.");
        }
        return pages;
    }

    public void validatePageNumbers(List<Integer> pages, int totalPages) {
        if (pages == null || pages.isEmpty()) {
            throw PdfException.badRequest("invalid_page_selection", "Page selection must not be empty.");
        }
        for (Integer page : pages) {
            if (page == null || page < 1 || page > totalPages) {
                throw PdfException.badRequest("invalid_page_selection",
                        "Page number " + page + " is out of range 1.." + totalPages + ".");
            }
        }
    }

    public List<Integer> resolveRearrangement(String customMode, String pageNumbers, int totalPages) {
        if (totalPages <= 0) {
            throw PdfException.badRequest("empty_pdf", "Document has no pages.");
        }
        String mode = (customMode == null || customMode.isBlank())
                ? "CUSTOM"
                : customMode.trim().toUpperCase(Locale.ROOT);

        return switch (mode) {
            case "CUSTOM" -> parseSelection(pageNumbers, totalPages);
            case "REVERSE_ORDER" -> {
                List<Integer> list = new ArrayList<>(totalPages);
                for (int p = totalPages; p >= 1; p--) {
                    list.add(p);
                }
                yield list;
            }
            case "DUPLEX_SORT" -> {
                int half = (totalPages + 1) / 2;
                List<Integer> list = new ArrayList<>(totalPages);
                for (int i = 0; i < half; i++) {
                    list.add(i + 1);
                    int back = totalPages - i;
                    if (back > half) {
                        list.add(back);
                    }
                }
                yield list;
            }
            case "BOOKLET_SORT" -> {
                int padded = ((totalPages + 3) / 4) * 4;
                List<Integer> list = new ArrayList<>(padded);
                int left = 1;
                int right = padded;
                while (left < right) {
                    addIfInRange(list, right--, totalPages);
                    addIfInRange(list, left++, totalPages);
                    addIfInRange(list, left++, totalPages);
                    addIfInRange(list, right--, totalPages);
                }
                yield list;
            }
            case "SIDE_STITCH_BOOKLET_SORT" -> {
                int padded = ((totalPages + 3) / 4) * 4;
                List<Integer> list = new ArrayList<>(padded);
                for (int base = 1; base <= padded; base += 4) {
                    addIfInRange(list, base + 3, totalPages);
                    addIfInRange(list, base, totalPages);
                    addIfInRange(list, base + 1, totalPages);
                    addIfInRange(list, base + 2, totalPages);
                }
                yield list;
            }
            case "ODD_EVEN_SPLIT" -> {
                List<Integer> list = new ArrayList<>(totalPages);
                for (int p = 1; p <= totalPages; p += 2) {
                    list.add(p);
                }
                for (int p = 2; p <= totalPages; p += 2) {
                    list.add(p);
                }
                yield list;
            }
            case "ODD_EVEN_MERGE" -> {
                int half = (totalPages + 1) / 2;
                List<Integer> list = new ArrayList<>(totalPages);
                for (int i = 0; i < half; i++) {
                    list.add(i + 1);
                    int second = half + 1 + i;
                    if (second <= totalPages) {
                        list.add(second);
                    }
                }
                yield list;
            }
            case "REMOVE_FIRST" -> {
                if (totalPages <= 1) {
                    throw PdfException.badRequest("invalid_page_selection", "Cannot remove the only page.");
                }
                yield range(2, totalPages);
            }
            case "REMOVE_LAST" -> {
                if (totalPages <= 1) {
                    throw PdfException.badRequest("invalid_page_selection", "Cannot remove the only page.");
                }
                yield range(1, totalPages - 1);
            }
            case "REMOVE_FIRST_AND_LAST" -> {
                if (totalPages <= 2) {
                    throw PdfException.badRequest("invalid_page_selection",
                            "Document must have at least 3 pages to remove first and last.");
                }
                yield range(2, totalPages - 1);
            }
            case "DUPLICATE" -> {
                if (pageNumbers == null || pageNumbers.isBlank()) {
                    List<Integer> list = new ArrayList<>(totalPages * 2);
                    for (int p = 1; p <= totalPages; p++) {
                        list.add(p);
                        list.add(p);
                    }
                    yield list;
                }
                yield parseSelection(pageNumbers, totalPages);
            }
            default -> throw PdfException.badRequest("invalid_rearrange_mode",
                    "Unsupported rearrange mode: " + customMode);
        };
    }

    private static void parseRangeOrNumber(String token, int totalPages, List<Integer> out) {
        int dash = token.indexOf('-');
        if (dash < 0) {
            int page = parsePositiveInt(token);
            if (page < 1 || page > totalPages) {
                throw PdfException.badRequest("invalid_page_selection",
                        "Page number " + page + " is out of range 1.." + totalPages + ".");
            }
            out.add(page);
            return;
        }
        String leftPart = token.substring(0, dash).trim();
        String rightPart = token.substring(dash + 1).trim();
        if (leftPart.isEmpty() && rightPart.isEmpty()) {
            throw PdfException.badRequest("invalid_page_selection", "Invalid page range: " + token);
        }
        int start = leftPart.isEmpty() ? 1 : parsePositiveInt(leftPart);
        int end = rightPart.isEmpty() ? totalPages : parsePositiveInt(rightPart);
        if (start < 1 || start > totalPages || end < 1 || end > totalPages) {
            throw PdfException.badRequest("invalid_page_selection",
                    "Page range " + token + " is out of range 1.." + totalPages + ".");
        }
        if (start <= end) {
            for (int p = start; p <= end; p++) {
                out.add(p);
            }
        } else {
            for (int p = start; p >= end; p--) {
                out.add(p);
            }
        }
    }

    private static int parsePositiveInt(String text) {
        try {
            int value = Integer.parseInt(text);
            if (value <= 0) {
                throw PdfException.badRequest("invalid_page_selection", "Page number must be >= 1: " + text);
            }
            return value;
        } catch (NumberFormatException ex) {
            throw PdfException.badRequest("invalid_page_selection", "Invalid page number: " + text);
        }
    }

    private static List<Integer> allPages(int totalPages) {
        return range(1, totalPages);
    }

    private static List<Integer> range(int start, int end) {
        List<Integer> list = new ArrayList<>(Math.max(0, end - start + 1));
        for (int p = start; p <= end; p++) {
            list.add(p);
        }
        return list;
    }

    private static void addIfInRange(List<Integer> list, int page, int totalPages) {
        if (page >= 1 && page <= totalPages) {
            list.add(page);
        }
    }
}
