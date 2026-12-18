/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form;

import java.util.Properties;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Context-aware output encoding helpers for legacy clinical form {@link Properties} maps.
 *
 * <p>Clinical form JSPs backed by {@link FrmRecord} populate a {@link Properties} map
 * containing patient demographics and saved clinical entries. Rendering those values raw via
 * {@code <%= props.getProperty(...) %>} creates stored XSS across HTML text, HTML attribute,
 * and JavaScript string contexts.</p>
 *
 * <p>Every method delegates to {@link SafeEncode} so {@code null} properties maps, missing keys,
 * and {@code null} defaults coalesce to an empty string rather than rendering literal
 * {@code "null"}.</p>
 *
 * @see SafeEncode
 * @since 2026-12-06
 */
public final class FormPropertyEncoder {

    private FormPropertyEncoder() {
        // static-only utility
    }

    private static String rawProperty(Properties props, String key, String defaultValue) {
        String fallback = defaultValue == null ? "" : defaultValue;
        if (props == null || key == null) {
            return fallback;
        }
        String value = props.getProperty(key);
        return value != null ? value : fallback;
    }

    /**
     * Reads a clinical form property and encodes it for HTML element content (e.g. {@code <td>},
     * {@code <span>}, or {@code <textarea>} bodies).
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @return String HTML-content-encoded value, or {@code ""} when absent
     */
    public static String propHtml(Properties props, String key) {
        return propHtml(props, key, "");
    }

    /**
     * Reads a clinical form property with a fallback default and encodes it for HTML element content.
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @param defaultValue String fallback value when absent (may be {@code null})
     * @return String HTML-content-encoded value
     */
    public static String propHtml(Properties props, String key, String defaultValue) {
        return SafeEncode.forHtmlContent(rawProperty(props, key, defaultValue));
    }

    /**
     * Reads a clinical form property and encodes it for a quoted HTML attribute value
     * (e.g. {@code value="..."}).
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @return String HTML-attribute-encoded value, or {@code ""} when absent
     */
    public static String propAttr(Properties props, String key) {
        return propAttr(props, key, "");
    }

    /**
     * Reads a clinical form property with a fallback default and encodes it for a quoted HTML
     * attribute value.
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @param defaultValue String fallback value when absent (may be {@code null})
     * @return String HTML-attribute-encoded value
     */
    public static String propAttr(Properties props, String key, String defaultValue) {
        return SafeEncode.forHtmlAttribute(rawProperty(props, key, defaultValue));
    }

    /**
     * Reads a clinical form property and encodes it for a JavaScript string literal inside a
     * {@code <script>} block.
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @return String JavaScript-block-encoded value, or {@code ""} when absent
     */
    public static String propJs(Properties props, String key) {
        return propJs(props, key, "");
    }

    /**
     * Reads a clinical form property with a fallback default and encodes it for a JavaScript
     * string literal inside a {@code <script>} block.
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @param defaultValue String fallback value when absent (may be {@code null})
     * @return String JavaScript-block-encoded value
     */
    public static String propJs(Properties props, String key, String defaultValue) {
        return SafeEncode.forJavaScriptBlock(rawProperty(props, key, defaultValue));
    }

    /**
     * Reads a clinical form property and encodes it for a JavaScript string literal inside an HTML
     * event attribute (e.g. {@code onclick="fn('...')"}).
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @return String JavaScript-attribute-encoded value, or {@code ""} when absent
     */
    public static String propJsAttr(Properties props, String key) {
        return propJsAttr(props, key, "");
    }

    /**
     * Reads a clinical form property with a fallback default and encodes it for a JavaScript
     * string literal inside an HTML event attribute.
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @param defaultValue String fallback value when absent (may be {@code null})
     * @return String JavaScript-attribute-encoded value
     */
    public static String propJsAttr(Properties props, String key, String defaultValue) {
        return SafeEncode.forJavaScriptAttribute(rawProperty(props, key, defaultValue));
    }

    /**
     * Returns the constant HTML boolean attribute {@code "checked"} only when the stored legacy
     * checkbox property represents a checked state ({@code "checked"}, {@code "checked=\"checked\""},
     * {@code "on"}, {@code "true"}, or {@code "1"}), and {@code ""} otherwise. {@code "on"} is what
     * {@code FrmRecordHelp} loads for a ticked boolean column and what a browser posts for a
     * checkbox without a value attribute; {@code "off"} is its unticked counterpart.
     *
     * @param props Properties the form record properties (may be {@code null})
     * @param key String the property key (may be {@code null})
     * @return String {@code "checked"} or {@code ""}
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public static String propChecked(Properties props, String key) {
        String raw = rawProperty(props, key, "").trim();
        if ("checked".equalsIgnoreCase(raw)
                || "checked=\"checked\"".equalsIgnoreCase(raw)
                || "checked='checked'".equalsIgnoreCase(raw)
                || "on".equalsIgnoreCase(raw)
                || "true".equalsIgnoreCase(raw)
                || "1".equals(raw)) {
            return "checked";
        }
        return "";
    }
}
