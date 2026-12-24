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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.parser.Parser;

/**
 * Stage 1 Rich Text Letter document builder and sanitizer for the eForm PDF composition pipeline.
 *
 * <p>Decodes stored {@code saveRTL()} entities, hardens the body fragment against inline event
 * handlers, active containers, and unsafe URL schemes while preserving {@code <script>} elements
 * needed by signature initialization and clinic fixups, anchors local signature servlet references,
 * and wraps the fragment in a printable HTML document with validated {@code @page} margin rules. An
 * {@code object} gives way to the content it holds; visible content that had to be removed is counted
 * in {@code #carlos-letter-content-removed}, so that the PDF is not delivered without approval.</p>
 *
 * @since 2026-12-19
 */
final class EFormRichTextLetterSanitizer {

    static final String DEFAULT_PAGE_MARGIN = "2cm";
    private static final String PAGE_MARGIN_PROPERTY = "eform_rtl_letter_page_margin";
    private static final String LEGACY_IMAGE_RENDER_PATH = "/imageRenderingServlet";
    private static final String RELATIVE_LEGACY_IMAGE_RENDER_PATH = "../imageRenderingServlet";
    private static final String PDF_SIGNATURE_PATH = "/EFormSignatureViewForPdfGenerationServlet";

    private static final Pattern SAFE_MARGIN_TOKEN = Pattern.compile(
            "^(?:0|\\d{1,3}(?:\\.\\d{1,3})?(?:cm|mm|in|pt|pc|px|em|rem|%))$");

    private static final Set<String> URL_ATTRIBUTES = Set.of(
            "action", "data", "formaction", "href", "poster", "src", "xlink:href");

    private static final Set<String> REMOVED_ELEMENTS = Set.of(
            "base", "embed", "object", "animate", "set");

    /** Elements whose address brings visible content; losing it leaves a gap in the letter. */
    private static final Set<String> CONTENT_ELEMENTS = Set.of(
            "audio", "feimage", "image", "img", "input", "source", "use", "video");

    private static final Set<String> SAFE_DATA_IMAGE_PREFIXES = Set.of(
            "data:image/png",
            "data:image/jpeg",
            "data:image/jpg",
            "data:image/gif",
            "data:image/webp",
            "data:image/bmp",
            "data:image/x-icon",
            "data:image/vnd.microsoft.icon");

    /** Browsers run no script of an SVG picture and load nothing for it, but only in an {@code img} element. */
    private static final Set<String> SAFE_IMG_DATA_PREFIXES = Set.of("data:image/svg+xml");

    /** What can stand in for an embedded file that is not printed. */
    private static final String VISIBLE_CONTENT =
            "img, svg, canvas, input, table, hr, object[data], embed[src], iframe, video";

    private EFormRichTextLetterSanitizer() {
    }

    /**
     * Converts a stored Rich Text Letter {@code Letter} value into a complete, hardened HTML
     * document ready for subsequent pipeline stages.
     *
     * @param storedLetterValue    raw stored value of the {@code Letter} {@code EFormValue}
     * @param effectiveContextPath single normalized context path ({@code ""} or {@code "/ctx"})
     * @return complete HTML document wrapping the hardened letter body
     */
    static String buildLetterDocument(String storedLetterValue, String effectiveContextPath) {
        String configuredMargin = CarlosProperties.getInstance().getProperty(PAGE_MARGIN_PROPERTY);
        return buildLetterDocument(storedLetterValue, effectiveContextPath, configuredMargin);
    }

    /**
     * Builds a hardened Rich Text Letter HTML document using an explicit candidate margin value.
     *
     * @param storedLetterValue    raw stored {@code Letter} value
     * @param effectiveContextPath single normalized context path ({@code ""} or {@code "/ctx"})
     * @param candidateMargin      optional configured CSS page margin value
     * @return complete HTML document wrapping the hardened letter body
     */
    static String buildLetterDocument(
            String storedLetterValue, String effectiveContextPath, String candidateMargin) {
        String decoded = EFormRenderLoopbackSupport.decodeRichTextLetterEntities(storedLetterValue);
        String hardenedBody = hardenFragment(decoded, effectiveContextPath);
        String safeMargin = validatePageMargin(candidateMargin);
        String attrMargin = SafeEncode.forHtmlAttribute(safeMargin);
        return "<!DOCTYPE html>\n"
                + "<html>\n"
                + "<head>\n"
                + "<meta charset=\"UTF-8\">\n"
                + "<style type=\"text/css\" media=\"print\">\n"
                + "* { color: #000000; }\n"
                + ".DoNotPrint { display: none; }\n"
                + "@page { margin: " + safeMargin + "; }\n"
                + "</style>\n"
                + "</head>\n"
                + "<body style=\"width:640px;\" data-carlos-page-margin=\"" + attrMargin + "\">"
                + hardenedBody
                + "</body>\n"
                + "</html>";
    }

    /**
     * Validates a CSS {@code @page} margin shorthand containing 1 to 4 space-separated non-negative
     * CSS length/percentage tokens compatible with {@code EFormBrowserPdfService}.
     *
     * @param candidateMargin candidate margin string, possibly {@code null} or blank
     * @return normalized safe margin string with single-space separators, or
     *         {@link #DEFAULT_PAGE_MARGIN} when absent or invalid
     */
    static String validatePageMargin(String candidateMargin) {
        if (candidateMargin == null) {
            return DEFAULT_PAGE_MARGIN;
        }
        String trimmed = candidateMargin.trim();
        if (trimmed.isEmpty()) {
            return DEFAULT_PAGE_MARGIN;
        }
        String[] tokens = trimmed.split("\\s+");
        if (tokens.length < 1 || tokens.length > 4) {
            return DEFAULT_PAGE_MARGIN;
        }
        StringBuilder normalized = new StringBuilder();
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i];
            if (!SAFE_MARGIN_TOKEN.matcher(token).matches()) {
                return DEFAULT_PAGE_MARGIN;
            }
            if (i > 0) {
                normalized.append(' ');
            }
            normalized.append(token);
        }
        return normalized.toString();
    }

    private static String hardenFragment(String decodedBody, String effectiveContextPath) {
        Document fragmentDoc = Jsoup.parseBodyFragment(decodedBody == null ? "" : decodedBody);
        configureDocumentOutput(fragmentDoc);

        Element body = fragmentDoc.body();
        int removedContent = sanitizeSubtree(body, effectiveContextPath);
        if (removedContent > 0) {
            // The page check of the PDF service reads this and asks before it prints an incomplete letter.
            body.appendElement("div").id("carlos-letter-content-removed")
                    .attr("style", "display:none").attr("data-count", Integer.toString(removedContent));
        }
        return body.html();
    }

    /** Hardens the elements below {@code root} and returns how many pieces of visible content that removed. */
    private static int sanitizeSubtree(Element root, String effectiveContextPath) {
        int removedContent = 0;
        List<Element> toRemove = new ArrayList<>();
        for (Element element : root.getAllElements()) {
            if (element == root) {
                continue;
            }
            if (shouldRemoveElement(element)) {
                toRemove.add(element);
                if (showedContent(element)) {
                    removedContent++;
                }
                continue;
            }
            removedContent += sanitizeAttributes(element, effectiveContextPath);
        }
        for (Element element : toRemove) {
            if (element.normalName().equals("object")) {
                // What an object holds is what the reader sees when its file is not shown.
                element.unwrap();
            } else if (element.hasParent()) {
                element.remove();
            }
        }
        return removedContent;
    }

    private static boolean showedContent(Element removed) {
        return switch (removed.normalName()) {
            case "object" -> !removed.attr("data").isBlank()
                    && !removed.hasText() && removed.children().select(VISIBLE_CONTENT).isEmpty();
            case "embed" -> !removed.attr("src").isBlank();
            case "iframe" -> true;
            default -> false;
        };
    }

    private static boolean shouldRemoveElement(Element element) {
        String tag = element.tagName().toLowerCase(Locale.ROOT);
        if (REMOVED_ELEMENTS.contains(tag)) {
            return true;
        }
        if ("meta".equals(tag)) {
            for (Attribute attr : element.attributes()) {
                if ("http-equiv".equalsIgnoreCase(attr.getKey())
                        && "refresh".equalsIgnoreCase(stripControlAndWhitespace(attr.getValue()))) {
                    return true;
                }
            }
            return false;
        }
        if ("iframe".equals(tag)) {
            for (Attribute attr : element.attributes()) {
                if ("srcdoc".equalsIgnoreCase(attr.getKey())) {
                    return true;
                }
                if ("src".equalsIgnoreCase(attr.getKey())) {
                    if (!isSafeIframeUrl(attr.getValue())) {
                        return true;
                    }
                }
            }
            return false;
        }
        return false;
    }

    /** Hardens the attributes of one element and returns how many addresses of visible content that removed. */
    private static int sanitizeAttributes(Element element, String effectiveContextPath) {
        int removedContent = 0;
        List<String> keysToRemove = new ArrayList<>();
        for (Attribute attr : element.attributes()) {
            String key = attr.getKey();
            String lowerKey = key.toLowerCase(Locale.ROOT);
            if (lowerKey.startsWith("on")) {
                keysToRemove.add(key);
                continue;
            }
            if (URL_ATTRIBUTES.contains(lowerKey)) {
                String rawValue = attr.getValue();
                boolean imageAddress = lowerKey.equals("src") && element.normalName().equals("img");
                if (!isSafeAttributeUrl(rawValue)
                        && !(imageAddress && hasDataPrefix(stripControlAndWhitespace(rawValue), SAFE_IMG_DATA_PREFIXES))) {
                    keysToRemove.add(key);
                    if (CONTENT_ELEMENTS.contains(element.normalName())) {
                        removedContent++;
                    }
                } else {
                    String anchored = anchorSignatureReference(rawValue, effectiveContextPath);
                    if (!anchored.equals(rawValue)) {
                        element.attr(key, anchored);
                    }
                }
            }
        }
        for (String key : keysToRemove) {
            element.removeAttr(key);
        }
        return removedContent;
    }

    private static boolean isSafeAttributeUrl(String rawValue) {
        if (rawValue == null) {
            return true;
        }
        String compact = stripControlAndWhitespace(rawValue);
        if (compact.isEmpty()) {
            return true;
        }
        String lower = compact.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http:") || lower.startsWith("https:")) {
            return true;
        }
        if (lower.startsWith("data:")) {
            return hasDataPrefix(lower, SAFE_DATA_IMAGE_PREFIXES);
        }
        if (hasExplicitScheme(lower)) {
            return false;
        }
        return !lower.startsWith("//");
    }

    private static boolean isSafeIframeUrl(String rawValue) {
        if (rawValue == null) {
            return true;
        }
        String compact = stripControlAndWhitespace(rawValue);
        if (compact.isEmpty()) {
            return true;
        }
        String lower = compact.toLowerCase(Locale.ROOT);
        if (lower.startsWith("data:")) {
            return false;
        }
        if (lower.startsWith("http:") || lower.startsWith("https:")) {
            return true;
        }
        if (hasExplicitScheme(lower)) {
            return false;
        }
        return !lower.startsWith("//");
    }

    private static boolean hasDataPrefix(String compactUri, Set<String> prefixes) {
        for (String prefix : prefixes) {
            if (compactUri.regionMatches(true, 0, prefix, 0, prefix.length())) {
                if (compactUri.length() == prefix.length()) {
                    return true;
                }
                char next = compactUri.charAt(prefix.length());
                if (next == ';' || next == ',') {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean hasExplicitScheme(String lowerCompact) {
        for (int i = 0; i < lowerCompact.length(); i++) {
            char c = lowerCompact.charAt(i);
            if (c == ':') {
                return i > 0;
            }
            if (c == '/' || c == '?' || c == '#') {
                return false;
            }
        }
        return false;
    }

    private static String stripControlAndWhitespace(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c <= 0x20 || c == 0x7F) {
                continue;
            }
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * Anchors bare {@code /imageRenderingServlet}, relative {@code ../imageRenderingServlet},
     * and {@code <effectiveContextPath>/imageRenderingServlet} references onto
     * {@code <effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet}
     * without double-prefixing. A stored-signature address under another application path, as an
     * imported letter keeps it, is anchored too; any other image address there is left as it is.
     */
    private static String anchorSignatureReference(String rawUrl, String effectiveContextPath) {
        String trimmed = rawUrl.trim();
        String targetPrefix = effectiveContextPath + PDF_SIGNATURE_PATH;
        if (matchesPathBoundary(trimmed, LEGACY_IMAGE_RENDER_PATH)) {
            return targetPrefix + trimmed.substring(LEGACY_IMAGE_RENDER_PATH.length());
        }
        if (matchesPathBoundary(trimmed, RELATIVE_LEGACY_IMAGE_RENDER_PATH)) {
            return targetPrefix + trimmed.substring(RELATIVE_LEGACY_IMAGE_RENDER_PATH.length());
        }
        if (!effectiveContextPath.isEmpty()) {
            String ctxLegacy = effectiveContextPath + LEGACY_IMAGE_RENDER_PATH;
            if (matchesPathBoundary(trimmed, ctxLegacy)) {
                return targetPrefix + trimmed.substring(ctxLegacy.length());
            }
        }
        String storedSignature =
                EFormPdfSignatureSplicer.normalizePdfSignatureUrl(trimmed, effectiveContextPath);
        return storedSignature != null ? storedSignature : rawUrl;
    }

    private static boolean matchesPathBoundary(String value, String prefix) {
        if (!value.startsWith(prefix)) {
            return false;
        }
        if (value.length() == prefix.length()) {
            return true;
        }
        char next = value.charAt(prefix.length());
        return next == '?' || next == '#';
    }

    static void configureDocumentOutput(Document document) {
        document.outputSettings()
                .syntax(Document.OutputSettings.Syntax.html)
                .escapeMode(Entities.EscapeMode.xhtml)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false);
    }

    static Document parseHtmlPreservingStructure(String html) {
        Document document = Jsoup.parse(html == null ? "" : html, "", Parser.htmlParser());
        configureDocumentOutput(document);
        return document;
    }

    static boolean hasChildElement(Node node) {
        return node instanceof Element;
    }
}
