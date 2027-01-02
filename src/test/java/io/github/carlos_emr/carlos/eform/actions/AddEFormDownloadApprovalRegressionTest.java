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
 * <p>{@code EFormResultPageComposerUnitTest} holds which failures lead to it, and where it posts to.</p>
 *
 * @since 2026-07-26
 */
@DisplayName("eForm download approval regressions")
@Tag("unit")
@Tag("fast")
@Tag("eform")
class AddEFormDownloadApprovalRegressionTest {

    @Test
    @DisplayName("should retry through the render-only route, never by saving again")
    void shouldRetryThroughRenderOnlyRoute_neverByResavingTheForm() throws IOException {
        // saveEformData persists a NEW eForm on every submit, so approving a render by re-posting
        // the save would duplicate the saved clinical record and would carry every form field,
        // patient data included, through the approval page as hidden inputs.
        String approvalPage = Files.readString(Path.of("src", "main", "webapp", "WEB-INF", "jsp",
                "eform", "EFormRenderMissingContent.jsp"), StandardCharsets.UTF_8);

        // The retry target is supplied per path, so assert the page never posts back to the save's
        // address and that both refusable paths name a render-only/archive-only route.
        assertThat(approvalPage).contains("${approvalAction}");
        assertThat(approvalPage).doesNotContain("/eform/addEForm");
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
}
