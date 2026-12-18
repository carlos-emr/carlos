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
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.apache.logging.log4j.Logger;

/**
 * Facade for composing loopback browser-render eForm PDF HTML documents and normalizing stored
 * signature URLs.
 *
 * @since 2026-12-18
 */
public final class EFormRenderPdfHtmlComposer {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String SIGNATURE_SERVLET_PATH = "/EFormSignatureViewForPdfGenerationServlet";
    private static final String LEGACY_SIGNATURE_SERVLET_PATH = "/imageRenderingServlet";

    private EFormRenderPdfHtmlComposer() {
    }

    /**
     * Canonicalizes a stored eForm signature URL onto
     * {@code <effectiveContextPath>/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=<digits>}.
     *
     * <p>Rejects null/blank inputs, quote/angle/CRLF characters, schemes, hosts, authorities,
     * fragments, foreign context prefixes, and non-numeric signature identifiers.</p>
     *
     * @param rawUrl String stored signature URL candidate
     * @param contextPath String deployment context path
     * @return String canonicalized signature servlet URL, or {@code null} when rejected
     */
    public static String normalizePdfSignatureUrl(String rawUrl, String contextPath) {
        if (rawUrl == null) {
            return null;
        }
        String trimmed = rawUrl.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '"' || ch == '\'' || ch == '<' || ch == '>' || ch == '\r' || ch == '\n') {
                return null;
            }
        }

        String effectiveContextPath = LoopbackRequestGuard.normalizeEffectiveContextPath(contextPath);
        String unescaped = trimmed.replace("&amp;", "&");
        String rewritten = unescaped.replace(LEGACY_SIGNATURE_SERVLET_PATH, SIGNATURE_SERVLET_PATH);

        URI uri;
        try {
            uri = new URI(rewritten);
        } catch (URISyntaxException _) {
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
        String anchoredPath = effectiveContextPath + SIGNATURE_SERVLET_PATH;
        if (path == null || (!SIGNATURE_SERVLET_PATH.equals(path) && !anchoredPath.equals(path))) {
            return null;
        }

        String query = uri.getRawQuery();
        if (query == null || query.isEmpty()) {
            return null;
        }
        String digits = extractFirstNumericSignatureId(query);
        if (digits == null) {
            return null;
        }
        return anchoredPath + "?digitalSignatureId=" + digits;
    }

    /**
     * Extracts referenced APCache keys from HTML or JavaScript source using linear-time scanning.
     *
     * @param html String HTML or JavaScript source
     * @return Set&lt;String&gt; referenced APCache keys
     */
    static Set<String> referencedApCacheKeys(String html) {
        return EFormPdfRenderGrantScanner.referencedApCacheKeys(html);
    }

    /**
     * Executes the ordered 9-step eForm PDF HTML composition pipeline for {@code formDataId}.
     *
     * @param formDataId int saved eForm data identifier
     * @param contextPath String request context path (may be null)
     * @param renderToken RenderToken active browser render token (nullable for session path)
     * @return String composed HTML document
     */
    static String compose(
            int formDataId,
            String contextPath,
            EFormRenderTokenService.RenderToken renderToken) {
        try {
            EForm eForm = new EForm(String.valueOf(formDataId));
            EFormValueDao eFormValueDao = SpringUtils.getBean(EFormValueDao.class);
            List<EFormValue> rawValues = eFormValueDao.findByFormDataId(formDataId);
            List<EFormValue> formValues = rawValues == null ? List.of() : rawValues;
            String effectiveContextPath = LoopbackRequestGuard.normalizeEffectiveContextPath(contextPath);

            // Step 1: Rich Text Letter whole-document replacement & hardening
            for (EFormValue val : formValues) {
                if (val != null && "Letter".equals(val.getVarName())) {
                    String letterDoc = EFormRtlLetterProcessor.buildLetterDocument(
                            val.getVarValue(), effectiveContextPath);
                    eForm.setFormHtml(letterDoc);
                    break;
                }
            }

            // Step 2: Stored HTML presence check
            if (eForm.getFormHtml() == null) {
                throw new IllegalStateException("Saved eForm HTML is null for fdid=" + formDataId);
            }

            // Step 3: Saved-view context & normalization (strictly AFTER Letter replacement)
            eForm.setContextPath(effectiveContextPath);
            eForm.enableRenderNormalization();
            eForm.setFdid(eForm.getFdid());

            // Step 4: Signature image splicing
            String html = EFormPdfDomTransformer.spliceSignatures(
                    eForm.getFormHtml(), formValues, effectiveContextPath);

            // Steps 5 & 6: DOM-scoped URL/marker rewrites & passive renderer view profile
            html = EFormPdfDomTransformer.rewriteDomAndApplyPassiveProfile(html, eForm, effectiveContextPath);

            // Step 7: Legacy measurement history embedding
            EFormRenderTokenService.RenderGrant grant = EFormRenderTokenService.getInstance().peek(renderToken);
            html = LegacyMeasurementHistory.embed(html, eForm, grant != null && grant.allowsMeasurementHistory());

            // Step 8: Render grant population (assets, provider stamps, APCache keys)
            html = EFormPdfRenderGrantScanner.populateGrantsAndResolveProviderStamp(
                    html, eForm, formValues, renderToken);

            // Step 9: Finalization
            eForm.setFormHtml(html);
            eForm.setNowDateTime();
            return eForm.getFormHtml();
        } catch (IllegalStateException e) {
            logger.error("EFORM_PDF_COMPOSITION_FAILED ({}): {}",
                    e.getClass().getName(), RenderLogRedaction.stackSummary(e));
            throw e;
        }
    }

    private static String extractFirstNumericSignatureId(String rawQuery) {
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = pair.substring(0, eq);
            if (!"digitalSignatureId".equals(key)) {
                continue;
            }
            String val = pair.substring(eq + 1);
            if (!val.isEmpty() && isAsciiDigits(val)) {
                return val;
            }
            return null;
        }
        return null;
    }

    private static boolean isAsciiDigits(String val) {
        for (int i = 0; i < val.length(); i++) {
            char ch = val.charAt(i);
            if (ch < '0' || ch > '9') {
                return false;
            }
        }
        return true;
    }
}
