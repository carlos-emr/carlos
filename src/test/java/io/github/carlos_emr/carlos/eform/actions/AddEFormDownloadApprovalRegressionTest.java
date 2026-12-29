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
package io.github.carlos_emr.carlos.eform.actions;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Pins the catch ordering that makes an incomplete download recoverable.
 *
 * <p>{@code EformContentUnavailableException} extends {@code PDFGenerationException}. If the general
 * handler is declared first the specific one becomes unreachable, the compiler accepts it in the
 * other order only, and an incomplete render silently collapses back into "could not be downloaded"
 * with no approval offered. That is the exact regression this file exists to catch, and it is
 * cheaper to assert on the source than to drive this very large action end to end.</p>
 *
 * @since 2026-07-26
 */
@DisplayName("eForm download approval regressions")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class AddEFormDownloadApprovalRegressionTest {

    private static final Path ADD_EFORM_ACTION = Path.of(
            "src", "main", "java", "io", "github", "carlos_emr", "carlos",
            "eform", "actions", "AddEFormController.java");

    @Test
    @DisplayName("should catch the incomplete-render exception before its superclass on every download branch")
    void shouldCatchIncompleteRender_beforeItsSuperclass() throws IOException {
        String source = Files.readString(ADD_EFORM_ACTION, StandardCharsets.UTF_8);

        // A submission now has one save path. Replays are rejected before rendering; the
        // historical prev_fdid branch was unreachable and is no longer part of the action.
        assertThat(source.split("offerDownloadApproval\\(", -1).length - 1)
                .as("the save-and-download branch plus its helper declaration")
                .isEqualTo(2);
        assertThat(source)
                .as("the saved form must still offer incomplete-download approval")
                .contains("offerDownloadApproval(request, loggedInInfo, e, fdid, demographicNo, submitAndPdf)");
        assertThat(source.split("offerEDocApproval\\(", -1).length - 1)
                .as("the save-as-eDoc branch plus its helper declaration")
                .isEqualTo(2);
        assertThat(source)
                .as("the saved form must still handle incomplete renders and offer eDoc approval")
                .containsPattern("offerEDocApproval\\(request,\\s+loggedInInfo, e, "
                        + "\\(String\\) request\\.getAttribute\\(\"fdid\"\\), demographicNo\\)")
                .contains("catch (EformContentUnavailableException e)");
    }

    @Test
    @DisplayName("should retry through the render-only route, never by re-posting the save action")
    void shouldRetryThroughRenderOnlyRoute_neverByResavingTheForm() throws IOException {
        // saveEformData persists a NEW eForm on every submit, so approving a render by re-posting
        // this action would duplicate the saved clinical record and would carry every form field,
        // patient data included, through the approval page as hidden inputs.
        String approvalPage = Files.readString(Path.of("src", "main", "webapp", "WEB-INF", "jsp",
                "eform", "EFormRenderMissingContent.jsp"), StandardCharsets.UTF_8);

        // The retry target is supplied per path, so assert the page never posts back to the save
        // action and that both refusable paths name a render-only/archive-only route.
        assertThat(approvalPage).contains("${approvalAction}");
        assertThat(approvalPage).doesNotContain("/eform/addEForm");
        String action = Files.readString(ADD_EFORM_ACTION, StandardCharsets.UTF_8);
        assertThat(action).contains("\"eform/downloadEFormPdf\"");
        assertThat(action).contains("\"eform/saveEFormAsEDoc\"");
        // Every category the report carries must be listed: the approval digest binds to the
        // complete issue set, so an omitted category is one the clinician never saw.
        assertThat(approvalPage)
                .contains("failedContentResources")
                .contains("excludedContentElements")
                .contains("signatureMissing")
                .contains("providerStampMissing")
                .contains("timerCompatibilityFailure")
                .contains("severeConsoleErrors")
                .contains("containedInteractions")
                .contains("stabilizationCapped")
                .contains("labDecisionSupportStubbed");
    }

    @Test
    @DisplayName("should send the template id and patient in the approval action's query string")
    void shouldCarryFormIdentity_inApprovalActionQueryString() throws IOException {
        // The eForm view an approved download returns is shown at the approval form's action URL, and
        // APCache.js reads the form id from that page's query string: without it every lookup there
        // answered "Invalid fid" and the APCache fields stayed blank (#4979).
        String approvalPage = Files.readString(Path.of("src", "main", "webapp", "WEB-INF", "jsp",
                "eform", "EFormRenderMissingContent.jsp"), StandardCharsets.UTF_8);

        assertThat(approvalPage).contains("action=\"${pageContext.request.contextPath}/${approvalAction}"
                + "<c:if test=\"${not empty approvalFormId}\">"
                + "?efmfid=${carlos:forUriComponent(approvalFormId)}"
                + "&amp;efmdemographic_no=${carlos:forUriComponent(demographicNo)}</c:if>\"");
    }

    @Test
    @DisplayName("should pass the submission's template id to the approval page")
    void shouldPassTemplateId_toApprovalPage() throws IOException {
        String source = Files.readString(ADD_EFORM_ACTION, StandardCharsets.UTF_8);

        assertThat(source).contains("FORM_ID_PARAMETER = \"efmfid\";",
                "requestFdid, demographicNo, request.getParameter(FORM_ID_PARAMETER), operation, null, false,");
    }
}
