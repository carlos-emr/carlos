/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.prescript.web.SavedPrescriptionController;
import io.github.carlos_emr.carlos.signature.action.SaveSignatureUploadController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Prescription signature browser flow integration")
@Tag("integration")
@Tag("prescript")
class RxPrescriptionSignatureFlowIntegrationTest {

    private static final Path VIEW_SCRIPT_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/rx/ViewScript2.jsp");
    private static final Path VIEW_SCRIPT_JS =
            Path.of("src/main/webapp/js/rx/viewScript.js");
    private static final Path VIEW_SCRIPT_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/web/RxViewScriptViewModelAssembler.java");
    private static final Path PREVIEW_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp");
    private static final Path PREVIEW_ASSEMBLER = Path.of(
            "src/main/java/io/github/carlos_emr/carlos/prescript/web/RxPreviewViewModelAssembler.java");

    @Test
    void shouldKeepPrescriptionSignatureUploadAndAssociation_whenBrowserFlowWiringChanges() throws Exception {
        String viewScript = Files.readString(VIEW_SCRIPT_JSP, StandardCharsets.UTF_8);
        String viewScriptJs = Files.readString(VIEW_SCRIPT_JS, StandardCharsets.UTF_8);
        String viewScriptAssembler = Files.readString(VIEW_SCRIPT_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(PageRoutes.of("/signature_pad/SaveSignatureUpload").controllerType())
                .isEqualTo(SaveSignatureUploadController.class);
        PageRoutes.Route association = PageRoutes.of("/rx/saveDigitalSignature");
        assertThat(association.controllerType()).isEqualTo(SavedPrescriptionController.class);
        assertThat(association.handler()).isEqualTo("sign");

        assertThat(viewScript)
                .contains("<carlos:script src=\"/js/rx/viewScript.js\" defer=\"defer\"/>")
                .contains("id=\"signatureFrame\"")
                .contains("src=\"${carlos:forHtmlAttribute(viewScript.signatureIframeSrc)}\"");
        assertThat(viewScriptAssembler)
                .contains("/signature_pad/tabletSignature?inWindow=true&")
                .contains("saveToDB=true")
                .contains("ModuleType.PRESCRIPTION");
        assertThat(viewScriptJs)
                .contains("/rx/saveDigitalSignature")
                .contains("digitalSignatureId=")
                .contains("setDigitalSignatureToRx(signId, scriptId)")
                .contains("refreshImage(")
                .contains("refreshImage();")
                .contains("/imageRenderingServlet?source=signature_stored&digitalSignatureId=");
    }

    @Test
    void shouldKeepStoredPrescriptionSignatureRendering_whenPreviewWiringChanges() throws Exception {
        String preview = Files.readString(PREVIEW_JSP, StandardCharsets.UTF_8);
        String previewAssembler = Files.readString(PREVIEW_ASSEMBLER, StandardCharsets.UTF_8);

        assertThat(preview)
                .contains("id=\"signature\"")
                .contains("src=\"${carlos:forHtmlAttribute(preview.signatureUrl)}\"");
        assertThat(previewAssembler)
                .contains("imageRenderingServlet?source=signature_stored")
                .contains("bean.getStashItem(0).getDigitalSignatureId()")
                .contains("/imageRenderingServlet?source=signature_stored&digitalSignatureId=\" + storedId");
    }
}
