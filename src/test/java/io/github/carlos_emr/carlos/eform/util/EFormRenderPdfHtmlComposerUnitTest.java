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

import java.util.List;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.EFormValue;
import io.github.carlos_emr.carlos.eform.data.EForm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link EFormRenderPdfHtmlComposer}, {@link EFormRtlLetterProcessor},
 * {@link EFormPdfDomTransformer}, and {@link EFormPdfRenderGrantScanner}.
 *
 * @since 2026-12-18
 */
@DisplayName("Batch 4a eForm PDF HTML Composer Unit Tests")
@Tag("unit")
class EFormRenderPdfHtmlComposerUnitTest {

    @Test
    void shouldReverseEntitiesInExactOrderHardenActiveVectorsAndValidateMargin_forRtlLetters() {
        String encoded = "&amp;lt;b&amp;gt; &lt;img src=&quot;javascript:alert(1)&quot; onerror=&quot;x()&quot;&gt;"
                + "&lt;iframe srcdoc=&quot;&lt;script&gt;x&lt;/script&gt;&quot;&gt;&lt;/iframe&gt;"
                + "&lt;meta http-equiv=&quot;refresh&quot; content=&quot;0;url=http://evil&quot;&gt;"
                + "&lt;script&gt;var sig = 1;&lt;/script&gt;"
                + "&lt;img src=&quot;/imageRenderingServlet?digitalSignatureId=7&quot;&gt;";

        String doc = EFormRtlLetterProcessor.buildLetterDocument(encoded, "/carlos");

        assertThat(doc)
                .contains("&lt;b&gt;")
                .doesNotContain("<b>")
                .contains("<script>var sig = 1;</script>")
                .contains("/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=7")
                .contains("data-carlos-page-margin=\"2cm\"")
                .doesNotContain("javascript:")
                .doesNotContain("onerror")
                .doesNotContain("srcdoc")
                .doesNotContain("http-equiv");

        assertThat(EFormRtlLetterProcessor.validatePageMargin("  1.5cm   2cm  ")).isEqualTo("1.5cm 2cm");
        assertThat(EFormRtlLetterProcessor.validatePageMargin("2cm; color:red")).isEqualTo("2cm");
    }

    @Test
    void shouldNormalizeSignatureUrlsWithAmpEntityAndRejectForeignContextPrefixes_whenNormalizing() {
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/imageRenderingServlet?source=signature_stored&amp;digitalSignatureId=42", "/clinic"))
                .isEqualTo("/clinic/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=42");
        assertThat(EFormRenderPdfHtmlComposer.normalizePdfSignatureUrl(
                "/oscar/imageRenderingServlet?digitalSignatureId=42", "/carlos"))
                .isNull();
    }

    @Test
    void shouldSpliceSignatureWithExplicitPxUnitsAndEmitUnrenderedMarkerWhenPlaceholderAbsent_forSignedForms() {
        String html = "<script>signatureControl.initialize({ eform:true, height:50, width:200, top:10, left:25 });</script>"
                + "<div id=\"signatureDisplay\"></div>";
        EFormValue sigVal = new EFormValue();
        sigVal.setVarName("signatureValue");
        sigVal.setVarValue("/imageRenderingServlet?digitalSignatureId=99");

        String spliced = EFormPdfDomTransformer.spliceSignatures(html, List.of(sigVal), "/carlos");
        assertThat(spliced)
                .contains("src=\"/carlos/EFormSignatureViewForPdfGenerationServlet?digitalSignatureId=99\"")
                .contains("left:25px;top:10px;width:200px;height:50px;");

        String withoutPlaceholder = "<script>signatureControl.initialize({ eform:true, height:50, width:200, top:10, left:25 });</script>";
        String marked = EFormPdfDomTransformer.spliceSignatures(withoutPlaceholder, List.of(sigVal), "/carlos");
        assertThat(marked).contains("id=\"carlos-signature-unrendered\"");

        assertThatThrownBy(() -> EFormPdfDomTransformer.spliceSignatures("<html></html>", List.of(sigVal), "/carlos"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void shouldPreserveQuirksModeAndEncodedScriptMarkerWhileRewritingDomAndStrippingInteractiveScripts_whenTransforming() {
        String raw = "<html><head>"
                + "<script src=\"${oscar_image_path}APCache.js\"></script>"
                + "<script src=\"${oscar_image_path}editControl2.js\"></script>"
                + "<script>if (ok) insertEditControl(); else run(); var s = x.replace(\"$%7Boscar_image_path%7D\",\"\");</script>"
                + "</head><body>"
                + "<img src=\"${oscar_image_path}a+b [1].png\">"
                + "<input type=\"text\" name=\"clinicalNote\" value=\"${oscar_image_path}secret.png\">"
                + "<div id=\"edit-controllers\">controls</div>"
                + "</body></html>";

        EForm eForm = new EForm();
        eForm.setFid("10");
        eForm.setFdid("20");
        eForm.setDemographicNo("30");

        String transformed = EFormPdfDomTransformer.rewriteDomAndApplyPassiveProfile(raw, eForm, "/carlos");

        assertThat(transformed)
                .doesNotStartWith("<!doctype html>")
                .doesNotStartWith("<!DOCTYPE html>")
                .contains("/carlos/EFormImageViewForPdfGenerationServlet?imagefile=APCache.js")
                .doesNotContain("editControl2.js")
                .doesNotContain("id=\"edit-controllers\"")
                .contains("if (ok) ; else run();")
                .contains("$%7Boscar_image_path%7D")
                .contains("imagefile=a%2Bb%20%5B1%5D.png")
                .contains("value=\"${oscar_image_path}secret.png\"")
                .contains("window.__carlosEformPdfRender=true;")
                .contains("eform-runtime-compat.js")
                .doesNotContain("bootstrap.min.css");
    }

    @Test
    void shouldExtractMultiArgLookupAndValuesArrayApCacheKeysInLinearTime_whenScanningScripts() {
        String script = "cache.lookup('patient_name_first', callback); "
                + "cache.lookup(\"doctor_ohip_no\"); "
                + "var cfg = { Values: ['clinic_name', \"today\", 'invalid key!'] };";

        Set<String> keys = EFormRenderPdfHtmlComposer.referencedApCacheKeys(script);

        assertThat(keys).containsExactly("patient_name_first", "doctor_ohip_no", "clinic_name", "today");
    }
}
