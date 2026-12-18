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

import java.net.URI;
import java.net.URISyntaxException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.SafeEncode;

/**
 * Clean-room signature URL canonicalizer and fail-closed HTML signature splicer for saved eForm
 * PDF composition.
 *
 * @since 2026-12-18
 */
final class EFormPdfSignatureSplicer {

    static final String SIGNATURE_UNRENDERED_MARKER =
            "<div id=\"carlos-signature-unrendered\" style=\"display:none\"></div>";

    private static final String SIGNATURE_VALUE_VAR = "signatureValue";
    private static final String SIGNATURE_SERVLET_PATH = "/EFormSignatureViewForPdfGenerationServlet";
    private static final String LEGACY_IMAGE_SERVLET_PATH = "/imageRenderingServlet";
    private static final String SIGNATURE_PLACEHOLDER = "<div id=\"signatureDisplay\"></div>";

    private static final Pattern SIGNATURE_INIT_BLOCK = Pattern.compile(
            "signatureControl\\s*\\.\\s*initialize\\s*\\(\\s*\\{([^}]*)\\}\\s*\\)",
            Pattern.DOTALL);
    private static final Pattern EFORM_TRUE_PROP = Pattern.compile("\\beform\\s*:\\s*true\\b");
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d+$");

    private EFormPdfSignatureSplicer() {
    }

    /**
     * Splices stored digital signature image markup into {@code eForm} when a non-blank
     * {@code signatureValue} is recorded. Fails closed with {@link IllegalStateException} when
     * signature initialization geometry or URL validation fails; appends
     * {@link #SIGNATURE_UNRENDERED_MARKER} if {@code <div id="signatureDisplay"></div>} is absent.
     *
     * @param eForm target eForm model
     * @param eFormValues stored form values
     * @param contextPath application context path
     */
    static void applySignatureHtml(EForm eForm, List<EFormValue> eFormValues, String contextPath) {
        if (eForm == null || eFormValues == null) {
            return;
        }
        for (EFormValue value : eFormValues) {
            if (value == null || !SIGNATURE_VALUE_VAR.equals(value.getVarName())) {
                continue;
            }
            String storedSignature = value.getVarValue();
            if (storedSignature == null || storedSignature.isBlank()) {
                continue;
            }
            String html = eForm.getFormHtml();
            SignatureGeometry geometry = extractGeometry(html);
            if (geometry == null) {
                throw new IllegalStateException(
                        "Signed eForm is missing valid signatureControl.initialize geometry");
            }
            String normalizedUrl = normalizePdfSignatureUrl(storedSignature, contextPath);
            if (normalizedUrl == null) {
                throw new IllegalStateException("Signed eForm carries an invalid digital signature URL");
            }
            String replacement = buildSignatureImageMarkup(
                    normalizedUrl, geometry.left(), geometry.top(), geometry.width(), geometry.height());
            String updated = html.replace(SIGNATURE_PLACEHOLDER, replacement);
            if (updated.equals(html)) {
                updated = html + SIGNATURE_UNRENDERED_MARKER;
            }
            eForm.setFormHtml(updated);
        }
    }

    /**
     * Canonicalizes a stored signature image URL onto the loopback PDF signature route, accepting
     * only same-app paths carrying a strictly numeric {@code digitalSignatureId}.
     *
     * @param rawUrl raw stored signature URL
     * @param contextPath servlet context path (nullable)
     * @return canonical {@code <path>?digitalSignatureId=<digits>} URL, or {@code null} when rejected
     */
    static String normalizePdfSignatureUrl(String rawUrl, String contextPath) {
        if (rawUrl == null) {
            return null;
        }
        String candidate = rawUrl.trim().replace(LEGACY_IMAGE_SERVLET_PATH, SIGNATURE_SERVLET_PATH);
        if (candidate.isEmpty() || containsUnsafeHtmlAttributeCharacters(candidate)) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(candidate);
        } catch (URISyntaxException e) {
            return null;
        }
        if (uri.isOpaque()
                || uri.getScheme() != null
                || uri.getHost() != null
                || uri.getRawAuthority() != null
                || uri.getFragment() != null) {
            return null;
        }

        String path = uri.getPath();
        String normalizedCtx = normalizeContextPath(contextPath);
        String expectedCtxPath = normalizedCtx + SIGNATURE_SERVLET_PATH;
        if (path == null || (!SIGNATURE_SERVLET_PATH.equals(path) && !expectedCtxPath.equals(path))) {
            return null;
        }

        String signatureId = extractDigitsQueryParam(uri.getRawQuery(), "digitalSignatureId");
        if (signatureId == null) {
            return null;
        }
        return path + "?digitalSignatureId=" + signatureId;
    }

    static String buildSignatureImageMarkup(
            String signatureUrl, String left, String top, String width, String height) {
        return "<div id=\"signatureDisplay\"><img src=\""
                + SafeEncode.forHtmlAttribute(signatureUrl)
                + "\" style=\"position:absolute;left:" + left
                + ";top:" + top
                + ";width:" + width
                + ";height:" + height
                + ";\" /> </div>";
    }

    static boolean containsUnsafeHtmlAttributeCharacters(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\'' || c == '<' || c == '>' || c == '\r' || c == '\n') {
                return true;
            }
        }
        return false;
    }

    static String normalizeContextPath(String contextPath) {
        if (contextPath == null) {
            return "";
        }
        String trimmed = contextPath.trim();
        if (trimmed.isEmpty() || "/".equals(trimmed)) {
            return "";
        }
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.startsWith("/") ? trimmed : "/" + trimmed;
    }

    static String extractDigitsQueryParam(String rawQuery, String parameterName) {
        if (rawQuery == null || rawQuery.isEmpty() || parameterName == null) {
            return null;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = pair.substring(0, eq);
            if (parameterName.equals(key)) {
                String val = pair.substring(eq + 1);
                return DIGITS_ONLY.matcher(val).matches() ? val : null;
            }
        }
        return null;
    }

    private static SignatureGeometry extractGeometry(String html) {
        if (html == null) {
            return null;
        }
        Matcher blockMatcher = SIGNATURE_INIT_BLOCK.matcher(html);
        while (blockMatcher.find()) {
            String body = blockMatcher.group(1);
            if (!EFORM_TRUE_PROP.matcher(body).find()) {
                continue;
            }
            String height = extractNumericProperty(body, "height");
            String width = extractNumericProperty(body, "width");
            String top = extractNumericProperty(body, "top");
            String left = extractNumericProperty(body, "left");
            if (height != null && width != null && top != null && left != null) {
                return new SignatureGeometry(left, top, width, height);
            }
        }
        return null;
    }

    private static String extractNumericProperty(String blockBody, String propertyName) {
        Pattern propPattern = Pattern.compile("\\b" + propertyName + "\\s*:\\s*([0-9]+)\\b");
        Matcher matcher = propPattern.matcher(blockBody);
        return matcher.find() ? matcher.group(1) : null;
    }

    private record SignatureGeometry(String left, String top, String width, String height) {
    }
}
