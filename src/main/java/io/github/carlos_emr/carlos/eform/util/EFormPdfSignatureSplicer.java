/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Stage 4 signature URL canonicalization, linear-time geometry extraction, and signature image
 * splicing for the eForm browser PDF pipeline.
 *
 * @since 2026-12-19
 */
final class EFormPdfSignatureSplicer {

    private static final String LEGACY_IMAGE_RENDER_PATH = "/imageRenderingServlet";
    private static final String PDF_SIGNATURE_PATH = "/EFormSignatureViewForPdfGenerationServlet";
    /**
     * The stored-signature address of another application path on this server. A form signed in OSCAR 19,
     * or before the clinic changed its own path, keeps the path it was signed under. Only the signature
     * id is taken from it, and the signature servlet still checks that id against the form and patient.
     */
    private static final Pattern OTHER_APPLICATION_SIGNATURE_REFERENCE =
            Pattern.compile("/[^/?#\\\\]+" + LEGACY_IMAGE_RENDER_PATH + "\\?.*");
    private static final String SIGNATURE_VALUE_KEY = "signatureValue";
    private static final String UNRENDERED_MARKER =
            "<div id=\"carlos-signature-unrendered\" style=\"display:none\"></div>";
    private static final int MAX_INIT_BLOCK_SCAN = 4096;

    private EFormPdfSignatureSplicer() {
    }

    /**
     * Canonicalizes a stored signature URL onto the loopback signature servlet anchored on the
     * normalized effective context path.
     *
     * @param rawUrl      raw stored {@code signatureValue} URL, written without a context path, under
     *                    this deployment's, or under another single-segment application path
     * @param contextPath servlet context path (possibly {@code ""} or {@code null})
     * @return canonical signature URL, or {@code null} if invalid, unsafe, or on another server
     */
    static String normalizePdfSignatureUrl(String rawUrl, String contextPath) {
        if (rawUrl == null) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty() || containsForbiddenUrlCharacters(trimmed)) {
            return null;
        }
        String normalizedQuery = trimmed.replace("&amp;", "&");
        final URI parsed;
        try {
            parsed = new URI(normalizedQuery);
        } catch (URISyntaxException _) {
            return null;
        }
        if (parsed.isOpaque()
                || parsed.isAbsolute()
                || parsed.getRawAuthority() != null
                || parsed.getHost() != null
                || parsed.getRawFragment() != null) {
            return null;
        }

        String effectiveContextPath = EFormRenderLoopbackSupport.resolveEffectiveContextPath(contextPath);
        String path = parsed.getPath();
        if (!isAcceptedSignaturePath(path, effectiveContextPath)
                && !OTHER_APPLICATION_SIGNATURE_REFERENCE.matcher(normalizedQuery).matches()) {
            return null;
        }

        String signatureId = extractFirstDigitalSignatureId(parsed.getRawQuery());
        if (signatureId == null) {
            return null;
        }
        return effectiveContextPath + PDF_SIGNATURE_PATH + "?digitalSignatureId=" + signatureId;
    }

    /**
     * Splices stored digital signatures into {@code <div id="signatureDisplay"></div>} placeholders
     * using explicit {@code px} geometry from {@code signatureControl.initialize({...})}.
     *
     * @param html                 current composed eForm HTML
     * @param values               stored {@link EFormValue} entries for the form
     * @param effectiveContextPath normalized effective context path
     * @return HTML with spliced signature images or an unrendered-signature marker
     * @throws IllegalStateException when a signed form lacks valid geometry or a valid URL
     */
    static String spliceSignatures(String html, List<EFormValue> values, String effectiveContextPath) {
        if (values == null || values.isEmpty()) {
            return html;
        }
        String updated = html;
        for (EFormValue value : values) {
            if (value == null || !SIGNATURE_VALUE_KEY.equals(value.getVarName())) {
                continue;
            }
            String rawUrl = value.getVarValue();
            if (rawUrl == null || rawUrl.isBlank()) {
                continue;
            }
            SignatureGeometry geometry = extractSignatureGeometry(updated);
            if (geometry == null) {
                throw new IllegalStateException(
                        "Signed eForm is missing valid signatureControl.initialize geometry");
            }
            String canonicalUrl = normalizePdfSignatureUrl(rawUrl, effectiveContextPath);
            if (canonicalUrl == null) {
                throw new IllegalStateException("Signed eForm contains an invalid signature URL");
            }
            String replacement = "<div id=\"signatureDisplay\"><img src=\""
                    + SafeEncode.forHtmlAttribute(canonicalUrl)
                    + "\" style=\"position:absolute;left:" + geometry.left()
                    + "px;top:" + geometry.top()
                    + "px;" + sizeDeclaration("width", geometry.width())
                    + sizeDeclaration("height", geometry.height())
                    + "\"/></div>";

            String spliced = replaceEmptySignatureDisplay(updated, replacement);
            if (spliced != null) {
                updated = spliced;
            } else {
                updated = appendBeforeBodyClose(updated, UNRENDERED_MARKER);
            }
        }
        return updated;
    }

    /**
     * The generator writes 0 for a signature box that was never drawn. The screen ignores that size and
     * shows the signature at its own, so the PDF does too: an image of no size is on no page.
     */
    private static String sizeDeclaration(String property, int pixels) {
        return pixels == 0 ? "" : property + ":" + pixels + "px;";
    }

    /**
     * Extracts {@code signatureControl.initialize({ ... })} geometry in strict linear time
     * {@code O(N)} without backtracking regular expressions.
     *
     * @param html eForm HTML containing inline script initialization
     * @return parsed geometry when {@code eform: true} and numeric bounds are present, else {@code null}
     */
    static SignatureGeometry extractSignatureGeometry(String html) {
        if (html == null || html.isEmpty()) {
            return null;
        }
        int searchFrom = 0;
        while (searchFrom < html.length()) {
            int marker = html.indexOf("signatureControl", searchFrom);
            if (marker < 0) {
                return null;
            }
            int cursor = marker + "signatureControl".length();
            searchFrom = cursor;

            cursor = skipWhitespace(html, cursor);
            if (cursor >= html.length() || html.charAt(cursor) != '.') {
                continue;
            }
            cursor = skipWhitespace(html, cursor + 1);
            if (!html.startsWith("initialize", cursor)) {
                continue;
            }
            cursor = skipWhitespace(html, cursor + "initialize".length());
            if (cursor >= html.length() || html.charAt(cursor) != '(') {
                continue;
            }
            cursor = skipWhitespace(html, cursor + 1);
            if (cursor >= html.length() || html.charAt(cursor) != '{') {
                continue;
            }
            int blockEnd = findMatchingBraceBounded(html, cursor, MAX_INIT_BLOCK_SCAN);
            if (blockEnd < 0) {
                continue;
            }
            SignatureGeometry candidate = parseGeometryBlock(html.substring(cursor + 1, blockEnd));
            if (candidate != null) {
                return candidate;
            }
            searchFrom = blockEnd + 1;
        }
        return null;
    }

    private static SignatureGeometry parseGeometryBlock(String body) {
        Boolean eformFlag = null;
        Integer height = null;
        Integer width = null;
        Integer top = null;
        Integer left = null;

        int i = 0;
        int len = body.length();
        while (i < len) {
            i = skipWhitespaceAndSeparators(body, i);
            if (i >= len) {
                break;
            }
            // Skip single-line or block comments inside the object literal
            if (body.charAt(i) == '/' && i + 1 < len) {
                char next = body.charAt(i + 1);
                if (next == '/') {
                    int nl = body.indexOf('\n', i + 2);
                    i = nl < 0 ? len : nl + 1;
                    continue;
                }
                if (next == '*') {
                    int close = body.indexOf("*/", i + 2);
                    i = close < 0 ? len : close + 2;
                    continue;
                }
            }

            // Read property key (identifier or quoted key)
            int keyStart = i;
            String key;
            char first = body.charAt(i);
            if (first == '\'' || first == '"') {
                int close = findClosingQuote(body, i, first);
                if (close < 0) {
                    return null;
                }
                key = body.substring(i + 1, close);
                i = close + 1;
            } else {
                while (i < len && isIdentifierChar(body.charAt(i))) {
                    i++;
                }
                key = body.substring(keyStart, i);
            }
            i = skipWhitespace(body, i);
            if (i >= len || body.charAt(i) != ':') {
                i = advanceToNextCommaOrEnd(body, i);
                continue;
            }
            i = skipWhitespace(body, i + 1);
            if (i >= len) {
                break;
            }

            int valEnd = scanValueTokenEnd(body, i);
            String rawValue = body.substring(i, valEnd).trim();
            i = valEnd;

            String unquoted = stripQuotesIfPresent(rawValue);
            switch (key) {
                case "eform" -> {
                    if ("true".equals(unquoted)) {
                        eformFlag = Boolean.TRUE;
                    } else if ("false".equals(unquoted)) {
                        eformFlag = Boolean.FALSE;
                    }
                }
                case "height" -> height = parseNonNegativeInt(unquoted);
                case "width" -> width = parseNonNegativeInt(unquoted);
                case "top" -> top = parseNonNegativeInt(unquoted);
                case "left" -> left = parseNonNegativeInt(unquoted);
                default -> {
                    // Ignore unrelated signatureControl options such as target/callback.
                }
            }
        }

        if (Boolean.TRUE.equals(eformFlag)
                && height != null && width != null && top != null && left != null) {
            return new SignatureGeometry(height, width, top, left);
        }
        return null;
    }

    private static int findMatchingBraceBounded(String text, int openBrace, int maxChars) {
        int limit = Math.min(text.length(), openBrace + maxChars);
        int depth = 0;
        char quote = 0;
        boolean escaped = false;
        boolean inLineComment = false;
        boolean inBlockComment = false;
        for (int i = openBrace; i < limit; i++) {
            char c = text.charAt(i);
            if (inLineComment) {
                if (c == '\n' || c == '\r') {
                    inLineComment = false;
                }
                continue;
            }
            if (inBlockComment) {
                if (c == '*' && i + 1 < limit && text.charAt(i + 1) == '/') {
                    inBlockComment = false;
                    i++;
                }
                continue;
            }
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                continue;
            }
            if (c == '/' && i + 1 < limit) {
                char next = text.charAt(i + 1);
                if (next == '/') {
                    inLineComment = true;
                    i++;
                    continue;
                }
                if (next == '*') {
                    inBlockComment = true;
                    i++;
                    continue;
                }
            }
            if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '{') {
                depth++;
            } else if (c == '}') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static int scanValueTokenEnd(String body, int start) {
        int len = body.length();
        int i = start;
        int parenDepth = 0;
        int braceDepth = 0;
        int bracketDepth = 0;
        char quote = 0;
        boolean escaped = false;
        while (i < len) {
            char c = body.charAt(i);
            if (quote != 0) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == quote) {
                    quote = 0;
                }
                i++;
                continue;
            }
            if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '(') {
                parenDepth++;
            } else if (c == ')') {
                parenDepth = Math.max(0, parenDepth - 1);
            } else if (c == '{') {
                braceDepth++;
            } else if (c == '}') {
                braceDepth = Math.max(0, braceDepth - 1);
            } else if (c == '[') {
                bracketDepth++;
            } else if (c == ']') {
                bracketDepth = Math.max(0, bracketDepth - 1);
            } else if (c == ',' && parenDepth == 0 && braceDepth == 0 && bracketDepth == 0) {
                return i;
            }
            i++;
        }
        return i;
    }

    private static int advanceToNextCommaOrEnd(String body, int start) {
        int end = scanValueTokenEnd(body, start);
        return end < body.length() ? end + 1 : end;
    }

    private static int findClosingQuote(String text, int openIndex, char quote) {
        boolean escaped = false;
        for (int i = openIndex + 1; i < text.length(); i++) {
            char c = text.charAt(i);
            if (escaped) {
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == quote) {
                return i;
            }
        }
        return -1;
    }

    private static int skipWhitespace(String text, int index) {
        int i = index;
        while (i < text.length() && Character.isWhitespace(text.charAt(i))) {
            i++;
        }
        return i;
    }

    private static int skipWhitespaceAndSeparators(String text, int index) {
        int i = index;
        while (i < text.length()) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c) || c == ',') {
                i++;
            } else {
                break;
            }
        }
        return i;
    }

    private static boolean isIdentifierChar(char c) {
        return (c >= 'a' && c <= 'z')
                || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '_' || c == '$';
    }

    private static String stripQuotesIfPresent(String raw) {
        if (raw.length() >= 2
                && ((raw.startsWith("\"") && raw.endsWith("\""))
                || (raw.startsWith("'") && raw.endsWith("'")))) {
            return raw.substring(1, raw.length() - 1).trim();
        }
        return raw;
    }

    private static Integer parseNonNegativeInt(String value) {
        if (!EFormRenderLoopbackSupport.isAsciiDigits(value)) {
            return null;
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static boolean containsForbiddenUrlCharacters(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '<' || c == '>' || c == '\r' || c == '\n' || c == '\'' || c == '"') {
                return true;
            }
        }
        return false;
    }

    private static boolean isAcceptedSignaturePath(String path, String effectiveContextPath) {
        if (path == null) {
            return false;
        }
        if (LEGACY_IMAGE_RENDER_PATH.equals(path) || PDF_SIGNATURE_PATH.equals(path)) {
            return true;
        }
        if (!effectiveContextPath.isEmpty()) {
            return (effectiveContextPath + LEGACY_IMAGE_RENDER_PATH).equals(path)
                    || (effectiveContextPath + PDF_SIGNATURE_PATH).equals(path);
        }
        return false;
    }

    private static String extractFirstDigitalSignatureId(String rawQuery) {
        if (rawQuery == null || rawQuery.isEmpty()) {
            return null;
        }
        int start = 0;
        while (start <= rawQuery.length()) {
            int amp = rawQuery.indexOf('&', start);
            String pair = amp < 0 ? rawQuery.substring(start) : rawQuery.substring(start, amp);
            if (pair.startsWith("digitalSignatureId=")) {
                String value = pair.substring("digitalSignatureId=".length());
                return EFormRenderLoopbackSupport.isAsciiDigits(value) ? value : null;
            }
            if (amp < 0) {
                break;
            }
            start = amp + 1;
        }
        return null;
    }

    /**
     * Replaces the first empty {@code <div id="signatureDisplay"></div>} placeholder in linear
     * time without touching the document DOCTYPE or Quirks Mode structure.
     */
    private static String replaceEmptySignatureDisplay(String html, String replacement) {
        String lower = html.toLowerCase(Locale.ROOT);
        int searchFrom = 0;
        while (searchFrom < lower.length()) {
            int divStart = lower.indexOf("<div", searchFrom);
            if (divStart < 0) {
                return null;
            }
            int tagEnd = html.indexOf('>', divStart + 4);
            if (tagEnd < 0) {
                return null;
            }
            String openTag = html.substring(divStart, tagEnd + 1);
            if (hasSignatureDisplayId(openTag)) {
                int afterOpen = skipWhitespace(html, tagEnd + 1);
                if (lower.startsWith("</div>", afterOpen)) {
                    int closeEnd = afterOpen + "</div>".length();
                    return html.substring(0, divStart) + replacement + html.substring(closeEnd);
                }
            }
            searchFrom = tagEnd + 1;
        }
        return null;
    }

    private static boolean hasSignatureDisplayId(String openTag) {
        String lowerTag = openTag.toLowerCase(Locale.ROOT);
        int idx = 0;
        while ((idx = lowerTag.indexOf("id", idx)) >= 0) {
            if (idx > 0 && Character.isWhitespace(lowerTag.charAt(idx - 1))) {
                int eq = skipWhitespace(openTag, idx + 2);
                if (eq < openTag.length() && openTag.charAt(eq) == '=') {
                    int valStart = skipWhitespace(openTag, eq + 1);
                    if (valStart < openTag.length()) {
                        char q = openTag.charAt(valStart);
                        if (q == '"' || q == '\'') {
                            int qEnd = openTag.indexOf(q, valStart + 1);
                            if (qEnd > valStart
                                    && "signatureDisplay".equals(openTag.substring(valStart + 1, qEnd))) {
                                return true;
                            }
                        } else {
                            int vEnd = valStart;
                            while (vEnd < openTag.length()
                                    && !Character.isWhitespace(openTag.charAt(vEnd))
                                    && openTag.charAt(vEnd) != '>') {
                                vEnd++;
                            }
                            if ("signatureDisplay".equals(openTag.substring(valStart, vEnd))) {
                                return true;
                            }
                        }
                    }
                }
            }
            idx += 2;
        }
        return false;
    }

    static String appendBeforeBodyClose(String html, String snippet) {
        String lower = html.toLowerCase(Locale.ROOT);
        int bodyClose = lower.lastIndexOf("</body>");
        if (bodyClose >= 0) {
            return html.substring(0, bodyClose) + snippet + html.substring(bodyClose);
        }
        return html + snippet;
    }

    record SignatureGeometry(int height, int width, int top, int left) {
    }
}
