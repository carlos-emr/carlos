/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The file format of an HRM attachment, read from the sender's {@code FileExtensionAndVersion}.
 *
 * <p>OntarioMD HRM 4.3 (data element 61) lists dotted extensions, but the field is free text and
 * its name announces a version, so {@code .PDF}, {@code PDF 1.4}, {@code PDF/A} and {@code jpeg 1.0}
 * must all be understood. The report page, the download and the print ask here, so that a report
 * shown as an image is also downloaded and printed as one.</p>
 *
 * @since 2026-12-25
 */
public enum HrmAttachmentFormat {
    PDF,
    TIFF,
    JPEG,
    GIF,
    PNG,
    HTML,
    RTF,
    /** An extension that is missing or that HRM does not define. */
    OTHER;

    private static final byte[] PDF_MARKER = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    /** Readers accept a few stray bytes before the marker, but only this many. */
    private static final int PDF_MARKER_RANGE = 1024;

    /**
     * Reduces what the sender declared to the bare extension: lower case, without leading dots and
     * without the version that follows a space, a slash or a hyphen.
     *
     * @param declared String raw {@code FileExtensionAndVersion} value, may be {@code null}
     * @return String the extension such as {@code "pdf"}, or {@code ""} when none was declared
     */
    public static String extensionOf(String declared) {
        if (declared == null) {
            return "";
        }
        String normalized = declared.strip().toLowerCase(Locale.ROOT);
        int start = 0;
        while (start < normalized.length()
                && (normalized.charAt(start) == '.' || Character.isWhitespace(normalized.charAt(start)))) {
            start++;
        }
        int end = start;
        while (end < normalized.length() && !Character.isWhitespace(normalized.charAt(end))
                && normalized.charAt(end) != '/' && normalized.charAt(end) != '-') {
            end++;
        }
        return normalized.substring(start, end);
    }

    /**
     * Tells which format the sender declared.
     *
     * @param declared String raw {@code FileExtensionAndVersion} value, may be {@code null}
     * @return HrmAttachmentFormat the declared format, {@link #OTHER} when it is missing or unknown
     */
    public static HrmAttachmentFormat of(String declared) {
        return switch (extensionOf(declared)) {
            case "pdf" -> PDF;
            case "tif", "tiff" -> TIFF;
            case "jpg", "jpeg" -> JPEG;
            case "gif" -> GIF;
            case "png" -> PNG;
            case "htm", "html" -> HTML;
            case "rtf" -> RTF;
            default -> OTHER;
        };
    }

    /**
     * Tells whether CARLOS can print an attachment, so that the page offers Print only where
     * {@link HRMPDFCreator} can answer it. Images and HTML are converted. Anything else prints only
     * when it really is a PDF, whatever the sender called it; rich text is never converted.
     *
     * @param declared String raw {@code FileExtensionAndVersion} value, may be {@code null}
     * @param content  byte[] the decoded attachment, may be {@code null}
     * @return boolean {@code true} when the attachment can be printed
     */
    public static boolean isPrintable(String declared, byte[] content) {
        if (content == null || content.length == 0) {
            return false;
        }
        return switch (of(declared)) {
            case TIFF, JPEG, GIF, PNG, HTML -> true;
            case PDF, RTF, OTHER -> holdsPdf(content);
        };
    }

    private static boolean holdsPdf(byte[] content) {
        int last = Math.min(content.length, PDF_MARKER_RANGE) - PDF_MARKER.length;
        for (int start = 0; start <= last; start++) {
            int matched = 0;
            while (matched < PDF_MARKER.length && content[start + matched] == PDF_MARKER[matched]) {
                matched++;
            }
            if (matched == PDF_MARKER.length) {
                return true;
            }
        }
        return false;
    }
}
