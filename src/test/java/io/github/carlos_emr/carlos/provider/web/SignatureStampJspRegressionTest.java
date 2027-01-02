/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.provider.web;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Signature stamp JSP regressions")
@Tag("unit")
class SignatureStampJspRegressionTest {
    private static final Path RX_PREVIEW_JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "rx", "Preview2.jsp");
    private static final Path RX_PREVIEW_ASSEMBLER = Path.of("src", "main", "java", "io", "github", "carlos_emr",
            "carlos", "prescript", "web", "RxPreviewViewModelAssembler.java");
    private static final Path CONSULT_JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "encounter", "oscarConsultationRequest", "ConsultationFormRequest.jsp");
    private static final Path CONSULT_ASSEMBLER = Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos", "encounter", "oscarConsultationRequest", "pageUtil", "CarlosConsultationFormRequestViewModelAssembler.java");
    private static final Path CONSULT_REQUEST_JS = Path.of("src", "main", "webapp", "js", "encounter", "carlosConsultationFormRequest.js");
    private static final Path VISUAL_EDITOR_JSP = Path.of("src", "main", "webapp", "WEB-INF", "jsp", "eform", "visualEformEditor.jsp");

    @Test
    @DisplayName("Rx preview should request the signing provider's stamp and verify the file exists")
    void shouldUseProviderSpecificStampRoute_inRxPreview() throws Exception {
        String jsp = Files.readString(RX_PREVIEW_JSP, StandardCharsets.UTF_8);
        String normalizedJsp = normalizeWhitespace(jsp);
        String assembler = Files.readString(RX_PREVIEW_ASSEMBLER, StandardCharsets.UTF_8);
        String normalizedAssembler = normalizeWhitespace(assembler);

        assertThat(normalizedJsp)
                .contains("id=\"signature\"")
                .contains("src=\"${carlos:forHtmlAttribute(preview.signatureUrl)}\"")
                .doesNotContain("UserProperty rxSigProp =")
                .doesNotContain("startimageUrl = request.getContextPath() + \"/provider/providerSignatureImage\";");
        assertThat(normalizedAssembler)
                .contains("boolean hasRxStampSignature = hasStampSignature(signingProvider);")
                .contains("if (signingProvider == null || signingProvider.trim().isEmpty()) { return false; }")
                .contains("PathValidationUtils.validatePath( UserProperty.CONSULT_SIGNATURE_PREFIX + signingProvider + \".png\", imageFolder);")
                .contains("return rxStampFile.exists();")
                .contains("/provider/providerSignatureImage?providerNo=")
                .contains("SafeEncode.forUriComponent(signingProvider)")
                .doesNotContain("UserProperty rxSigProp =")
                .doesNotContain("signatureUrl = ctx + \"/provider/providerSignatureImage\";");
    }

    @Test
    @DisplayName("Consultation request should only enable stamp mode when the file exists")
    void shouldRequireUsableStampFile_inConsultationRequest() throws Exception {
        String assembler = normalizeWhitespace(Files.readString(CONSULT_ASSEMBLER, StandardCharsets.UTF_8));
        String jsp = normalizeWhitespace(Files.readString(CONSULT_JSP, StandardCharsets.UTF_8));
        String js = normalizeWhitespace(Files.readString(CONSULT_REQUEST_JS, StandardCharsets.UTF_8));

        assertThat(assembler)
                .contains("boolean hasStampSignature = false;")
                .contains("String signatureProviderNo = signedInProviderNo;")
                .contains("signatureProviderNo = saved.providerNo.trim();")
                .contains("signatureProviderNo = referringProviderDefault.trim();")
                .contains("hasStampSignature = checkStampExists(props.getEformImageDirectory(), signatureProviderNo);")
                .contains("PathValidationUtils.validatePath(")
                .contains("UserProperty.CONSULT_SIGNATURE_PREFIX + signatureProviderNo + \".png\", folder);")
                .contains("return stamp.isFile();")
                .contains("boolean canWriteConsult = securityInfoManager.hasPrivilege(user, \"_con\", SecurityInfoManager.WRITE, consultSecurityTarget);")
                .contains("LocalAddress.of(\"/provider/providerSignatureImage\").with(\"providerNo\", signatureProviderNo)")
                .doesNotContain("UserProperty.PROVIDER_CONSULT_SIGNATURE");
        assertThat(jsp)
                .contains("name=\"signatureProviderNo\" id=\"signatureProviderNo\"")
                .contains("data-on-change=\"consultation.changeProvider\"")
                .contains("src=\"${carlos:forHtmlAttribute(page.signaturePreviewImgUrl)}\"")
                .doesNotContain("UserProperty.PROVIDER_CONSULT_SIGNATURE");
        assertThat(js)
                .contains("updateSignatureProvider(select.value);")
                .contains("function isStoredSignatureId(value)")
                .contains("function hasPendingManualSignature()")
                .contains("setSignatureListeners(signatureImgTag, onLoad, onError);")
                .contains("if (data.signatureImg && isStoredSignatureId(data.signatureImg))")
                .contains("settings.providerSignatureBaseUrl + encodeURIComponent(providerNo) + '&rand=' + counter;");
    }

    @Test
    @DisplayName("Read-only consultation signature view should not render write-only signature controls")
    void shouldNotRenderSignaturePadControls_inReadOnlyConsultationSignatureView() throws Exception {
        String assembler = normalizeWhitespace(Files.readString(CONSULT_ASSEMBLER, StandardCharsets.UTF_8));
        String jsp = normalizeWhitespace(Files.readString(CONSULT_JSP, StandardCharsets.UTF_8));
        int readOnlySignatureBranch = jsp.indexOf("<c:when test=\"${page.showReadOnlySignature}\">");
        int unsignedSignatureBranch = jsp.indexOf("<c:otherwise> <div id=\"signatureUnsignedReadOnly\"", readOnlySignatureBranch);

        assertThat(assembler)
                .contains("boolean showSignaturePad = signatureEnabled && canWriteConsult && verifiedConsultPatient != null;")
                .contains("boolean showReadOnlySignature = signatureEnabled && !showSignaturePad && SignatureReference.isStoredId(saved.signatureImg);")
                .contains("LocalAddress.of(\"/imageRenderingServlet\")")
                .contains(".with(\"source\", \"signature_stored\")")
                .contains(".with(\"digitalSignatureId\", saved.signatureImg)");
        assertThat(readOnlySignatureBranch).isGreaterThan(0);
        assertThat(unsignedSignatureBranch).isGreaterThan(readOnlySignatureBranch);
        assertThat(jsp)
                .contains("<c:when test=\"${page.showSignaturePad}\"> <input type=\"hidden\" name=\"newSignature\"")
                .contains("id=\"signatureReadOnlyShow\"")
                .contains("id=\"signatureReadOnlyImgTag\"")
                .contains("src=\"${carlos:forHtmlAttribute(page.storedSignatureImgUrl)}\"")
                .contains("encounter.oscarConsultationRequest.ConsultationFormRequest.signatureUnsignedReadOnly");
        assertThat(jsp.substring(readOnlySignatureBranch, unsignedSignatureBranch))
                .doesNotContain("signature_pad/tabletSignature")
                .doesNotContain("linkResignManually")
                .doesNotContain("resignManually")
                .doesNotContain("onerror=");
    }

    @Test
    @DisplayName("Visual editor should preview signature stamps through the secured provider route")
    void shouldUseProviderSignaturePreview_inVisualEditor() throws Exception {
        String js = Files.readString(Path.of("src/main/webapp/js/eform/visualEformEditor.js"), StandardCharsets.UTF_8);
        String normalizedJs = normalizeWhitespace(js);

        assertThat(normalizedJs)
                .contains("var OSCAR_PROVIDER_SIGNATURE_IMG_SRC = \"../provider/providerSignatureImage\";")
                .contains("var src = getSignatureStampPreviewSrc();")
                .contains("$img.on(\"error\", function() {")
                .contains("function getSignatureStampPreviewSrc(){")
                .contains("this.src = getBlankSignatureStampSrc();")
                .contains("if (this.src.indexOf(\"BNK.png\") === -1)")
                .doesNotContain("error: function() {");
    }

    private static String normalizeWhitespace(String value) {
        return value.replaceAll("\\s+", " ").trim();
    }
}
