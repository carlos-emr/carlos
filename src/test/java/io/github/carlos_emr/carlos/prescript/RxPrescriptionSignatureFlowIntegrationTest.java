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
import io.github.carlos_emr.carlos.prescript.pageUtil.RxRePrescribeController;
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
    private static final Path PREVIEW_JSP =
            Path.of("src/main/webapp/WEB-INF/jsp/rx/Preview2.jsp");

    @Test
    void shouldKeepPrescriptionSignatureUploadAndAssociation_whenBrowserFlowWiringChanges() throws Exception {
        String viewScript = Files.readString(VIEW_SCRIPT_JSP, StandardCharsets.UTF_8);

        assertThat(PageRoutes.of("/signature_pad/SaveSignatureUpload").controllerType())
                .isEqualTo(SaveSignatureUploadController.class);
        PageRoutes.Route association = PageRoutes.of("/rx/saveDigitalSignature");
        assertThat(association.controllerType()).isEqualTo(RxRePrescribeController.class);
        assertThat(association.handler()).isEqualTo("saveDigitalSignature");

        assertThat(viewScript)
                .contains("id=\"signatureFrame\"")
                .contains("saveToDB=true")
                .contains("ModuleType.PRESCRIPTION")
                .contains("/rx/saveDigitalSignature")
                .contains("method=saveDigitalSignature")
                .contains("setDigitalSignatureToRx(signId, scriptId)")
                .contains("refreshImage();");
    }

    @Test
    void shouldKeepStoredPrescriptionSignatureRendering_whenPreviewWiringChanges() throws Exception {
        String preview = Files.readString(PREVIEW_JSP, StandardCharsets.UTF_8);

        assertThat(preview)
                .contains("id=\"signature\"")
                .contains("ImageRenderingServlet.Source.signature_stored")
                .contains("bean.getStashItem(0).getDigitalSignatureId()")
                .contains("digitalSignatureId=\" + bean.getStashItem(0).getDigitalSignatureId()");
    }
}
