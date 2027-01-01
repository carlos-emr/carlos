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
 * Guards the eDoc document-report page's dynamically built mutation form.
 *
 * @since 2026-09-06
 */
@DisplayName("documentReport.jsp regressions")
@Tag("unit")
@Tag("documentManager")
class DocumentReportJspRegressionTest {

    private static final Path DOCUMENT_REPORT_JSP =
            resolveProjectPath(Path.of("src", "main", "webapp", "WEB-INF", "jsp", "documentManager",
                    "documentReport.jsp"));
    private static final Path DOCUMENT_REPORT_ASSEMBLER =
            resolveProjectPath(Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos",
                    "documentManager", "DocumentReportViewModelAssembler.java"));
    private static final Path DOCUMENT_REPORT_JS =
            resolveProjectPath(Path.of("src", "main", "webapp", "js", "documentManager", "documentReport.js"));

    @Test
    @DisplayName("should resolve staff and the administrator delete privilege before rendering rows")
    void shouldReuseStaffAndDeletePrivilege_forEveryDocument() throws IOException {
        String assembler = Files.readString(DOCUMENT_REPORT_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);
        int loop = assembler.indexOf("for (int i = 0; i < rawCategories.size(); i++)");
        assertThat(loop).isPositive();
        assertThat(assembler.substring(0, loop))
                .contains("EDocUtil.getDocumentProviderNames(rawCategories)")
                .contains("rights.hasPrivilege(user, \"_admin\", SecurityInfoManager.READ, null)")
                .contains("rights.hasPrivilege(user, \"_admin.edocdelete\", SecurityInfoManager.READ, null)");
        assertThat(assembler.substring(loop))
                .contains("providerNames.getOrDefault(doc.getCreatorId(), \"\")")
                .contains("providerNames.getOrDefault(doc.getResponsibleId(), \"\")")
                .contains("curUser.equalsIgnoreCase(nonNull(doc.getCreatorId()))")
                .contains("creator || canDeleteOthers");
        assertThat(jsp)
                .contains("<carlos:encode value=\"${doc.creatorName()}\"/>")
                .contains("<carlos:encode value=\"${doc.responsibleName()}\"/>")
                .doesNotContain("curdoc.getCreatorName()", "curdoc.getResponsibleName()", "<security:oscarSec");
    }

    @Test
    @DisplayName("should HTML-attribute-encode the localized no-document-selected message passed to script")
    void shouldEncodeNoDocumentMessage_whenRenderingScript() throws IOException {
        String source = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);
        assertThat(source)
                .contains("<fmt:message key=\"dms.documentReport.msgNoDocSelected\" var=\"msgNoDocSelectedText\"/>")
                .contains("data-msg-no-doc-selected=\"${carlos:forHtmlAttribute(msgNoDocSelectedText)}\"")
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
        String assembler = Files.readString(DOCUMENT_REPORT_ASSEMBLER, StandardCharsets.UTF_8);
        String jsp = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);

        assertThat(assembler)
                .contains("boolean demographicModule = \"demographic\".equals(module);")
                .contains("String ticklerUrl = demographicModule")
                .contains("\"/tickler/ForwardDemographicTickler\"")
                .doesNotContain("moduleid.equals(session.getAttribute(\"user\"))");
        assertThat(assembler.split("/tickler/ForwardDemographicTickler", -1)).hasSize(2);
        assertThat(jsp)
                .contains("<c:if test=\"${page.demographicModule() and not empty doc.ticklerUrl()}\">");
    }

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

    @Test
    @DisplayName("should copy the CSRF token into the dynamic document-action form")
    void shouldCopyCsrfToken_intoDynamicDocumentActionForm() throws IOException {
        String script = Files.readString(DOCUMENT_REPORT_JS, StandardCharsets.UTF_8);

        assertThat(script)
                .contains("function appendCsrfToken(form) {")
                .contains("document.querySelector('input[name=\"CSRF-TOKEN\"]')");

        int helperCall = script.indexOf("if (!appendCsrfToken(form)) {");
        int submit = script.indexOf("form.submit();");
        assertThat(helperCall)
                .as("submitDocAction must call appendCsrfToken, before the form is submitted")
                .isGreaterThan(0)
                .isLessThan(submit);
    }

    @Test
    @DisplayName("should abort the document action when no CSRF token is on the page")
    void shouldAbortDocumentAction_whenCsrfTokenMissing() throws IOException {
        String script = Files.readString(DOCUMENT_REPORT_JS, StandardCharsets.UTF_8);
        String jsp = Files.readString(DOCUMENT_REPORT_JSP, StandardCharsets.UTF_8);

        assertThat(script)
                .contains("if (!csrfEl || !csrfEl.value) {")
                .contains("showListAlert(config.msgCsrfTokenMissing);");
        assertThat(jsp)
                .contains("<fmt:message key=\"dms.documentReport.msgCsrfTokenMissing\" var=\"msgCsrfTokenMissingText\"/>")
                .contains("data-msg-csrf-token-missing=\"${carlos:forHtmlAttribute(msgCsrfTokenMissingText)}\"");
    }
}
