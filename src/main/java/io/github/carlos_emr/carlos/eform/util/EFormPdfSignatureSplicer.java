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
import java.math.BigDecimal;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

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
    /**
     * The offsets and sizes that signatureControl.jsp takes. Both must read the same values, or the PDF
     * puts a signature elsewhere than the screen; scripts/fixtures/eform/signature-position-cases.json
     * drives the tests of both sides. The screen also takes any other offset that its browser knows,
     * such as {@code 5vw} or {@code calc(50% - 10px)}: text that {@link #BROWSER_OFFSET} matches may be
     * one, and only a browser can tell the place.
     */
    private static final String NUMBER = "(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)";
    private static final Pattern OFFSET = Pattern.compile("(-?" + NUMBER + ")(px|%|em|rem|cm|mm|in|pt)?");
    private static final Pattern BROWSER_OFFSET = Pattern.compile(
            "(?i)[-+.0-9]+(?:e[-+]?[0-9]+)?[a-z%]*|[-a-z]+\\(.*\\)|auto|inherit|initial|unset|revert|revert-layer");
    private static final Pattern SIZE = Pattern.compile("(" + NUMBER + ")(%)?");
    private static final Pattern PLAIN_NUMBER = Pattern.compile("-?" + NUMBER);
    private static final Set<String> PLACE_OPTIONS =
            Set.of("eform", "left", "right", "top", "bottom", "width", "height");
    private static final BigDecimal MAX_SIZE_PX = BigDecimal.valueOf(4096);
    private static final BigDecimal MAX_SIZE_PERCENT = BigDecimal.valueOf(999);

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
     * at the place and size that {@code signatureControl.initialize({...})} gives on screen. A signature
     * whose place cannot be read is not guessed: the marker asks for approval of the document instead.
     *
     * @param html                 current composed eForm HTML
     * @param values               stored {@link EFormValue} entries for the form
     * @param effectiveContextPath normalized effective context path
     * @return HTML with spliced signature images or an unrendered-signature marker
     * @throws IllegalStateException when a signed form holds an invalid signature URL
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
            String canonicalUrl = normalizePdfSignatureUrl(rawUrl, effectiveContextPath);
            if (canonicalUrl == null) {
                throw new IllegalStateException("Signed eForm contains an invalid signature URL");
            }
            SignatureGeometry geometry = extractSignatureGeometry(updated);
            String spliced = geometry == null
                    ? null : fillEmptySignatureDisplay(updated, canonicalUrl, geometry);
            if (spliced != null) {
                updated = spliced;
            } else {
                updated = appendBeforeBodyClose(updated, UNRENDERED_MARKER);
            }
        }
        return updated;
    }

    /**
     * Extracts {@code signatureControl.initialize({ ... })} geometry in strict linear time
     * {@code O(N)} without backtracking regular expressions.
     *
     * @param html eForm HTML containing inline script initialization
     * @return the place and size of a call with {@code eform: true} or without options, as CSS; else
     *         {@code null}, also when a value is computed by the page and cannot be read here
     */
    private record ParsedBlock(SignatureGeometry geometry, boolean explicitEform) {
    }

    static SignatureGeometry extractSignatureGeometry(String html) {
        if (html == null || html.isEmpty()) {
            return null;
        }
        boolean calledWithoutOptions = false;
        boolean rejectedExplicitEform = false;
        boolean inScript = false;
        int i = 0;
        int len = html.length();
        while (i < len) {
            if (!inScript) {
                if (html.startsWith("<!--", i)) {
                    int close = html.indexOf("-->", i + 4);
                    i = close < 0 ? len : close + 3;
                    continue;
                }
                if (startsWithTagIgnoreCase(html, i, "<script")) {
                    int tagEnd = findHtmlTagEnd(html, i + 7);
                    if (tagEnd < 0) {
                        break;
                    }
                    inScript = !(tagEnd > i && html.charAt(tagEnd - 1) == '/');
                    i = tagEnd + 1;
                    continue;
                }
                if (html.startsWith("/*", i)) {
                    int close = html.indexOf("*/", i + 2);
                    i = close < 0 ? len : close + 2;
                    continue;
                }
                if (html.startsWith("//", i)
                        && (i == 0 || Character.isWhitespace(html.charAt(i - 1)) || html.charAt(i - 1) == ';')) {
                    int nl = html.indexOf('\n', i + 2);
                    i = nl < 0 ? len : nl + 1;
                    continue;
                }
            } else {
                if (startsWithTagIgnoreCase(html, i, "</script")) {
                    int tagEnd = html.indexOf('>', i + 8);
                    inScript = false;
                    i = tagEnd < 0 ? len : tagEnd + 1;
                    continue;
                }
                char c = html.charAt(i);
                if (c == '\'' || c == '"' || c == '`') {
                    i = skipJsString(html, i, c);
                    continue;
                }
                if (html.startsWith("//", i) || html.startsWith("<!--", i)) {
                    i = skipJsLineComment(html, i + (c == '/' ? 2 : 4));
                    continue;
                }
                if (html.startsWith("/*", i)) {
                    i = skipJsBlockComment(html, i + 2);
                    continue;
                }
            }

            if (html.startsWith("signatureControl", i)
                    && (i == 0 || !isIdentifierChar(html.charAt(i - 1)))) {
                int cursor = i + "signatureControl".length();
                if (cursor < len && isIdentifierChar(html.charAt(cursor))) {
                    i = cursor;
                    continue;
                }
                i = cursor;

                cursor = skipWhitespace(html, cursor);
                if (cursor >= len || html.charAt(cursor) != '.') {
                    continue;
                }
                cursor = skipWhitespace(html, cursor + 1);
                if (!html.startsWith("initialize", cursor)) {
                    continue;
                }
                int afterInit = cursor + "initialize".length();
                if (afterInit < len && isIdentifierChar(html.charAt(afterInit))) {
                    continue;
                }
                cursor = skipWhitespace(html, afterInit);
                if (cursor >= len || html.charAt(cursor) != '(') {
                    continue;
                }
                cursor = skipWhitespace(html, cursor + 1);
                if (cursor < len && html.charAt(cursor) == ')') {
                    calledWithoutOptions = true;
                    i = cursor + 1;
                    continue;
                }
                if (cursor >= len || html.charAt(cursor) != '{') {
                    continue;
                }
                int blockEnd = findMatchingBraceBounded(html, cursor, MAX_INIT_BLOCK_SCAN);
                if (blockEnd < 0) {
                    continue;
                }
                ParsedBlock parsed = parseGeometryBlock(html.substring(cursor + 1, blockEnd));
                if (parsed.geometry() != null) {
                    return parsed.geometry();
                }
                if (parsed.explicitEform()) {
                    rejectedExplicitEform = true;
                }
                i = blockEnd + 1;
                continue;
            }
            i++;
        }
        return calledWithoutOptions && !rejectedExplicitEform ? new SignatureGeometry("", "") : null;
    }

    private static boolean startsWithTagIgnoreCase(String html, int index, String prefix) {
        int end = index + prefix.length();
        if (end > html.length() || !html.regionMatches(true, index, prefix, 0, prefix.length())) {
            return false;
        }
        if (end == html.length()) {
            return true;
        }
        char next = html.charAt(end);
        return Character.isWhitespace(next) || next == '>' || next == '/';
    }

    private static int findHtmlTagEnd(String html, int start) {
        char quote = 0;
        for (int i = start; i < html.length(); i++) {
            char c = html.charAt(i);
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '>') {
                return i;
            }
        }
        return -1;
    }

    private static int skipJsString(String html, int start, char quote) {
        int i = start + 1;
        int len = html.length();
        while (i < len) {
            if (startsWithTagIgnoreCase(html, i, "</script")) {
                return i;
            }
            char c = html.charAt(i);
            if (c == '\\') {
                i += 2;
                continue;
            }
            if (c == quote) {
                return i + 1;
            }
            if (quote != '`' && (c == '\n' || c == '\r')) {
                return i + 1;
            }
            i++;
        }
        return len;
    }

    private static int skipJsLineComment(String html, int start) {
        int len = html.length();
        for (int i = start; i < len; i++) {
            if (startsWithTagIgnoreCase(html, i, "</script")) {
                return i;
            }
            if (html.charAt(i) == '\n') {
                return i + 1;
            }
        }
        return len;
    }

    private static int skipJsBlockComment(String html, int start) {
        int len = html.length();
        for (int i = start; i < len; i++) {
            if (startsWithTagIgnoreCase(html, i, "</script")) {
                return i;
            }
            if (html.charAt(i) == '*' && i + 1 < len && html.charAt(i + 1) == '/') {
                return i + 2;
            }
        }
        return len;
    }

    private static ParsedBlock parseGeometryBlock(String body) {
        Boolean eformFlag = null;
        boolean unparseable = false;
        // A later value of the same name wins, as in the page's own object.
        Map<String, String> offsets = new TreeMap<>();
        Map<String, String> sizes = new TreeMap<>(Comparator.reverseOrder());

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
                    unparseable = true;
                    break;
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
                // A computed name, another object's values or a place given by a variable: the page knows
                // them, this does not. Any other option says nothing about the place.
                if (key.isEmpty() || PLACE_OPTIONS.contains(key)) {
                    unparseable = true;
                }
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
                case "left", "right", "top", "bottom" -> {
                    if (!isReadable(rawValue)) {
                        unparseable = true;
                    } else {
                        String offset = offset(unquoted);
                        if (offset == null && BROWSER_OFFSET.matcher(unquoted).matches()) {
                            unparseable = true;
                        } else {
                            offsets.put(key, offset);
                        }
                    }
                }
                case "width", "height" -> {
                    if (!isReadable(rawValue)) {
                        unparseable = true;
                    } else {
                        sizes.put(key, size(unquoted));
                    }
                }
                default -> {
                    // Ignore unrelated signatureControl options such as target/callback.
                }
            }
        }

        if (!Boolean.TRUE.equals(eformFlag)) {
            return new ParsedBlock(null, false);
        }
        if (unparseable) {
            return new ParsedBlock(null, true);
        }
        String position = declarations(offsets);
        return new ParsedBlock(
                new SignatureGeometry(position.isEmpty() ? "" : "position:absolute;" + position, declarations(sizes)),
                true);
    }

    /** Whether a value is written out: text in quotes without escapes, a number, or nothing. */
    private static boolean isReadable(String rawValue) {
        if (rawValue.startsWith("\"") || rawValue.startsWith("'")) {
            return findClosingQuote(rawValue, 0, rawValue.charAt(0)) == rawValue.length() - 1
                    && rawValue.indexOf('\\') < 0;
        }
        return "null".equals(rawValue) || "undefined".equals(rawValue) || PLAIN_NUMBER.matcher(rawValue).matches();
    }

    /** The CSS offset for a value, or {@code null} for one that the screen leaves out too. */
    private static String offset(String value) {
        if ("auto".equals(value)) {
            return value;
        }
        Matcher matcher = OFFSET.matcher(value);
        if (!matcher.matches()) {
            return null;
        }
        return plain(new BigDecimal(matcher.group(1))) + (matcher.group(2) == null ? "px" : matcher.group(2));
    }

    /**
     * The CSS size for a value, or {@code null} for one that the screen leaves out too. The generator
     * wrote 0 for a signature box that was never drawn: the image then keeps its own size.
     */
    private static String size(String value) {
        Matcher matcher = SIZE.matcher(value);
        if (!matcher.matches()) {
            return null;
        }
        BigDecimal number = new BigDecimal(matcher.group(1));
        if (matcher.group(2) == null) {
            return number.compareTo(BigDecimal.ONE) >= 0 && number.compareTo(MAX_SIZE_PX) <= 0
                    ? plain(number) + "px" : null;
        }
        return number.signum() > 0 && number.compareTo(MAX_SIZE_PERCENT) <= 0 ? plain(number) + "%" : null;
    }

    private static String plain(BigDecimal number) {
        return number.stripTrailingZeros().toPlainString();
    }

    private static String declarations(Map<String, String> values) {
        StringBuilder css = new StringBuilder();
        values.forEach((property, value) -> {
            if (value != null) {
                css.append(property).append(':').append(value).append(';');
            }
        });
        return css.toString();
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
     * Puts the signature into the first empty {@code <div id="signatureDisplay"></div>} placeholder in
     * linear time without touching the document DOCTYPE or Quirks Mode structure. As on screen, the
     * placeholder takes the position and keeps its own attributes, and the image takes the size.
     *
     * @return the changed HTML, or {@code null} when there is no empty placeholder
     */
    private static String fillEmptySignatureDisplay(
            String html, String signatureUrl, SignatureGeometry geometry) {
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
                    return html.substring(0, divStart) + signatureDisplay(openTag, signatureUrl, geometry)
                            + html.substring(closeEnd);
                }
            }
            searchFrom = tagEnd + 1;
        }
        return null;
    }

    private static String signatureDisplay(String openTag, String signatureUrl, SignatureGeometry geometry) {
        Document fragment = Jsoup.parseBodyFragment(openTag + "</div>");
        EFormRichTextLetterSanitizer.configureDocumentOutput(fragment);
        Element display = fragment.body().child(0);
        if (!geometry.position().isEmpty()) {
            String own = display.attr("style").trim();
            display.attr("style",
                    own + (own.isEmpty() || own.endsWith(";") ? "" : ";") + geometry.position());
        }
        display.appendElement("img").attr("src", signatureUrl).attr("style", geometry.size());
        return display.outerHtml();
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

    /**
     * Where a signature goes, as CSS declarations built from checked values only.
     *
     * @param position declarations for the signature area; empty when it stays in the text flow
     * @param size     declarations for the image; empty when it keeps its own size
     */
    record SignatureGeometry(String position, String size) {
    }
}
