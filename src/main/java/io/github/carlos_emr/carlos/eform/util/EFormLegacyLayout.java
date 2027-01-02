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

import io.github.carlos_emr.carlos.commn.dao.EFormDao;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import org.jsoup.nodes.DataNode;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.springframework.core.io.ClassPathResource;

/**
 * Restores OSCAR 19 field geometry for a template authored without a document type.
 * Apply only to a display copy or the PDF DOM, never to the HTML used to save values.
 */
public final class EFormLegacyLayout {
    private static final String LAYER = loadLayer();
    public static final String CSS_FLAG = "carlosQuirks";
    private static final int MAX_CSS_BYTES = 2 * 1024 * 1024;

    private EFormLegacyLayout() {
    }

    private static String loadLayer() {
        try {
            return new ClassPathResource("eform/legacy-layout.css").getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * The blank template is the authority even when a saved instance has a synthetic doctype.
     *
     * @param fid      String the template identifier
     * @param eFormDao EFormDao used to load the template
     * @return String the stored template HTML, or {@code null} when absent
     */
    public static String templateHtml(String fid, EFormDao eFormDao) {
        if (fid == null || fid.isBlank()) {
            return null;
        }
        var template = eFormDao.findById(ConversionUtils.fromIntString(fid));
        return template == null ? null : template.getFormHtml();
    }

    /** Matches the decision made before jsoup normalizes the template. */
    public static boolean needsLayer(String template) {
        return template != null && !template.isBlank() && !ConvertToEdoc.startsWithDoctype(template);
    }

    /** Change only CSS, never text, script bodies or form values. Asset routes have already been resolved. */
    public static void apply(Document document) {
        for (Element element : document.select("[style]")) {
            element.attr("style", addPixels(element.attr("style")));
        }
        for (Element style : document.select("style:not([type]), style[type=text/css]")) {
            for (DataNode data : style.dataNodes()) {
                data.setWholeData(addPixels(data.getWholeData()));
            }
        }
        for (Element link : document.select("link[rel][href]:not([integrity])")) {
            String href = link.attr("href").trim();
            if (EFormAssetReferences.isStylesheetRelation(link.attr("rel")) && FORM_STYLESHEET.matcher(href).matches()) {
                int fragment = href.indexOf('#');
                int end = fragment < 0 ? href.length() : fragment;
                link.attr("href", href.substring(0, end) + "&" + CSS_FLAG + "=1" + href.substring(end));
            }
        }
        document.head().prependElement("style").id("carlos-quirks-emulation").appendChild(new DataNode(LAYER));
    }

    // Limit the flag to eForm asset handlers, leaving the toolbar, bundled libraries and external URLs alone.
    private static final Pattern FORM_STYLESHEET = Pattern.compile(
            "(?:"
                    + "(?:\\./)?displayImage(?:\\.do)?"
                    + "|\\.\\./eform/displayImage(?:\\.do)?"
                    + "|/(?!/)(?:[^?#:]*?/)?(?:eform/displayImage(?:\\.do)?|EFormImageViewForPdfGenerationServlet)"
                    + ")\\?imagefile=[^&#]+\\.css(?:[&#].*)?", Pattern.CASE_INSENSITIVE);

    /**
     * Keep the same asset authorization, base URL and encoding as an ordinary stylesheet.
     * ISO-8859-1 maps bytes one-to-one, so inserting ASCII px does not transcode clinic text.
     */
    public static void transferAsset(InputStream input, OutputStream output, String contentType, String flag)
            throws IOException {
        if ("text/css".equals(contentType) && "1".equals(flag)) {
            byte[] bytes = input.readNBytes(MAX_CSS_BYTES + 1);
            if (bytes.length <= MAX_CSS_BYTES) {
                String css = new String(bytes, StandardCharsets.ISO_8859_1);
                output.write(addPixels(css).getBytes(StandardCharsets.ISO_8859_1));
                return;
            }
            output.write(bytes);
        }
        input.transferTo(output);
    }

    private static final Pattern LENGTH = Pattern.compile(
            "(?:left|top|right|bottom|(?:min-|max-)?(?:width|height)|font-size|letter-spacing|word-spacing|"
                    + "text-indent|vertical-align|(?:margin|padding)(?:-(?:top|right|bottom|left))?"
                    + "|border(?:-(?:top|right|bottom|left))?-width|border-spacing|background-position)", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER = Pattern.compile("[+-]?(?:[0-9]++(?:\\.[0-9]++)?|\\.[0-9]++)");

    /** Walk declaration boundaries outside strings, comments and functions (including data URLs). */
    static String addPixels(String css) {
        StringBuilder result = new StringBuilder(css.length());
        int start = 0;
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < css.length(); i++) {
            char ch = css.charAt(i);
            if (ch == '\\') {
                i++;
            } else if (quote != 0) {
                if (ch == quote) {
                    quote = 0;
                }
            } else if (ch == '\'' || ch == '"') {
                quote = ch;
            } else if (css.startsWith("/*", i)) {
                int end = css.indexOf("*/", i + 2);
                if (end < 0) {
                    return result.append(css, start, css.length()).toString();
                }
                if (onlyWhitespace(css, start, i)) {
                    result.append(css, start, end + 2);
                    start = end + 2;
                }
                i = end + 1;
            } else if (ch == '(') {
                depth++;
            } else if (ch == ')' && depth > 0) {
                depth--;
            } else if (depth == 0 && (ch == ';' || ch == '{' || ch == '}')) {
                String part = css.substring(start, i);
                result.append(ch == '{' ? part : declaration(part)).append(ch);
                start = i + 1;
            }
        }
        return result.append(declaration(css.substring(start))).toString();
    }

    private static boolean onlyWhitespace(String css, int start, int end) {
        for (int i = start; i < end; i++) {
            if (!Character.isWhitespace(css.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static String declaration(String text) {
        int colon = text.indexOf(':');
        if (colon < 0 || !LENGTH.matcher(text.substring(0, colon).trim()).matches()) {
            return text;
        }
        StringBuilder result = new StringBuilder(text.substring(0, colon + 1));
        int i = colon + 1;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch == '!') {
                return result.append(text, i, text.length()).toString();
            }
            if (Character.isWhitespace(ch)) {
                result.append(ch);
                i++;
                continue;
            }
            int start = i;
            while (i < text.length() && !Character.isWhitespace(text.charAt(i)) && text.charAt(i) != '!') {
                i++;
            }
            String token = text.substring(start, i);
            if (token.contains("(") || token.contains("/*") || token.contains("'") || token.contains("\"")) {
                return text;
            }
            result.append(token);
            if (NUMBER.matcher(token).matches() && Double.parseDouble(token) != 0) {
                result.append("px");
            }
        }
        return result.toString();
    }
}
