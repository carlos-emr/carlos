/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSBase;
import org.apache.pdfbox.cos.COSDictionary;
import org.apache.pdfbox.cos.COSDocument;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.cos.COSObject;
import org.apache.pdfbox.cos.COSObjectKey;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * The content checks on one file a patient sent through myCarlos (issue #282; the contract's "types by
 * content" and "active content" steps), run on the quarantined copy before the virus scan.
 *
 * <p>The type is read from the file's own bytes, never from its name or the sender's word: it must be
 * one the clinic allows (its {@code media_types} capability) and the one the sender declared, or the
 * file is {@value #TYPE_NOT_ALLOWED}. A PDF must also open as a PDF, without a password, and hold no
 * script, launch, form-submission, import, rich-media or embedded-file content, or it is
 * {@value #ACTIVE_CONTENT} (a PDF that needs a password to open, or will not open, cannot be checked,
 * so it is {@value #TYPE_NOT_ALLOWED}; one with only an owner password is checked as usual).
 * CARLOS refuses rather than cleans such a PDF: a cleaned copy would no
 * longer match the hash the patient's device signed.
 *
 * <p>Nothing here logs; the outcome is a reason code from the contract's allow-list.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendContentValidator {
    /** The refusal reason for a type that is not allowed, or not the one declared. */
    static final String TYPE_NOT_ALLOWED = "type_not_allowed";
    /** The refusal reason for a PDF with script or other active content. */
    static final String ACTIVE_CONTENT = "active_content";

    static final String PDF = "application/pdf";
    static final String JPEG = "image/jpeg";
    static final String PNG = "image/png";
    static final String HEIC = "image/heic";
    static final String MP4 = "video/mp4";
    static final String QUICKTIME = "video/quicktime";
    static final String WEBM = "video/webm";

    /** How much of the start of a file the type check reads. */
    static final int PREFIX_BYTES = 4096;
    /** The most PDF values the active-content walk visits before it gives up on the file. */
    static final int MAX_PDF_VALUES = 2_000_000;

    private static final Set<String> HEIF_BRANDS = Set.of("heic", "heix", "heim", "heis", "hevc", "hevx", "mif1", "msf1");
    private static final Set<String> MP4_BRANDS =
            Set.of("isom", "iso2", "iso3", "iso4", "iso5", "iso6", "mp41", "mp42", "avc1", "dash", "M4V ", "mmp4");

    /** Action types that run something, send something, or pull something in. */
    private static final Set<COSName> ACTIVE_ACTIONS = Set.of(COSName.getPDFName("JavaScript"),
            COSName.getPDFName("Launch"), COSName.getPDFName("SubmitForm"), COSName.getPDFName("ImportData"),
            COSName.getPDFName("RichMediaExecute"), COSName.getPDFName("GoToE"), COSName.getPDFName("Rendition"));
    /** Keys whose presence alone is active content, wherever they appear. */
    private static final Set<COSName> ACTIVE_KEYS = Set.of(COSName.getPDFName("JS"), COSName.getPDFName("JavaScript"),
            COSName.getPDFName("EmbeddedFiles"), COSName.getPDFName("EmbeddedFile"), COSName.getPDFName("EF"),
            COSName.getPDFName("XFA"), COSName.getPDFName("RichMedia"), COSName.getPDFName("RichMediaContent"));
    private static final COSName ACTION_TYPE = COSName.getPDFName("S");
    private static final COSName TYPE = COSName.getPDFName("Type");
    private static final COSName SUBTYPE = COSName.getPDFName("Subtype");
    private static final Set<COSName> ACTIVE_TYPES = Set.of(COSName.getPDFName("EmbeddedFile"),
            COSName.getPDFName("RichMedia"), COSName.getPDFName("FileAttachment"), COSName.getPDFName("Screen"),
            COSName.getPDFName("Movie"), COSName.getPDFName("Sound"), COSName.getPDFName("3D"));

    private PortalMyCarlosSendContentValidator() {}

    /**
     * The type a file's first bytes show, if it is one of the types myCarlos send knows.
     *
     * @param prefix the start of the file (up to {@value #PREFIX_BYTES} bytes is enough)
     */
    static Optional<String> sniff(byte[] prefix) {
        Objects.requireNonNull(prefix, "prefix");
        if (startsWith(prefix, 0, "%PDF-".getBytes(StandardCharsets.US_ASCII))) {
            return Optional.of(PDF);
        }
        if (startsWith(prefix, 0, new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF})) {
            return Optional.of(JPEG);
        }
        if (startsWith(prefix, 0, new byte[] {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A})) {
            return Optional.of(PNG);
        }
        if (startsWith(prefix, 4, "ftyp".getBytes(StandardCharsets.US_ASCII)) && prefix.length >= 12) {
            String brand = new String(prefix, 8, 4, StandardCharsets.ISO_8859_1);
            if (HEIF_BRANDS.contains(brand)) {
                return Optional.of(HEIC);
            }
            if (MP4_BRANDS.contains(brand)) {
                return Optional.of(MP4);
            }
            if ("qt  ".equals(brand)) {
                return Optional.of(QUICKTIME);
            }
            return Optional.empty();
        }
        if (startsWith(prefix, 0, new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3}) && webmDocType(prefix)) {
            return Optional.of(WEBM);
        }
        return Optional.empty();
    }

    /**
     * Checks one quarantined file's type, and a PDF's content.
     *
     * @param file the quarantined copy
     * @param declaredType the media type the sender declared
     * @param allowedTypes the clinic's allowed media types
     * @return empty if the file passes, or the refusal reason
     * @throws IOException if the file cannot be read at all
     */
    static Optional<String> check(File file, String declaredType, Set<String> allowedTypes) throws IOException {
        Objects.requireNonNull(file, "file");
        Objects.requireNonNull(allowedTypes, "allowedTypes");
        byte[] prefix;
        try (InputStream in = new java.io.FileInputStream(file)) {
            prefix = in.readNBytes(PREFIX_BYTES);
        }
        Optional<String> sniffed = sniff(prefix);
        if (sniffed.isEmpty() || !sniffed.get().equals(declaredType) || !allowedTypes.contains(sniffed.get())) {
            return Optional.of(TYPE_NOT_ALLOWED);
        }
        return PDF.equals(sniffed.get()) ? checkPdf(file) : Optional.empty();
    }

    private static Optional<String> checkPdf(File file) {
        // A PDF that needs a password to open fails here and is refused below. One with only an owner
        // password (permission flags, common on downloaded reports) opens and is checked like any other.
        try (PDDocument document = Loader.loadPDF(file, IOUtils.createTempFileOnlyStreamCache())) {
            return hasActiveContent(document.getDocument()) ? Optional.of(ACTIVE_CONTENT) : Optional.empty();
        } catch (IOException | RuntimeException e) {
            // A password, a broken file, or more than the walk will visit: it cannot be checked, so it is refused.
            return Optional.of(TYPE_NOT_ALLOWED);
        }
    }

    /**
     * Whether any object of the document holds active content. Every object in the cross-reference
     * table is visited (so content no page refers to still counts), and inside each object the direct
     * dictionaries and arrays are walked; references are reached through the table, not followed.
     *
     * @throws IOException if the document has more values than {@value #MAX_PDF_VALUES}
     */
    static boolean hasActiveContent(COSDocument document) throws IOException {
        int[] budget = {MAX_PDF_VALUES};
        Deque<COSBase> pending = new ArrayDeque<>();
        pending.push(document.getTrailer());
        for (Map.Entry<COSObjectKey, Long> entry : document.getXrefTable().entrySet()) {
            COSObject object = document.getObjectFromPool(entry.getKey());
            if (object != null && object.getObject() != null) {
                pending.push(object.getObject());
            }
            if (drain(pending, budget)) {
                return true;
            }
        }
        return drain(pending, budget);
    }

    private static boolean drain(Deque<COSBase> pending, int[] budget) throws IOException {
        while (!pending.isEmpty()) {
            COSBase value = pending.pop();
            if (--budget[0] < 0) {
                throw new IOException("too many values to check");
            }
            if (value instanceof COSDictionary dictionary) {
                if (isActive(dictionary)) {
                    return true;
                }
                for (COSName key : dictionary.keySet()) {
                    COSBase item = dictionary.getItem(key);
                    if (item instanceof COSDictionary || item instanceof COSArray) {
                        pending.push(item);
                    }
                }
            } else if (value instanceof COSArray array) {
                for (int i = 0; i < array.size(); i++) {
                    COSBase item = array.get(i);
                    if (item instanceof COSDictionary || item instanceof COSArray) {
                        pending.push(item);
                    }
                }
            }
        }
        return false;
    }

    private static boolean isActive(COSDictionary dictionary) {
        for (COSName key : dictionary.keySet()) {
            if (ACTIVE_KEYS.contains(key)) {
                return true;
            }
        }
        return named(ACTIVE_ACTIONS, dictionary.getItem(ACTION_TYPE))
                || named(ACTIVE_TYPES, dictionary.getItem(TYPE))
                || named(ACTIVE_TYPES, dictionary.getItem(SUBTYPE));
    }

    // Set.of(...).contains(null) throws, and a missing key reads as null.
    private static boolean named(Set<COSName> names, COSBase value) {
        return value instanceof COSName name && names.contains(name);
    }

    private static boolean webmDocType(byte[] prefix) {
        // The EBML header's DocType element (id 0x4282, one-byte size 0x84) says "webm"; Matroska says "matroska".
        byte[] docType = {0x42, (byte) 0x82, (byte) 0x84, 'w', 'e', 'b', 'm'};
        int limit = Math.min(prefix.length, 64);
        for (int i = 4; i + docType.length <= limit; i++) {
            if (startsWith(prefix, i, docType)) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsWith(byte[] bytes, int offset, byte[] expected) {
        if (bytes.length < offset + expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (bytes[offset + i] != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
