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
package io.github.carlos_emr.carlos.documentManager;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the eDoc document report and its forms.
 *
 * @since 2026-09-06
 */
@DisplayName("documentReport.jsp regressions")
@Tag("unit")
@Tag("documentManager")
class DocumentReportJspRegressionTest {

    @Test
    @DisplayName("should include the upload forms only for eDoc writers and keep the report outside the guard")
    void shouldGuardUploadForms_whenRenderingDocumentReport() throws IOException {
        String source = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);
        assertThat(source)
                .containsSubsequence("objectName=\"_edoc,_admin,_admin.edocdelete\" rights=\"r\" reverse=\"<%=true%>\"",
                        "if (!authed)", "objectName=\"_edoc\" rights=\"w\"", "</security:oscarSec>",
                        "<div class=\"documentLists\">")
                .containsOnlyOnce("objectName=\"_edoc\" rights=\"w\"")
                .containsOnlyOnce("page=\"addDocument.jsp\"")
                .containsIgnoringWhitespaces("""
                        <security:oscarSec roleName="${sessionScope.userrole},${sessionScope.user}" objectName="_edoc" rights="w">
                            <% canWriteEdoc = true; %>
                            <jsp:include page="addDocument.jsp">
                                <jsp:param name="appointmentNo" value="<%=appointmentNo%>"/>
                                <jsp:param name="addDocument" value="${param.mode}"/>
                            </jsp:include>
                        </security:oscarSec>
                        """);
    }

    @Test
    @DisplayName("should offer PDF controls only to writers and submit the containing form")
    void shouldUseContainingForm_whenCombiningDocuments() throws IOException {
        String source = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);
        assertThat(source)
                .contains("boolean canWriteEdoc = false;", "if (canWriteEdoc && curdoc.isPDF())")
                .containsIgnoringWhitespaces("<% if (canWriteEdoc) { %> <input class=\"tightCheckbox\"",
                        "<% if (canWriteEdoc) { %> <input type=\"button\" value=\"<fmt:message key='dms.documentReport.btnCombinePDF'")
                .contains("function submitForm(form, actionPath)", "return submitForm(this.form, ")
                .doesNotContain("document.forms[");
    }

    @Test
    @DisplayName("should resolve staff and document privileges before rendering row actions")
    void shouldReuseStaffAndDeletePrivilege_forEveryDocument() throws IOException {
        String source = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);
        int loop = source.indexOf("for (int i = 0; i < categories.size(); i++)");
        assertThat(loop).isPositive();
        assertThat(source.substring(0, loop))
                .contains("EDocUtil.getDocumentProviderNames(categories)")
                .contains("boolean canDeleteOthers = false;")
                .contains("objectName=\"_admin,_admin.edocdelete\" rights=\"r\"")
                .contains("canDeleteOthers = true;")
                .contains("objectName=\"_admin.edocdelete\" rights=\"w\"")
                .contains("canRestoreOthers = true;");
        assertThat(source.substring(loop))
                .contains("providerNames.getOrDefault(curdoc.getCreatorId(), \"\") %>' context=\"html\"")
                .contains("providerNames.getOrDefault(curdoc.getResponsibleId(), \"\") %>' context=\"html\"")
                .contains("user_no.equalsIgnoreCase(curdoc.getCreatorId())")
                .contains("if (deleted && (canRestoreOthers || (canWriteEdoc && creator)))")
                .contains("else if (!deleted && canWriteEdoc && (creator || canDeleteOthers))")
                .contains("if (canWriteEdoc && !deleted)")
                .doesNotContain("curdoc.getCreatorName()", "curdoc.getResponsibleName()", "<security:oscarSec");
    }

    @Test
    @DisplayName("should JavaScript-encode the localized no-document-selected message")
    void shouldEncodeNoDocumentMessage_whenRenderingScript() throws IOException {
        String source = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);
        assertThat(source).contains("var msgNoDocSelected = '${carlos:forJavaScript(noDocSelectedText)}';")
                .doesNotContain("var msgNoDocSelected = '<fmt:message");
    }

    /**
     * A tickler is for a patient. On a provider's own eDoc list the row's module id is the
     * provider number, and the Tickler link sent it as {@code demographic_no}, so the form opened
     * for whichever patient shared that number (#4839). Only a patient's list offers the link.
     */
    @Test
    @DisplayName("should offer the document Tickler link only on a patient's document list")
    void shouldOfferTicklerLink_onlyOnPatientDocumentList() throws IOException {
        String source = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);

        assertThat(source).containsPattern("<% if \\(\"demographic\"\\.equals\\(module\\)\\) \\{\\s*"
                + "String tickler_url = request\\.getContextPath\\(\\) \\+ \"/tickler/ForwardDemographicTickler\\?");
        assertThat(source.split("/tickler/ForwardDemographicTickler", -1)).hasSize(2);
        assertThat(source).doesNotContain("moduleid.equals(session.getAttribute(\"user\"))");
    }

    private static final Path DOCUMENT_REPORT_JSP =
            resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF", "jsp", "documentManager",
                    "documentReport.jsp"));

    /**
     * Resolves a repo-relative fixture by walking up from the working directory, so the test
     * passes whether Surefire or an IDE picked the module root or a parent as {@code user.dir}.
     */
    private static Path resolveProjectPath(Path relativePath) {
        Path current = Path.of(System.getProperty("basedir", System.getProperty("user.dir")))
                .toAbsolutePath()
                .normalize();
        for (int checkedParents = 0; current != null && checkedParents < 6; checkedParents++) {
            Path candidate = current.resolve(relativePath).normalize();
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Unable to locate " + relativePath);
    }

    /**
     * {@code submitDocAction()} creates a form and submits it in the same tick, so CSRFGuard's
     * injection never reaches it: its client script injects into the forms present when it runs,
     * and the {@code injectIntoDynamicNodes} observer has not fired yet. Without the token copied
     * across, every delete and undelete from this page is answered 403 ("Required Token is missing
     * from the Request") and the document silently stays put.
     */
    @Test
    @DisplayName("should copy the CSRF token into the dynamic document-action form")
    void shouldCopyCsrfToken_intoDynamicDocumentActionForm() throws IOException {
        String documentReport = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);

        assertThat(documentReport)
                .contains("function appendCsrfToken(form) {")
                .contains("document.querySelector('input[name=\"CSRF-TOKEN\"]')");

        // The call has to sit inside submitDocAction, before the submit -- a defined-but-uncalled
        // helper looks identical to a fix and ships the same 403.
        int helperCall = documentReport.indexOf("if (!appendCsrfToken(form)) {");
        int submit = documentReport.indexOf("form.submit();");
        assertThat(helperCall)
                .as("submitDocAction must call appendCsrfToken, before the form is submitted")
                .isGreaterThan(0)
                .isLessThan(submit);
    }

    /**
     * Without a token the helper must refuse rather than submit anyway: submitting only trades a
     * silent no-op for CSRFGuard's 403 error page, which is the failure the helper exists to
     * prevent. The user gets a reload-and-retry message instead.
     */
    @Test
    @DisplayName("should abort the document action when no CSRF token is on the page")
    void shouldAbortDocumentAction_whenCsrfTokenMissing() throws IOException {
        String documentReport = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);

        assertThat(documentReport)
                .contains("if (!csrfEl || !csrfEl.value) {")
                .contains("showListAlert(msgCsrfTokenMissing);")
                // Through forJavaScript, not raw: a translated apostrophe would otherwise close
                // the string literal and break every handler in this script block.
                .contains("<fmt:message key=\"dms.documentReport.msgCsrfTokenMissing\""
                        + " var=\"csrfTokenMissingText\"/>")
                .contains("var msgCsrfTokenMissing = '${carlos:forJavaScript(csrfTokenMissingText)}';");
    }
}
