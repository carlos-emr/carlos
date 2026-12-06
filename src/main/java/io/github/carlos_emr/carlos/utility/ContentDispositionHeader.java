/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.springframework.http.ContentDisposition;

/**
 * Builds RFC 6266 / RFC 5987 {@code Content-Disposition} header values for clinical downloads
 * and previews without allowing quote breakout, parameter injection, path separators, or header
 * splitting.
 *
 * <p>Filenames are stripped of control characters (including CR/LF), quotes, backslashes,
 * semicolons, and forward slashes before being delegated to Spring's {@link ContentDisposition}
 * builder. Pure printable ASCII filenames emit a standard quoted {@code filename="..."} parameter;
 * filenames containing legitimate international Unicode characters emit both an ASCII fallback
 * {@code filename="..."} and an RFC 5987 {@code filename*=UTF-8''...} parameter so clients
 * round-trip international names safely.</p>
 *
 * @since 2026-12-06
 */
public final class ContentDispositionHeader {

    private static final String DEFAULT_FALLBACK = "download";
    private static final Pattern UNSAFE_HEADER_CHARS =
            Pattern.compile("[\\r\\n\\u0000-\\u001F\\u007F-\\u009F\\p{Cf}\\u2028\\u2029\"\\\\;/]");
    private static final Pattern STRICT_DISALLOWED_CHARS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}._-]");

    private ContentDispositionHeader() {
    }

    /**
     * Builds an {@code attachment} {@code Content-Disposition} header for the given filename.
     *
     * @param filename String the candidate filename (may contain Unicode or untrusted characters)
     * @param fallback String the fallback filename used when {@code filename} is blank after sanitization
     * @return String a safe RFC 6266 {@code Content-Disposition} header value
     */
    public static String attachment(String filename, String fallback) {
        return build("attachment", filename, fallback);
    }

    /**
     * Builds an {@code inline} {@code Content-Disposition} header for the given filename.
     *
     * @param filename String the candidate filename (may contain Unicode or untrusted characters)
     * @param fallback String the fallback filename used when {@code filename} is blank after sanitization
     * @return String a safe RFC 6266 {@code Content-Disposition} header value
     */
    public static String inline(String filename, String fallback) {
        return build("inline", filename, fallback);
    }

    /**
     * Builds a {@code Content-Disposition} header with the specified disposition type
     * ({@code "inline"} or {@code "attachment"}; any other value defaults to {@code "attachment"}).
     *
     * @param dispositionType String the disposition type ({@code "inline"} or {@code "attachment"})
     * @param filename String the candidate filename
     * @param fallback String the fallback filename used when {@code filename} is blank after sanitization
     * @return String a safe RFC 6266 {@code Content-Disposition} header value
     */
    public static String build(String dispositionType, String filename, String fallback) {
        String normalizedType = "inline".equals(dispositionType) ? "inline" : "attachment";
        String safeName = sanitizeFilename(filename, fallback);
        if (isAsciiPrintable(safeName)) {
            return ContentDisposition.builder(normalizedType)
                    .filename(safeName)
                    .build()
                    .toString();
        }
        return ContentDisposition.builder(normalizedType)
                .filename(safeName, StandardCharsets.UTF_8)
                .build()
                .toString();
    }

    /**
     * Sanitizes a filename for use inside a {@code Content-Disposition} header while preserving
     * legitimate international Unicode characters. Strips control characters (including CR/LF),
     * double quotes, backslashes, semicolons, and forward slashes, and avoids hidden leading-dot
     * or blank filenames.
     *
     * @param filename String the raw filename
     * @param fallback String the fallback filename when the sanitized result is blank
     * @return String the sanitized non-empty filename
     */
    public static String sanitizeFilename(String filename, String fallback) {
        String safeFallback = safeFallback(fallback);
        if (filename == null) {
            return safeFallback;
        }
        String sanitized = UNSAFE_HEADER_CHARS.matcher(filename).replaceAll("");
        sanitized = stripLeadingDots(sanitized.trim());
        if (sanitized.isEmpty()) {
            return safeFallback;
        }
        return sanitized;
    }

    /**
     * Sanitizes a filename component strictly by replacing whitespace with underscores and
     * removing characters outside Unicode letters/marks/digits plus {@code ._-}. Suitable for
     * generated export filenames (such as HRM and report CSV downloads) where punctuation beyond
     * {@code ._-} is unnecessary.
     *
     * @param filename String the raw filename
     * @param fallback String the fallback filename when the sanitized result is blank
     * @return String the strictly sanitized non-empty filename
     */
    public static String sanitizeStrictFilename(String filename, String fallback) {
        String safeFallback = safeFallback(fallback);
        if (filename == null) {
            return safeFallback;
        }
        String stripped = UNSAFE_HEADER_CHARS.matcher(filename).replaceAll("");
        String collapsed = stripped.replaceAll("\\s+", "_");
        String sanitized = STRICT_DISALLOWED_CHARS.matcher(collapsed).replaceAll("");
        sanitized = sanitized.replaceAll("\\.{2,}", ".");
        sanitized = stripLeadingDots(sanitized);
        if (sanitized.isEmpty()) {
            return safeFallback;
        }
        return sanitized;
    }

    /**
     * Builds a {@code Content-Disposition} header using {@link #sanitizeStrictFilename(String, String)}
     * for the filename component.
     *
     * @param dispositionType String the disposition type ({@code "inline"} or {@code "attachment"})
     * @param filename String the candidate filename
     * @param fallback String the fallback filename
     * @return String a safe RFC 6266 {@code Content-Disposition} header value
     */
    public static String buildStrict(String dispositionType, String filename, String fallback) {
        return build(dispositionType, sanitizeStrictFilename(filename, fallback), fallback);
    }

    private static String safeFallback(String fallback) {
        if (fallback == null) {
            return DEFAULT_FALLBACK;
        }
        String cleaned = stripLeadingDots(UNSAFE_HEADER_CHARS.matcher(fallback).replaceAll("").trim());
        return cleaned.isEmpty() ? DEFAULT_FALLBACK : cleaned;
    }

    private static String stripLeadingDots(String value) {
        int start = 0;
        while (start < value.length()
                && (value.charAt(start) == '.' || Character.isWhitespace(value.charAt(start)))) {
            start++;
        }
        return start == 0 ? value : value.substring(start).trim();
    }

    private static boolean isAsciiPrintable(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch > 0x7E) {
                return false;
            }
        }
        return true;
    }
}
