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
import java.util.regex.Pattern;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;

/**
 * Clean-room processor for Rich Text Letter ({@code Letter}) whole-document replacement,
 * single-pass {@code saveRTL()} HTML entity decoding, DOM attribute hardening, and print
 * margin wrapping for the eForm browser PDF pipeline.
 *
 * @since 2026-12-18
 */
final class EFormPdfLetterProcessor {

    static final String DEFAULT_LETTER_PAGE_MARGIN = "2cm";
    private static final String LETTER_VAR_NAME = "Letter";
    private static final String MARGIN_PROPERTY = "eform_rtl_letter_page_margin";
    private static final String CSS_LENGTH_TOKEN = "(?:0|\\d{1,3}(?:\\.\\d{1,3})?(?:cm|mm|in|pt|pc|px|em|rem|%))";
    private static final Pattern VALID_CSS_MARGIN = Pattern.compile(
            "^" + CSS_LENGTH_TOKEN + "(?:\\s+" + CSS_LENGTH_TOKEN + "){0,3}$");

    private static final Pattern ASCII_EVENT_HANDLER_ATTR = Pattern.compile("^on.*", Pattern.CASE_INSENSITIVE);
    private static final Pattern ASCII_URL_ATTR = Pattern.compile("^(?:href|src|action)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern STRIP_WHITESPACE_AND_NUL = Pattern.compile("[\\s\\u0000]+");
    private static final Pattern ASCII_JAVASCRIPT_SCHEME = Pattern.compile("^javascript:", Pattern.CASE_INSENSITIVE);

    private EFormPdfLetterProcessor() {
    }

    /**
     * Replaces {@code eForm}'s HTML with the decoded, hardened, print-wrapped Rich Text Letter
     * when a stored {@code Letter} value is present.
     *
     * @param eForm target eForm model
     * @param eFormValues stored form values
     */
    static void applyLetterHtml(EForm eForm, List<EFormValue> eFormValues) {
        if (eForm == null || eFormValues == null) {
            return;
        }
        for (EFormValue value : eFormValues) {
            if (value != null && LETTER_VAR_NAME.equals(value.getVarName())) {
                String decoded = decodeStoredLetter(value.getVarValue());
                String hardened = hardenLetterHtml(decoded);
                eForm.setFormHtml(wrapLetterHtmlForPrint(hardened));
                return;
            }
        }
    }

    /**
     * Reverses {@code saveRTL()} HTML entity encoding in exact single-pass order so {@code &amp;}
     * is decoded last and literal {@code &amp;lt;} survives as {@code &lt;}.
     *
     * @param storedValue encoded Rich Text Letter value (nullable)
     * @return decoded HTML fragment, never {@code null}
     */
    static String decodeStoredLetter(String storedValue) {
        if (storedValue == null) {
            return "";
        }
        return storedValue
                .replace("&#39;", "'")
                .replace("&gt;", ">")
                .replace("&lt;", "<")
                .replace("&quot;", "\"")
                .replace("&amp;", "&");
    }

    /**
     * Strips inline ASCII {@code on*} event handler attributes and {@code javascript:} URLs from
     * {@code href}/{@code src}/{@code action} attributes while preserving {@code <script>}
     * elements required for signature geometry and clinic image fixups.
     *
     * @param letterHtml decoded letter body fragment
     * @return hardened HTML fragment
     */
    static String hardenLetterHtml(String letterHtml) {
        if (letterHtml == null) {
            return "";
        }
        Document fragment = Jsoup.parseBodyFragment(letterHtml);
        configureDocumentOutput(fragment);

        for (Element element : fragment.body().getAllElements()) {
            if (element == fragment.body()) {
                continue;
            }
            List<String> attributesToRemove = new ArrayList<>();
            for (Attribute attribute : element.attributes()) {
                String key = attribute.getKey();
                if (ASCII_EVENT_HANDLER_ATTR.matcher(key).matches()) {
                    attributesToRemove.add(key);
                } else if (ASCII_URL_ATTR.matcher(key).matches()) {
                    String normalized = STRIP_WHITESPACE_AND_NUL.matcher(attribute.getValue()).replaceAll("");
                    if (ASCII_JAVASCRIPT_SCHEME.matcher(normalized).find()) {
                        attributesToRemove.add(key);
                    }
                }
            }
            for (String key : attributesToRemove) {
                element.removeAttr(key);
            }
        }
        return fragment.body().html();
    }

    /**
     * Wraps a hardened Rich Text Letter body in a complete HTML print document with validated
     * {@code @page} margin rules and signature servlet path rewriting.
     *
     * @param letterHtml hardened letter HTML fragment
     * @return complete HTML document ready for PDF rendering
     */
    static String wrapLetterHtmlForPrint(String letterHtml) {
        String body = (letterHtml == null ? "" : letterHtml)
                .replace("/imageRenderingServlet", "/EFormSignatureViewForPdfGenerationServlet");
        String margin = letterPageMargin();
        return "<html><head>"
                + "<meta http-equiv=\"Content-Type\" content=\"text/html; charset=UTF-8\">"
                + "<style type=\"text/css\" media=\"print\">"
                + "* { color: #000000; }"
                + ".DoNotPrint { display: none; }"
                + "@page { margin: " + margin + "; }"
                + "</style>"
                + "</head>"
                + "<body data-carlos-page-margin=\"" + margin + "\" style='width:640px;'>"
                + body
                + "</body></html>";
    }

    /**
     * Reads and validates {@code eform_rtl_letter_page_margin}, falling back to
     * {@value #DEFAULT_LETTER_PAGE_MARGIN} when unset or invalid.
     *
     * @return validated CSS margin value
     */
    static String letterPageMargin() {
        String configured = CarlosProperties.getInstance().getProperty(MARGIN_PROPERTY);
        if (configured == null) {
            return DEFAULT_LETTER_PAGE_MARGIN;
        }
        String trimmed = configured.trim();
        if (VALID_CSS_MARGIN.matcher(trimmed).matches()) {
            return trimmed;
        }
        return DEFAULT_LETTER_PAGE_MARGIN;
    }

    static void configureDocumentOutput(Document document) {
        document.outputSettings()
                .syntax(Document.OutputSettings.Syntax.html)
                .escapeMode(Entities.EscapeMode.xhtml)
                .charset(StandardCharsets.UTF_8)
                .prettyPrint(false);
    }
}
