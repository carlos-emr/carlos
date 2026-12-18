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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.util;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import io.github.carlos_emr.CarlosProperties;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;

/**
 * Decodes, hardens, anchors, and wraps saved Rich Text Letter ({@code Letter}) eForm bodies
 * into complete print-ready HTML documents for loopback PDF rendering.
 *
 * @since 2026-12-18
 */
final class EFormRtlLetterProcessor {

    static final String DEFAULT_PAGE_MARGIN = "2cm";
    private static final String PAGE_MARGIN_PROPERTY = "eform_rtl_letter_page_margin";
    private static final Pattern CSS_LENGTH_TOKEN =
            Pattern.compile("^(?:0|[0-9]{1,3}(?:\\.[0-9]{1,3})?(?:cm|mm|in|pt|pc|px|em|rem|%))$");
    private static final Set<String> URL_BEARING_ATTRS = Set.of(
            "href", "src", "action", "formaction", "xlink:href", "poster", "data");

    private EFormRtlLetterProcessor() {
    }

    /**
     * Reverses {@code saveRTL()} HTML entity encoding in exact single-pass order so {@code &amp;}
     * decodes last, preserving literal {@code &amp;lt;} as {@code &lt;}.
     *
     * @param encoded String stored Rich Text Letter value
     * @return String decoded HTML fragment (empty string if null)
     */
    static String reverseSaveRtlEntities(String encoded) {
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        return encoded
                .replace("&#39;", "'")
                .replace("&gt;", ">")
                .replace("&lt;", "<")
                .replace("&quot;", "\"")
                .replace("&amp;", "&");
    }

    /**
     * Processes a stored {@code Letter} value into a hardened, wrapped HTML document.
     *
     * @param rawLetterValue String raw {@code EFormValue} text for {@code varName="Letter"}
     * @param effectiveContextPath String normalized context path ({@code ""} or {@code "/ctx"})
     * @return String complete HTML document ready for downstream PDF composition steps
     */
    static String buildLetterDocument(String rawLetterValue, String effectiveContextPath) {
        String decoded = reverseSaveRtlEntities(rawLetterValue);
        String hardenedBody = hardenFragment(decoded);
        String anchoredBody = anchorSignatureReferences(hardenedBody, effectiveContextPath);
        String margin = resolveValidatedPageMargin();

        return "<html><head><meta charset=\"UTF-8\">"
                + "<style>* { color: #000000; }.DoNotPrint { display: none; }@page { margin: "
                + margin
                + "; }</style></head>"
                + "<body data-carlos-page-margin=\"" + margin + "\" style='width:640px;'>"
                + anchoredBody
                + "</body></html>";
    }

    static String hardenFragment(String decodedFragment) {
        if (decodedFragment == null || decodedFragment.isBlank()) {
            return "";
        }
        Document doc = Jsoup.parseBodyFragment(decodedFragment);
        doc.outputSettings()
                .syntax(Document.OutputSettings.Syntax.html)
                .escapeMode(Entities.EscapeMode.xhtml)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false);

        List<Element> toRemove = new ArrayList<>();
        for (Element el : doc.body().getAllElements()) {
            if (el == doc.body()) {
                continue;
            }
            String tag = el.tagName().toLowerCase(Locale.ROOT);
            if ("base".equals(tag)
                    || "object".equals(tag)
                    || "embed".equals(tag)
                    || "animate".equals(tag)
                    || "set".equals(tag)) {
                toRemove.add(el);
                continue;
            }
            if ("meta".equals(tag) && "refresh".equalsIgnoreCase(el.attr("http-equiv").trim())) {
                toRemove.add(el);
                continue;
            }
            if ("iframe".equals(tag)) {
                if (el.hasAttr("srcdoc")) {
                    toRemove.add(el);
                    continue;
                }
                String iframeSrc = el.attr("src");
                if (!iframeSrc.isEmpty() && !isSafeUrl(iframeSrc, false)) {
                    toRemove.add(el);
                    continue;
                }
            }

            List<String> attrsToRemove = new ArrayList<>();
            for (Attribute attr : el.attributes()) {
                String key = attr.getKey();
                String lowerKey = key.toLowerCase(Locale.ROOT);
                if (lowerKey.startsWith("on")) {
                    attrsToRemove.add(key);
                } else if (URL_BEARING_ATTRS.contains(lowerKey)) {
                    boolean allowPassiveImageData = "src".equals(lowerKey) && "img".equals(tag);
                    if (!isSafeUrl(attr.getValue(), allowPassiveImageData)) {
                        attrsToRemove.add(key);
                    }
                }
            }
            for (String attrName : attrsToRemove) {
                el.removeAttr(attrName);
            }
        }
        for (Element el : toRemove) {
            el.remove();
        }
        return doc.body().html();
    }

    static boolean isSafeUrl(String rawUrl, boolean allowPassiveDataImage) {
        if (rawUrl == null) {
            return true;
        }
        StringBuilder stripped = new StringBuilder(rawUrl.length());
        for (int i = 0; i < rawUrl.length(); i++) {
            char ch = rawUrl.charAt(i);
            if (ch <= 0x20 || ch == '\t' || ch == '\r' || ch == '\n') {
                continue;
            }
            stripped.append(ch);
        }
        String cleaned = stripped.toString();
        if (cleaned.isEmpty()) {
            return true;
        }
        String lower = cleaned.toLowerCase(Locale.ROOT);
        int colon = lower.indexOf(':');
        if (colon < 0) {
            return true;
        }
        // Check if colon appears after a path/query/fragment delimiter (meaning relative URL)
        for (int i = 0; i < colon; i++) {
            char ch = lower.charAt(i);
            if (ch == '/' || ch == '?' || ch == '#') {
                return true;
            }
        }
        String scheme = lower.substring(0, colon);
        if ("http".equals(scheme) || "https".equals(scheme)) {
            return true;
        }
        if ("data".equals(scheme) && allowPassiveDataImage) {
            return lower.startsWith("data:image/") && !lower.startsWith("data:image/svg");
        }
        return false;
    }

    static String anchorSignatureReferences(String html, String effectiveContextPath) {
        if (html == null || html.isEmpty() || !html.contains("/imageRenderingServlet")) {
            return html == null ? "" : html;
        }
        String ctx = effectiveContextPath == null ? "" : effectiveContextPath;
        String target = ctx + "/EFormSignatureViewForPdfGenerationServlet";
        String legacyWithCtx = ctx.isEmpty() ? null : ctx + "/imageRenderingServlet";

        StringBuilder out = new StringBuilder(html.length() + 64);
        int i = 0;
        int len = html.length();
        while (i < len) {
            if (legacyWithCtx != null && html.startsWith(legacyWithCtx, i)) {
                out.append(target);
                i += legacyWithCtx.length();
                continue;
            }
            if (html.startsWith("/imageRenderingServlet", i)) {
                // Only anchor bare "/imageRenderingServlet" (not preceded by a path-segment char like "/oscar")
                boolean precededBySegmentChar = i > 0 && isPathSegmentChar(html.charAt(i - 1));
                if (!precededBySegmentChar) {
                    out.append(target);
                    i += "/imageRenderingServlet".length();
                    continue;
                }
            }
            out.append(html.charAt(i));
            i++;
        }
        return out.toString();
    }

    private static boolean isPathSegmentChar(char ch) {
        return (ch >= 'a' && ch <= 'z')
                || (ch >= 'A' && ch <= 'Z')
                || (ch >= '0' && ch <= '9')
                || ch == '_' || ch == '-' || ch == '.';
    }

    static String resolveValidatedPageMargin() {
        return validatePageMargin(CarlosProperties.getInstance().getProperty(PAGE_MARGIN_PROPERTY));
    }

    static String validatePageMargin(String raw) {
        if (raw == null) {
            return DEFAULT_PAGE_MARGIN;
        }
        String collapsed = collapseWhitespace(raw.trim());
        if (collapsed.isEmpty()) {
            return DEFAULT_PAGE_MARGIN;
        }
        String[] parts = collapsed.split(" ");
        if (parts.length < 1 || parts.length > 4) {
            return DEFAULT_PAGE_MARGIN;
        }
        for (String part : parts) {
            if (!CSS_LENGTH_TOKEN.matcher(part).matches()) {
                return DEFAULT_PAGE_MARGIN;
            }
        }
        return collapsed;
    }

    private static String collapseWhitespace(String input) {
        StringBuilder sb = new StringBuilder(input.length());
        boolean inWhitespace = false;
        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (Character.isWhitespace(ch)) {
                if (!inWhitespace) {
                    sb.append(' ');
                    inWhitespace = true;
                }
            } else {
                sb.append(ch);
                inWhitespace = false;
            }
        }
        return sb.toString();
    }
}
