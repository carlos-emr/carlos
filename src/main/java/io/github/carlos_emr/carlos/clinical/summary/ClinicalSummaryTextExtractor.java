/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.cos.COSStream;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

/** Local text extraction only. No browser, external resources, scripts, OCR, or model calls. */
public final class ClinicalSummaryTextExtractor {
    public record Extract(String text, boolean complete, String reason) { }
    record CapturedDocument(Extract extract, String originalSha256) { }
    private record Cached(Extract extract, long created, int bytes) { }
    private static final int MAX_FILE_BYTES = 20 * 1024 * 1024;
    /** The reason shown when no page of a PDF has text: a scan or fax. Public so a test can name it. */
    static final String NO_TEXT_LAYER = "This PDF has no text (a scanned or image-only document), so it cannot be summarised. "
            + "Open the original; reading a scan needs OCR or manual review.";
    private static final int CACHE_BYTES = 8 * 1024 * 1024;
    private static final Map<String, Cached> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static int cachedBytes;

    // FindSecBugs PATH_TRAVERSAL_IN: the stored filename must be one path component, and the resolved file must stay
    // inside DOCUMENT_DIR (canonical-path containment), as for outbound email attachments.
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "persisted eDoc filename validated as one path component; real-path containment within DOCUMENT_DIR")
    public static Extract document(String filename, String contentType) throws IOException {
        // One stored document is read under the display limits too (file size, pages, decoded size, the raw-byte scan,
        // time): the single-document route is a production caller, and an unbounded read of a hostile PDF is the
        // heap exhaustion the budgeted path exists to prevent.
        return document(filename, contentType, ExtractionBudget.display());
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

        /** A count and time budget for parsing stored records (hospital reports, laboratory messages): no byte limit. */
        static ExtractionBudget forRecords(int maxRecords) {
            return new ExtractionBudget(maxRecords, Long.MAX_VALUE / 2, DISPLAY_TIME);
        }

        /**
         * One document already in memory (the reviewed summary's exact-bytes capture): the same raw pre-scan, page and
         * decoded-size limits and time as the single-document route. There is deliberately no unlimited budget: a stored
         * PDF whose page tree sits in an object stream that decodes to gigabytes runs PDFBox out of heap while it only
         * opens the file, so every reader of a stored document is bounded before PDFBox sees it.
         */
        static ExtractionBudget singleDocument() { return new ExtractionBudget(1, MAX_FILE_BYTES, DISPLAY_TIME); }

        /** Reserves one document of this size; false (and nothing reserved) when a limit would be passed. */
        synchronized boolean tryStart(long size) {
            if (documents >= maxDocuments || bytes + size > maxBytes || !timeLeft()) return false;
            documents++;
            bytes += size;
            return true;
        }

        boolean timeLeft() { return System.nanoTime() - deadlineNanos < 0; }
    }

    /** Largest stored file the chart overview reads; the generation path never reads documents at all. */
    private static final int MAX_DISPLAY_FILE_BYTES = 8 * 1024 * 1024;
    /** Most PDF pages one overview extracts from one document. */
    private static final int MAX_DISPLAY_PDF_PAGES = 150;
    // Shown on both the chart overview and the document summary screens, so the refusals name
    // the AI rather than either screen (pilot wording review, decision 11).
    static final String LIMIT_REASON = "The AI's document reading limit was reached; open the original.";
    /** Most decoded stream data one PDF may hold at once while the overview reads it. */
    private static final long MAX_DISPLAY_DECODED_BYTES = 16L * 1024 * 1024;
    static final String DECODED_LIMIT_REASON = "This PDF's content is too large for the AI to read; open the original.";

    /**
     * Whether every stream of a loaded PDF would decode to at most {@code limit} bytes in all, before any of them is
     * decoded for text (#3630 F2). PDFBox 3.0.8 offers no cap on decoded stream size (its stream cache is not the
     * path a decode takes; a test with a 96 MiB bomb showed it), so the deflate streams are inflated here into a
     * counter, stopping as soon as the total passes the limit. A stream whose filters this check cannot bound
     * (LZW, run-length, ASCII85 or ASCIIHex, which can expand or hide a deflate stream) makes the document refused
     * for the overview; the original stays one click away. Image codecs (DCT, JPX, CCITT, JBIG2) are bounded by
     * their dimensions and are counted by their stored length.
     *
     * <p>This is the second layer. The first, {@link PdfDecodedSizeCheck#rawStreamsWithinLimit}, reads the raw bytes
     * before PDFBox opens the file, because PDFBox decodes object and cross-reference streams while opening it.
     */
    private static boolean withinDecodedLimit(PDDocument pdf, long limit) {
        try {
            COSDocument document = pdf.getDocument();
            long total = 0;
            for (COSObjectKey key : new ArrayList<>(document.getXrefTable().keySet())) {
                if (!(document.getObjectFromPool(key).getObject() instanceof COSStream stream)) continue;
                long decoded = decodedSize(stream, limit - total);
                if (decoded < 0) return false;
                total += decoded;
            }
            return true;
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    /** The decoded size of one loaded stream if it is at most {@code room}; -1 when it is larger or cannot be bounded. */
    private static long decodedSize(COSStream stream, long room) {
        return PdfDecodedSizeCheck.decodedSize(filterNames(stream.getFilters()), stream.getLength(), stream::createRawInputStream, room);
    }

    private static List<String> filterNames(COSBase filters) {
        if (filters == null) return List.of();
        if (filters instanceof COSName name) return List.of(name.getName());
        if (filters instanceof COSArray array) {
            List<String> names = new ArrayList<>();
            for (int i = 0; i < array.size(); i++) {
                if (!(array.getObject(i) instanceof COSName name)) return null;
                names.add(name.getName());
            }
            return names;
        }
        return null;
    }

    static Extract document(String filename, String contentType, ExtractionBudget budget) throws IOException {
        return readDocument(filename, contentType, budget, false).extract();
    }

    /** Chart review only: hash the same bounded byte array used for text, bypassing the file-stat cache. */
    static CapturedDocument captureDocument(String filename, String contentType) throws IOException {
        return readDocument(filename, contentType, ExtractionBudget.display(), true);
    }

    /** Capture the authorized canonical path while its mutation lease is still held. */
    static CapturedDocument captureLockedDocument(IncomingDocumentMutationLock.Lease source, String contentType) throws IOException {
        return readDocument(source.source(), contentType, ExtractionBudget.display(), true);
    }

    static File documentDirectory() {
        return PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
    }

    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "stored filename is one validated component and is contained by the authorized document directory")
    static File resolveStoredDocument(File directory, String filename) {
        String safeName = PathValidationUtils.validatePathComponent(filename, "stored document filename");
        return PathValidationUtils.validateExistingPath(new File(directory, safeName), directory);
    }

    private static CapturedDocument readDocument(String filename, String contentType, ExtractionBudget budget,
            boolean verifyOriginal) throws IOException {
        return readDocument(resolveStoredDocument(documentDirectory(), filename), contentType, budget, verifyOriginal);
    }

    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "source is a validated document child or the canonical path covered by the document mutation lease")
    private static CapturedDocument readDocument(File file, String contentType, ExtractionBudget budget,
            boolean verifyOriginal) throws IOException {
        String type = mediaType(contentType);
        long size = file.length();
        String key = null;
        if (!verifyOriginal) {
            // The ordinary display path can reuse text by file stat; chart review must read the original bytes.
            key = "file:" + type + ":" + size + ":" + file.lastModified() + ":" + file.getPath();
            Extract cached = cachedExtract(key);
            if (cached != null) return new CapturedDocument(cached, null);
        }
        if (size > MAX_DISPLAY_FILE_BYTES) return oversizedDocument();
        if (!budget.tryStart(size)) return new CapturedDocument(new Extract("", false, LIMIT_REASON), null);
        try (var input = Files.newInputStream(file.toPath())) {
            byte[] bytes = input.readNBytes(MAX_DISPLAY_FILE_BYTES + 1);
            try {
                if (bytes.length > MAX_DISPLAY_FILE_BYTES) return oversizedDocument();
                String originalSha256 = null;
                if (verifyOriginal) {
                    originalSha256 = sha256(bytes);
                    key = type + ":" + originalSha256;
                    Extract cached = cachedExtract(key);
                    if (cached != null) return new CapturedDocument(cached, originalSha256);
                }
                Extract extract = read(bytes, type, budget);
                // A result cut short by the time limit is not the document's text: never remember it.
                if (!LIMIT_REASON.equals(extract.reason())) rememberExtract(key, extract);
                return new CapturedDocument(extract, originalSha256);
            } finally {
                Arrays.fill(bytes, (byte) 0);
            }
        }
    }

    private static CapturedDocument oversizedDocument() {
        return new CapturedDocument(new Extract("", false, "This file is too large for the AI to read; open the original."), null);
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
        String key = type + ":" + sha256(bytes);
        synchronized (CACHE) {
            Cached cached = CACHE.get(key);
            if (cached != null && System.nanoTime() - cached.created() < Duration.ofMinutes(15).toNanos()) return cached.extract();
        }
        Extract extract = read(bytes, type, ExtractionBudget.singleDocument());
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

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 unavailable", impossible);
        }
    }

    /** Most page numbers named in the disclosure; beyond it the rest are counted ("and 4 more"), so the sentence stays short. */
    private static final int MAX_NAMED_PAGES = 10;

    /**
     * What the clinician is told about a PDF's text: which pages had none, so a scanned page is never silently absent from a
     * summary ("Pages 3 and 7 had no readable text ... and are not in this summary"). Page numbers only, never document text.
     */
    static String pdfReason(List<Integer> emptyPages, boolean readablePage) {
        String visual = "Images, handwriting and visual layout require review of the original.";
        if (emptyPages.isEmpty()) return "PDF text was extracted from every page. " + visual;
        if (!readablePage) return "No page of this PDF had readable text (a scan, for example), so nothing was read. Open the original.";
        boolean one = emptyPages.size() == 1;
        return (one ? "Page " : "Pages ") + pageList(emptyPages) + " had no readable text (a scan, for example) and " + (one ? "is" : "are") + " not in this summary. " + visual;
    }

    /** {@code 3}, {@code 3 and 7}, {@code 2, 4 and 6}; past {@value #MAX_NAMED_PAGES} pages the first ten and "and N more". */
    private static String pageList(List<Integer> pages) {
        if (pages.size() > MAX_NAMED_PAGES) {
            return String.join(", ", pages.subList(0, MAX_NAMED_PAGES).stream().map(String::valueOf).toList())
                    + " and " + (pages.size() - MAX_NAMED_PAGES) + " more";
        }
        if (pages.size() == 1) return String.valueOf(pages.get(0));
        List<String> names = pages.stream().map(String::valueOf).toList();
        return String.join(", ", names.subList(0, names.size() - 1)) + " and " + names.get(names.size() - 1);
    }

    private static Extract read(byte[] bytes, String type, ExtractionBudget budget) throws IOException {
        if ("application/pdf".equals(type)) {
            // PDFBox can be made to decode a stream while it only opens the file (an object stream holding the page
            // tree), so the raw bytes are checked first: a 1.5 MB file that decodes to 1.5 GiB must never reach it.
            if (!PdfDecodedSizeCheck.rawStreamsWithinLimit(bytes, MAX_DISPLAY_DECODED_BYTES)) {
                return new Extract("", false, DECODED_LIMIT_REASON);
            }
            try (PDDocument pdf = Loader.loadPDF(bytes)) {
                if (!pdf.getCurrentAccessPermission().canExtractContent()) {
                    return new Extract("", false, "PDF does not permit text extraction.");
                }
                // The page count is read from the page tree, before any page is rendered to text.
                if (pdf.getNumberOfPages() > MAX_DISPLAY_PDF_PAGES) {
                    return new Extract("", false, "This PDF has more pages than the AI reads; open the original.");
                }
                // No stream is decoded for text until the whole document is known to stay within the decoded limit.
                if (!withinDecodedLimit(pdf, MAX_DISPLAY_DECODED_BYTES)) {
                    return new Extract("", false, DECODED_LIMIT_REASON);
                }
                StringBuilder text = new StringBuilder();
                List<Integer> emptyPages = new ArrayList<>();
                boolean readablePage = false;
                for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                    // Checked between pages, so a long document stops at the limit with nothing partial shown.
                    if (!budget.timeLeft()) return new Extract("", false, LIMIT_REASON);
                    // A two-column page is read column by column; every other page is exactly PDFBox's own text.
                    String body = PdfPageTextComposer.pageText(pdf, page);
                    if (body.isBlank()) emptyPages.add(page);
                    readablePage |= !body.isBlank();
                    text.append("\nPage ").append(page).append(":\n").append(body);
                    if (text.length() > MAX_FILE_BYTES) return new Extract("", false, "Extracted text exceeds the reader's memory limit; open the original.");
                }
                // No page has any text: a scanned or image-only document (a faxed letter). Say that plainly; the
                // empty text means no summary is attempted, and OCR is outside what this route does.
                if (!readablePage && pdf.getNumberOfPages() > 0) {
                    return new Extract("", false, NO_TEXT_LAYER);
                }
                // Some pages have text: the disclosure names the ones that have none.
                return new Extract(readablePage ? text.toString() : "", false, pdfReason(emptyPages, readablePage));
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
