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

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room Tier B static facade orchestrating saved eForm HTML composition for loopback
 * headless-browser PDF generation.
 *
 * <p>Delegates each pipeline stage to focused CARLOS collaborators:
 * {@link EFormPdfLetterProcessor}, {@link EFormPdfSignatureSplicer},
 * {@link EFormPdfViewProfileTransformer}, and {@link EFormPdfAssetRewriterAndGrantScanner}.</p>
 *
 * @since 2026-12-18
 */
public final class EFormRenderPdfHtmlComposer {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int MAX_AP_CACHE_KEYS = 128;

    static final String DEFAULT_LETTER_PAGE_MARGIN = EFormPdfLetterProcessor.DEFAULT_LETTER_PAGE_MARGIN;
    static final String PROVIDER_STAMP_MISSING_MARKER =
            EFormPdfAssetRewriterAndGrantScanner.PROVIDER_STAMP_MISSING_MARKER;
    static final String SIGNATURE_UNRENDERED_MARKER = EFormPdfSignatureSplicer.SIGNATURE_UNRENDERED_MARKER;

    private EFormRenderPdfHtmlComposer() {
    }

    /**
     * Loads a saved eForm by {@code formDataId} and builds the hardened, render-ready HTML
     * document, populating render-grant assets and APCache keys when {@code renderToken} is active.
     *
     * @param formDataId saved {@code eform_data} primary key
     * @param contextPath application servlet context path
     * @param renderToken optional browser-render capability token
     * @return composed HTML document for headless browser capture
     */
    public static String buildPdfHtmlForFdid(
            int formDataId,
            String contextPath,
            EFormRenderTokenService.RenderToken renderToken) {
        try {
            EForm eForm = new EForm(String.valueOf(formDataId));
            EFormValueDao valueDao = SpringUtils.getBean(EFormValueDao.class);
            List<EFormValue> rawValues = valueDao == null ? null : valueDao.findByFormDataId(formDataId);
            List<EFormValue> values = rawValues == null ? Collections.emptyList() : rawValues;
            String projectHome = CarlosProperties.getInstance().getProperty("project_home");
            if (projectHome == null) {
                projectHome = "";
            }
            return buildPdfHtml(eForm, values, contextPath, projectHome, renderToken);
        } catch (IllegalStateException e) {
            logger.error("EFORM_PDF_COMPOSITION_FAILED: fdid={} reason={}",
                    formDataId, RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())));
            throw e;
        }
    }

    static String buildPdfHtml(
            EForm eForm,
            List<EFormValue> eFormValues,
            String contextPath,
            String projectHome,
            EFormRenderTokenService.RenderToken renderToken) {
        try {
            List<EFormValue> values = eFormValues == null ? Collections.emptyList() : eFormValues;

            // Step 1: Rich Text Letter whole-document replacement (must precede Step 3 normalization).
            EFormPdfLetterProcessor.applyLetterHtml(eForm, values);

            // Step 2: Stored HTML presence check.
            if (eForm == null || eForm.getFormHtml() == null) {
                throw new IllegalStateException("Saved eForm HTML is unavailable for PDF composition");
            }

            // Step 3: Saved-view context & normalization strictly after Letter replacement.
            eForm.setContextPath(contextPath);
            eForm.enableRenderNormalization();
            eForm.setFdid(eForm.getFdid());

            // Step 4: Fail-closed signature image splicing.
            EFormPdfSignatureSplicer.applySignatureHtml(eForm, values, contextPath);

            // Step 5: Passive renderer view profile & stripped-editor JS shim.
            EFormPdfViewProfileTransformer.applyRendererViewProfile(eForm, contextPath, eForm.getFdid());

            // Step 6: .do-first legacy URL & attribute-only image marker rewrites.
            String html = EFormPdfAssetRewriterAndGrantScanner.rewriteLegacyUrlsAndMarkers(
                    eForm, contextPath, projectHome);

            // Step 7: Legacy measurement history embedding (never broadens AP keys).
            EFormRenderTokenService.RenderGrant renderGrant =
                    EFormRenderTokenService.getInstance().peek(renderToken);
            boolean measurementsAllowed = renderGrant != null && renderGrant.allowsMeasurementHistory();
            html = LegacyMeasurementHistory.embed(html, eForm, measurementsAllowed);

            // Step 8: Render grant population (assets, provider signature stamps, APCache keys).
            Set<String> authorizedAssets = new LinkedHashSet<>(referencedImageFiles(html));
            Set<String> stampFiles = runtimeSignatureStampFiles(html, eForm, values);
            if (!stampFiles.isEmpty()) {
                Set<String> presentStamps = existingImageFiles(stampFiles);
                if (presentStamps.isEmpty()) {
                    html = markProviderStampMissing(html);
                } else {
                    authorizedAssets.addAll(presentStamps);
                }
            }
            EFormRenderTokenService.getInstance().authorizeAssets(renderToken, authorizedAssets);

            Set<String> apKeys = new LinkedHashSet<>(referencedApCacheKeys(html));
            for (String scriptKey : referencedClinicScriptApCacheKeys(html)) {
                if (apKeys.size() >= MAX_AP_CACHE_KEYS) {
                    break;
                }
                apKeys.add(scriptKey);
            }
            EFormRenderTokenService.getInstance().authorizeApKeys(renderToken, apKeys);

            // Step 9: Finalization.
            eForm.setFormHtml(html);
            eForm.setNowDateTime();
            return eForm.getFormHtml();
        } catch (IllegalStateException e) {
            logger.error("EFORM_PDF_COMPOSITION_FAILED: reason={}",
                    RenderLogRedaction.redactUrls(String.valueOf(e.getMessage())));
            throw e;
        }
    }

    public static String normalizePdfSignatureUrl(String rawUrl, String contextPath) {
        return EFormPdfSignatureSplicer.normalizePdfSignatureUrl(rawUrl, contextPath);
    }

    static Set<String> runtimeSignatureStampFiles(String html, EForm eForm, List<EFormValue> eFormValues) {
        return EFormPdfAssetRewriterAndGrantScanner.runtimeSignatureStampFiles(html, eForm, eFormValues);
    }

    static Set<String> existingImageFiles(Set<String> fileNames) {
        return EFormPdfAssetRewriterAndGrantScanner.existingImageFiles(fileNames);
    }

    static String markProviderStampMissing(String html) {
        return EFormPdfAssetRewriterAndGrantScanner.markProviderStampMissing(html);
    }

    static Set<String> referencedImageFiles(String html) {
        return EFormPdfAssetRewriterAndGrantScanner.referencedImageFiles(html);
    }

    static Set<String> referencedApCacheKeys(String html) {
        return EFormPdfAssetRewriterAndGrantScanner.referencedApCacheKeys(html);
    }

    static Set<String> referencedClinicScriptApCacheKeys(String html) {
        return EFormPdfAssetRewriterAndGrantScanner.referencedClinicScriptApCacheKeys(html);
    }

    static String wrapLetterHtmlForPrint(String letterHtml) {
        return EFormPdfLetterProcessor.wrapLetterHtmlForPrint(letterHtml);
    }

    static String letterPageMargin() {
        return EFormPdfLetterProcessor.letterPageMargin();
    }

    static String decodeStoredLetter(String storedValue) {
        return EFormPdfLetterProcessor.decodeStoredLetter(storedValue);
    }

    static String hardenLetterHtml(String letterHtml) {
        return EFormPdfLetterProcessor.hardenLetterHtml(letterHtml);
    }

    static void applyRendererViewProfile(EForm eForm, String contextPath, String formDataId) {
        EFormPdfViewProfileTransformer.applyRendererViewProfile(eForm, contextPath, formDataId);
    }

    static String buildSignatureImageMarkup(
            String signatureUrl, String left, String top, String width, String height) {
        return EFormPdfSignatureSplicer.buildSignatureImageMarkup(signatureUrl, left, top, width, height);
    }

    static String replaceImagePathMarkerInAttributes(String html, String assetPrefix) {
        return EFormPdfAssetRewriterAndGrantScanner.replaceImagePathMarkerInAttributes(html, assetPrefix);
    }

    static String encodeUrlHostileFileNameCharacters(String value, String assetPrefix) {
        return EFormPdfAssetRewriterAndGrantScanner.encodeUrlHostileFileNameCharacters(value, assetPrefix);
    }

    static String imageViewServletBase(String projectHome, String contextPath) {
        return EFormPdfAssetRewriterAndGrantScanner.imageViewServletBase(projectHome, contextPath);
    }
}
