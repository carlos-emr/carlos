/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.documentManager;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Storage names for PDFs filed from the incoming-document queue into a chart.
 *
 * <p>The queue keeps the sender's name ({@code scan.pdf}, {@code 紹介状.pdf}). Using that name as
 * the on-disk basename put every filing of a common name into the same small range of
 * {@code _n} alternatives, and once the range was full the filing failed and the document stayed
 * queued. A stored name is therefore unique by construction: a millisecond stamp, an optional
 * collision attempt, a {@code ~} separator and the validated display name. The incoming-name
 * sanitizer never admits {@code ~}, so the display name can be recovered without ambiguity and
 * the chart download still offers the name the document arrived with.</p>
 *
 * <p>Names that do not have this shape (every other upload path, and documents filed before this
 * format) are returned unchanged by {@link #displayName(String)}.</p>
 *
 * @since 2026-12-07
 */
public final class IncomingDocumentStorageName {

    /** Largest basename, in UTF-8 bytes, that common Linux filesystems accept. */
    static final int FILESYSTEM_NAME_BYTES = 255;

    /**
     * Room kept for the longest page-cache name the document viewer derives from a stored name:
     * {@code "_" + page + "_" + dpi + "dpi.png"}, with both numbers at their widest {@code int}
     * form (11 characters each), is 31 bytes.
     */
    static final int PAGE_CACHE_SUFFIX_BYTES = 31;

    /**
     * Largest stored basename, in UTF-8 bytes: a stored name and every page-cache name derived from
     * it both fit {@link #FILESYSTEM_NAME_BYTES}.
     */
    static final int MAX_STORED_NAME_BYTES = FILESYSTEM_NAME_BYTES - PAGE_CACHE_SUFFIX_BYTES;

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS", Locale.ROOT);
    private static final Pattern STORED = Pattern.compile("^\\d{17}(?:-\\d{1,4})?~(.+)$");

    private IncomingDocumentStorageName() {
    }

    /**
     * Returns the stamp that every attempt of one filing shares.
     *
     * @param now LocalDateTime the filing time
     * @return String the 17-digit millisecond stamp
     */
    public static String stamp(LocalDateTime now) {
        return STAMP.format(now);
    }

    /**
     * Builds a stored basename for one filing attempt.
     *
     * <p>The display name is shortened, keeping its extension, when the stored name would exceed
     * {@value #MAX_STORED_NAME_BYTES} UTF-8 bytes. Publication must still refuse to overwrite an
     * existing file; a later attempt number yields a different name.</p>
     *
     * @param displayName String the validated, sanitized display name (no path separators, no {@code ~})
     * @param stamp String the 17-digit stamp from {@link #stamp(LocalDateTime)}
     * @param attempt int the zero-based collision attempt
     * @return String the stored basename
     * @throws IllegalArgumentException when the display name is blank or contains {@code ~}, or the stamp or attempt is invalid
     */
    public static String candidate(String displayName, String stamp, int attempt) {
        if (displayName == null || displayName.isBlank() || displayName.indexOf('~') >= 0) {
            throw new IllegalArgumentException("A validated display name is required");
        }
        if (stamp == null || !stamp.matches("\\d{17}")) {
            throw new IllegalArgumentException("A 17-digit filing stamp is required");
        }
        if (attempt < 0 || attempt > 9999) {
            throw new IllegalArgumentException("The filing attempt is out of range");
        }
        String prefix = stamp + (attempt == 0 ? "" : "-" + attempt) + "~";
        int budget = MAX_STORED_NAME_BYTES - prefix.getBytes(StandardCharsets.UTF_8).length;
        return prefix + fitUtf8(displayName, budget);
    }

    /**
     * Returns the name a chart download should offer for a stored basename.
     *
     * @param storedName String the stored basename from the document record
     * @return String the display name for names in this format; otherwise {@code storedName} unchanged
     */
    public static String displayName(String storedName) {
        if (storedName == null) {
            return null;
        }
        Matcher stored = STORED.matcher(storedName);
        return stored.matches() ? stored.group(1) : storedName;
    }

    /** Shortens the stem by whole code points so the name fits, keeping a short extension. */
    private static String fitUtf8(String name, int budget) {
        if (name.getBytes(StandardCharsets.UTF_8).length <= budget) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        String extension = dot > 0 && name.length() - dot <= 16 ? name.substring(dot) : "";
        String stem = extension.isEmpty() ? name : name.substring(0, dot);
        int stemBudget = budget - extension.getBytes(StandardCharsets.UTF_8).length;
        StringBuilder kept = new StringBuilder();
        int used = 0;
        for (int i = 0; i < stem.length(); ) {
            int codePoint = stem.codePointAt(i);
            int bytes = new String(Character.toChars(codePoint)).getBytes(StandardCharsets.UTF_8).length;
            if (used + bytes > stemBudget) {
                break;
            }
            kept.appendCodePoint(codePoint);
            used += bytes;
            i += Character.charCount(codePoint);
        }
        String shortened = kept.toString().strip();
        if (shortened.isEmpty()) {
            shortened = "document";
        }
        return shortened + extension;
    }
}
