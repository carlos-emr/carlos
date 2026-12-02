/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Local text extraction only. No browser, external resources, scripts, OCR, or model calls. */
final class ClinicalSummaryTextExtractor {
    record Extract(String text, boolean complete, String reason) { }
    private record Cached(Extract extract, long created, int bytes) { }
    private static final int MAX_FILE_BYTES = 20 * 1024 * 1024;
    private static final int CACHE_BYTES = 8 * 1024 * 1024;
    private static final Map<String, Cached> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static int cachedBytes;

    // FindSecBugs PATH_TRAVERSAL_IN: the stored filename must be one path component, and the resolved file must stay
    // inside DOCUMENT_DIR (canonical-path containment), as for outbound email attachments.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "persisted eDoc filename validated as one path component; real-path containment within DOCUMENT_DIR")
    static Extract document(String filename, String contentType) throws IOException {
        return document(filename, contentType, ExtractionBudget.unlimited());
    }

    /**
     * What one chart overview may spend on reading stored documents (#3630 review F2). The display path used to read
     * every active document of the chart on every view: no count, byte or time limit. A document refused here is
     * listed as "not extracted" with the reason, so the extract says what it left out.
     */
    static final class ExtractionBudget {
        static final int DISPLAY_DOCUMENTS = 40;
        static final long DISPLAY_BYTES = 64L * 1024 * 1024;
        static final Duration DISPLAY_TIME = Duration.ofSeconds(20);
        private final int maxDocuments;
        private final long maxBytes;
        private final long deadlineNanos;
        private int documents;
        private long bytes;

        ExtractionBudget(int maxDocuments, long maxBytes, Duration time) {
            this.maxDocuments = maxDocuments;
            this.maxBytes = maxBytes;
            this.deadlineNanos = System.nanoTime() + time.toNanos();
        }

        static ExtractionBudget display() { return new ExtractionBudget(DISPLAY_DOCUMENTS, DISPLAY_BYTES, DISPLAY_TIME); }

        static ExtractionBudget unlimited() { return new ExtractionBudget(Integer.MAX_VALUE, Long.MAX_VALUE, Duration.ofDays(1)); }

        /** Reserves one document of this size; false (and nothing reserved) when a limit would be passed. */
        synchronized boolean tryStart(long size) {
            if (documents >= maxDocuments || bytes + size > maxBytes || !timeLeft()) return false;
            documents++;
            bytes += size;
            return true;
        }

        boolean timeLeft() { return System.nanoTime() - deadlineNanos < 0; }

        /** False only for {@link #unlimited()}: the display-path page cap does not apply to the other callers. */
        boolean limited() { return maxDocuments != Integer.MAX_VALUE; }
    }

    /** Largest stored file the chart overview reads; the generation path never reads documents at all. */
    private static final int MAX_DISPLAY_FILE_BYTES = 8 * 1024 * 1024;
    /** Most PDF pages one overview extracts from one document. */
    private static final int MAX_DISPLAY_PDF_PAGES = 150;
    static final String LIMIT_REASON = "The overview's document reading limit was reached; open the original.";

    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "persisted eDoc filename validated as one path component; real-path containment within DOCUMENT_DIR")
    static Extract document(String filename, String contentType, ExtractionBudget budget) throws IOException {
        File directory = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
        String safeName = PathValidationUtils.validatePathComponent(filename, "stored document filename");
        File file = PathValidationUtils.validateExistingPath(new File(directory, safeName), directory);
        String type = mediaType(contentType);
        long size = file.length();
        // A repeat view of an unchanged file costs a stat, not a read: the key is the file's size and modification
        // time, so a replaced file never matches an old entry. Nothing here is written to disk or logged.
        String key = "file:" + type + ":" + size + ":" + file.lastModified() + ":" + file.getPath();
        Extract cached = cachedExtract(key);
        if (cached != null) return cached;
        if (size > MAX_DISPLAY_FILE_BYTES) return new Extract("", false, "File exceeds the overview's size limit; open the original.");
        if (!budget.tryStart(size)) return new Extract("", false, LIMIT_REASON);
        try (var input = Files.newInputStream(file.toPath())) {
            byte[] bytes = input.readNBytes(MAX_DISPLAY_FILE_BYTES + 1);
            if (bytes.length > MAX_DISPLAY_FILE_BYTES) return new Extract("", false, "File exceeds the overview's size limit; open the original.");
            Extract extract = read(bytes, type, budget);
            // A result cut short by the time limit is not the document's text: never remember it.
            if (!LIMIT_REASON.equals(extract.reason())) rememberExtract(key, extract);
            return extract;
        }
    }

    private static String mediaType(String contentType) {
        return contentType == null ? "" : contentType.toLowerCase(Locale.ROOT).split(";", 2)[0].strip();
    }

    private static Extract cachedExtract(String key) {
        synchronized (CACHE) {
            Cached cached = CACHE.get(key);
            if (cached != null && System.nanoTime() - cached.created() < Duration.ofMinutes(15).toNanos()) return cached.extract();
        }
        return null;
    }

    private static void rememberExtract(String key, Extract extract) {
        int size = 2 * (extract.text().length() + extract.reason().length());
        if (size > CACHE_BYTES) return;
        synchronized (CACHE) {
            Cached previous = CACHE.put(key, new Cached(extract, System.nanoTime(), size));
            if (previous != null) cachedBytes -= previous.bytes();
            cachedBytes += size;
            var oldest = CACHE.values().iterator();
            while ((CACHE.size() > 64 || cachedBytes > CACHE_BYTES) && oldest.hasNext()) {
                cachedBytes -= oldest.next().bytes();
                oldest.remove();
            }
        }
    }

    static Extract bytes(byte[] bytes, String contentType) throws IOException {
        if (bytes.length > MAX_FILE_BYTES) return new Extract("", false, "File exceeds the text reader's memory limit; open the original.");
        String type = mediaType(contentType);
        String key;
        try {
            key = type + ":" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
        synchronized (CACHE) {
            Cached cached = CACHE.get(key);
            if (cached != null && System.nanoTime() - cached.created() < Duration.ofMinutes(15).toNanos()) return cached.extract();
        }
        Extract extract = read(bytes, type, ExtractionBudget.unlimited());
        int size = 2 * (extract.text().length() + extract.reason().length());
        if (size <= CACHE_BYTES) {
            synchronized (CACHE) {
                Cached previous = CACHE.put(key, new Cached(extract, System.nanoTime(), size));
                if (previous != null) cachedBytes -= previous.bytes();
                cachedBytes += size;
                var oldest = CACHE.values().iterator();
                while ((CACHE.size() > 64 || cachedBytes > CACHE_BYTES) && oldest.hasNext()) {
                    cachedBytes -= oldest.next().bytes();
                    oldest.remove();
                }
            }
        }
        return extract;
    }

    private static Extract read(byte[] bytes, String type, ExtractionBudget budget) throws IOException {
        if ("application/pdf".equals(type)) {
            try (PDDocument pdf = Loader.loadPDF(bytes)) {
                if (!pdf.getCurrentAccessPermission().canExtractContent()) {
                    return new Extract("", false, "PDF does not permit text extraction.");
                }
                // The page count is read from the page tree, before any page is rendered to text.
                if (budget.limited() && pdf.getNumberOfPages() > MAX_DISPLAY_PDF_PAGES) {
                    return new Extract("", false, "PDF has more pages than the overview reads; open the original.");
                }
                PDFTextStripper stripper = new PDFTextStripper();
                StringBuilder text = new StringBuilder();
                boolean emptyPage = false;
                boolean readablePage = false;
                for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                    // Checked between pages, so a long document stops at the limit with nothing partial shown.
                    if (!budget.timeLeft()) return new Extract("", false, LIMIT_REASON);
                    stripper.setStartPage(page);
                    stripper.setEndPage(page);
                    String body = stripper.getText(pdf);
                    emptyPage |= body.isBlank();
                    readablePage |= !body.isBlank();
                    text.append("\nPage ").append(page).append(":\n").append(body);
                    if (text.length() > MAX_FILE_BYTES) return new Extract("", false, "Extracted text exceeds the reader's memory limit; open the original.");
                }
                return new Extract(readablePage ? text.toString() : "", false, emptyPage
                        ? "One or more pages have no readable text. Images, handwriting and visual layout require review of the original."
                        : "PDF text was extracted from every page. Images, handwriting and visual layout require review of the original.");
            }
        }
        if ("text/plain".equals(type) || "text/html".equals(type)) {
            String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            return "text/html".equals(type) ? html(text) : new Extract(text, true, "Complete stored plain text.");
        }
        return new Extract("", false, "This format has no supported text reader; open the original. Scans require OCR or manual review.");
    }

    // FindSecBugs IMPROPER_UNICODE: lower-cases an HTML input type to drop hidden, password and button fields from
    // the extracted text; an internal markup value, not a security or authorization decision
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an HTML input type (internal markup value); not a security or authorization decision")
    static Extract html(String html) {
        if (html == null || html.isBlank()) return new Extract("", false, "No stored form content.");
        var document = Jsoup.parse(html);
        document.select("script,style,template,iframe,object,embed").remove();
        for (Element field : document.select("input,textarea,select")) {
            String type = field.attr("type").toLowerCase(Locale.ROOT);
            if ("hidden".equals(type) || "password".equals(type) || "submit".equals(type) || "button".equals(type)) {
                field.remove();
                continue;
            }
            String name = field.attr("name").isBlank() ? field.id() : field.attr("name");
            String value;
            if ("checkbox".equals(type) || "radio".equals(type)) {
                value = (field.hasAttr("checked") ? "checked" : "unchecked") + "; stored value: " + field.val();
            } else if ("select".equals(field.tagName())) {
                value = field.select("option[selected]").text();
                if (value.isBlank()) value = "No explicit stored selection";
            } else {
                value = field.val();
            }
            field.replaceWith(new Element("p").text("Recorded field " + name + ": " + value));
        }
        return new Extract(document.body().wholeText().strip(), false,
                "Stored text and field values only. Scripts, hidden fields, images and calculated or externally loaded content were not evaluated; review the original form.");
    }
}
