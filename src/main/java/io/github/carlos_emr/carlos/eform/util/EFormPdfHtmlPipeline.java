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

import io.github.carlos_emr.carlos.commn.dao.EFormValueDao;
import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import java.util.List;
import java.util.Set;
import org.apache.logging.log4j.Logger;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

/**
 * Orchestrates the 9-stage eForm browser PDF HTML composition pipeline cleanly across focused
 * CARLOS MVC collaborators.
 *
 * @since 2026-12-19
 */
final class EFormPdfHtmlPipeline {

    private static final Logger logger = MiscUtils.getLogger();
    private static final String LETTER_VAR_NAME = "Letter";
    private static final String SIGNATURE_CODE_MARKER = "${oscar_signature_code}";
    private static final String BYTE_ORDER_MARK = "\uFEFF";

    private EFormPdfHtmlPipeline() {
    }

    /**
     * Loads the saved eForm and its stored field values by {@code formDataId} and executes the
     * full 9-stage composition pipeline.
     *
     * @param formDataId     saved eForm data identifier
     * @param rawContextPath servlet context path (possibly {@code ""} or {@code null})
     * @param renderToken    browser render token, or {@code null} on session renders
     * @return finalized HTML ready for browser PDF capture
     * @throws IllegalStateException when composition fails closed (e.g., missing HTML or invalid signature)
     */
    static String compose(
            int formDataId,
            String rawContextPath,
            EFormRenderTokenService.RenderToken renderToken) {
        EForm eForm = new EForm(String.valueOf(formDataId));
        EFormValueDao eFormValueDao = SpringUtils.getBean(EFormValueDao.class);
        List<EFormValue> storedValues = eFormValueDao.findByFormDataId(formDataId);
        return compose(formDataId, eForm, storedValues, rawContextPath, renderToken);
    }

    /**
     * Executes the 9-stage composition pipeline against an already-loaded {@link EForm} and value
     * list.
     *
     * @param formDataId     saved eForm data identifier
     * @param eForm          loaded {@link EForm}
     * @param storedValues   stored {@link EFormValue} entries (nullable; coalesced to empty)
     * @param rawContextPath servlet context path (possibly {@code ""} or {@code null})
     * @param renderToken    browser render token, or {@code null} on session renders
     * @return finalized HTML ready for browser PDF capture
     * @throws IllegalStateException when composition fails closed
     */
    static String compose(
            int formDataId,
            EForm eForm,
            List<EFormValue> storedValues,
            String rawContextPath,
            EFormRenderTokenService.RenderToken renderToken) {
        try {
            List<EFormValue> values = storedValues == null ? List.of() : storedValues;
            String effectiveContextPath = EFormRenderLoopbackSupport.resolveEffectiveContextPath(rawContextPath);

            // Stage 1: Rich Text Letter whole-document replacement & hardening
            String authored = EFormLegacyLayout.templateHtml(eForm.getFid());
            // A filed instance preserves the server-rendered template from the time of filing.
            // Read its structure before replacing the document or populating any render fields.
            String filed = String.valueOf(formDataId).equals(eForm.getFdid()) ? eForm.getFormHtml() : null;
            EFormValue letterValue = findFirstValueByName(values, LETTER_VAR_NAME);
            if (letterValue != null && !isLetterTemplate(filed != null ? filed : authored)) {
                letterValue = null;
            }
            if (letterValue != null) {
                String letterHtml = EFormRichTextLetterSanitizer.buildLetterDocument(
                        letterValue.getVarValue(), effectiveContextPath);
                eForm.setFormHtml(letterHtml);
            }

            // Stage 2: Stored HTML presence check
            String initialHtml = eForm.getFormHtml();
            if (initialHtml == null) {
                throw new IllegalStateException("Saved eForm HTML is absent");
            }
            // Reuse the same blank row for field layout and input asset matching. A replacement
            // letter is a standalone document, independent of the editor template.
            String template = letterValue == null ? authored : null;

            // Stage 3: Saved-view context & normalization strictly after Letter replacement
            eForm.setContextPath(effectiveContextPath);
            eForm.enableRenderNormalization();
            eForm.setFdid(String.valueOf(formDataId));
            String html = eForm.getFormHtml();
            if (html == null) {
                throw new IllegalStateException("Normalized eForm HTML is absent");
            }

            // Stage 4: Signature image splicing (fail-closed on an invalid URL; a place that cannot be read asks for approval)
            html = EFormPdfSignatureSplicer.spliceSignatures(html, values, effectiveContextPath);

            // Stage 5: DOM-scoped legacy URL & image-marker rewrites and shared screen/print layout
            html = EFormAssetReferences.normalizeBareAssetReferences(html);
            Document document = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(html);
            if (template == null && !hasDoctypeDeclaration(initialHtml)) {
                // A historical record may outlive its template. Preserve its previous PDF mode.
                removeSynthesizedDoctype(document);
            }
            EFormPdfAssetUrlRewriter.rewriteDocument(document, effectiveContextPath);
            Set<String> inputFiles = EFormPdfAssetUrlRewriter.rewriteTemplateInputValues(
                    document, effectiveContextPath, () -> template);
            if (EFormLegacyLayout.needsLayer(template)) {
                EFormLegacyLayout.apply(document);
            }

            // Stage 6: Passive renderer view profile & interactive script stripping
            EFormRenderTokenService.RenderGrant grant =
                    EFormRenderTokenService.getInstance().peek(renderToken);
            if (letterValue != null) document.select("script").remove();
            EFormPdfPassiveViewProfile.apply(document, eForm, formDataId, effectiveContextPath);
            if (letterValue != null && grant != null) {
                // Only the runtime just installed by the server may execute on a letter page.
                document.select("script").attr("nonce", grant.enableLetterPolicy());
            }
            html = document.outerHtml().replace(SIGNATURE_CODE_MARKER, "");

            // Stage 7: Legacy measurement history embedding (never widens AP keys)
            html = LegacyMeasurementHistory.embed(
                    html, eForm, grant != null && grant.allowsMeasurementHistory());

            // Stage 8: Render grant population (assets, provider stamps, APCache keys)
            String grantTemplate = null;
            if (letterValue == null && (template != null || filed != null)) {
                String sources = (template == null ? "" : template) + filedScriptDeclarations(filed);
                var authoredDocument = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(
                        EFormAssetReferences.normalizeBareAssetReferences(sources));
                EFormPdfAssetUrlRewriter.rewriteDocument(authoredDocument, effectiveContextPath);
                grantTemplate = authoredDocument.outerHtml();
            }
            html = EFormPdfRenderGrantScanner.populateRenderGrants(html, eForm, values, inputFiles, grantTemplate, renderToken);

            // Stage 9: Finalization
            eForm.setFormHtml(html);
            eForm.setNowDateTime();
            return html;
        } catch (IllegalStateException e) {
            logger.error("eForm PDF HTML composition failed closed: stack={}",
                    RenderLogRedaction.stackSummary(e));
            throw e;
        } catch (RuntimeException e) {
            logger.error("eForm PDF HTML composition error: type={} stack={}",
                    e.getClass().getName(), RenderLogRedaction.stackSummary(e));
            throw new IllegalStateException("eForm PDF HTML composition failed", e);
        }
    }

    private static EFormValue findFirstValueByName(List<EFormValue> values, String targetName) {
        for (EFormValue value : values) {
            if (value != null && targetName.equals(value.getVarName())) {
                return value;
            }
        }
        return null;
    }

    /**
     * Whether a browser would find a doctype in the stored form. Comments and an XML line may stand
     * before it, and a byte order mark never reaches the parser, so the parser is asked and not the
     * first characters. It must see the stored text: normalization adds a doctype to every form.
     */
    private static boolean hasDoctypeDeclaration(String storedHtml) {
        String source = storedHtml.startsWith(BYTE_ORDER_MARK) ? storedHtml.substring(1) : storedHtml;
        return EFormPdfAssetUrlRewriter.indexOfIgnoreCase(source, "<!doctype", 0) >= 0
                && Jsoup.parse(source).documentType() != null;
    }

    private static void removeSynthesizedDoctype(Document document) {
        List<org.jsoup.nodes.Node> toRemove = new java.util.ArrayList<>();
        for (org.jsoup.nodes.Node child : document.childNodes()) {
            if (child instanceof org.jsoup.nodes.DocumentType) {
                toRemove.add(child);
            }
        }
        for (org.jsoup.nodes.Node node : toRemove) {
            node.remove();
        }
    }

    // Both save paths write submitted values into form controls. Retain just the filed
    // template's script bodies and sources, excluding fields, text and other attributes.
    static String filedScriptDeclarations(String filed) {
        if (filed == null) return "";
        var scripts = new StringBuilder();
        var snapshot = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(filed);
        for (var script : snapshot.select("script")) {
            if (script.closest("textarea, select, option, template") != null) continue;
            if (script.hasAttr("src")) {
                scripts.append(new org.jsoup.nodes.Element("script").attr("src", script.attr("src")).outerHtml());
            } else {
                scripts.append("<script>").append(script.data()).append("</script>");
            }
        }
        return scripts.toString();
    }

    // The editor declares a Letter carrier in the blank form. A stored value alone
    // cannot replace an unrelated chart document with an entirely different page.
    static boolean isLetterTemplate(String template) {
        if (template == null || !template.contains("Letter")) return false;
        var document = EFormRichTextLetterSanitizer.parseHtmlPreservingStructure(template);
        return document.selectFirst("textarea[name=Letter], input[type=hidden][name=Letter]") != null
                && (document.selectFirst("form[name=RichTextLetter]") != null || document.select("script").stream()
                        .anyMatch(script -> script.data().contains("saveRTL(")));
    }
}
