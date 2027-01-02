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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Consult attachment JSP regressions")
@Tag("unit")
@Tag("documentManager")
class ConsultAttachmentJspRegressionTest {
    private static final Path ATTACH_DOCUMENT_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "documentManager", "attachDocument.jsp");
    private static final Path ATTACHMENT_PICKER_CONTROLLER =
            Path.of("src", "main", "java", "io", "github", "carlos_emr", "carlos", "documentManager", "actions",
                    "AttachmentPickerController.java");
    private static final Path CONSULT_JSP =
            Path.of("src", "main", "webapp", "WEB-INF", "jsp", "encounter", "oscarConsultationRequest", "ConsultationFormRequest.jsp");
    private static final Path CONSULT_ASSEMBLER = Path.of("src", "main", "java", "io", "github", "carlos_emr",
            "carlos", "encounter", "oscarConsultationRequest", "pageUtil",
            "CarlosConsultationFormRequestViewModelAssembler.java");
    private static final Path CONSULT_REQUEST_JS =
            Path.of("src", "main", "webapp", "js", "encounter", "carlosConsultationFormRequest.js");
    private static final Path CONSULT_ATTACHMENTS_JS =
            Path.of("src", "main", "webapp", "js", "encounter", "carlosConsultationFormAttachments.js");
    private static final Path EFORM_FLOATING_TOOLBAR_JS =
            Path.of("src", "main", "webapp", "eform", "eformFloatingToolbar", "eform_floating_toolbar.js");

    @Test
    @DisplayName("Attachment selector should render with consult read access and disable selection without write access")
    void shouldRenderAttachmentSelectorReadOnly_withoutConsultWriteAccess() throws Exception {
        String jsp = normalizeWhitespace(Files.readString(ATTACH_DOCUMENT_JSP, StandardCharsets.UTF_8));
        String controller = normalizeWhitespace(Files.readString(ATTACHMENT_PICKER_CONTROLLER, StandardCharsets.UTF_8));

        assertThat(controller)
                // The picker is shared by consultations, eForms and ticklers (#3984); each route enforces its object.
                .contains("private static final String CONSULTATIONS = \"_con\";")
                .contains("private static final String EFORMS = \"_eform\";")
                .contains("private static final String TICKLERS = \"_tickler\";")
                .contains("require(user, securityObject, patient);");
        assertThat(jsp)
                .doesNotContain("<security:oscarSec")
                .contains("<c:set var=\"attachmentSelectionDisabled\" value=\"${canManageAttachments ne true}\"/>")
                .contains("<c:if test=\"${attachmentSelectionDisabled}\">disabled=\"disabled\"</c:if>");
    }

    @Test
    @DisplayName("Attachment selector should include demographic context on preview requests")
    void shouldIncludeDemographicContext_onPreviewRequests() throws Exception {
        String jsp = normalizeWhitespace(Files.readString(ATTACH_DOCUMENT_JSP, StandardCharsets.UTF_8));

        String demographic = "&demographicNo=${carlos:forUriComponent(demographicNo)}";
        assertThat(jsp)
                .contains("var=\"eFormPreview\">previewEForm?eFormId=${carlos:forUriComponent(eForm.id)}"
                        + demographic + "</c:set>")
                .contains("var=\"documentPreview\">previewStoredDocument?eDocId=${carlos:forUriComponent(document.docId)}"
                        + demographic + "</c:set>")
                .contains("var=\"labPreview\">previewLabReport?labType=${carlos:forUriComponent(lab.labType)}"
                        + "&segmentId=${carlos:forUriComponent(lab.segmentID)}"
                        + demographic + "</c:set>")
                .contains("var=\"labVersionPreview\">previewLabReport?labType=${carlos:forUriComponent(lab.labType)}"
                        + "&segmentId=${carlos:forUriComponent(version.key)}"
                        + demographic + "</c:set>")
                .contains("var=\"hrmPreview\">previewHrmReport?hrmId=${carlos:forUriComponent(hrm['id'])}"
                        + demographic + "</c:set>")
                .contains("var=\"hrmVersionPreview\">previewHrmReport?hrmId=${carlos:forUriComponent(hrmVersionId)}"
                        + demographic + "</c:set>")
                .contains("var=\"formPreview\">previewEncounterForm?formId=${carlos:forUriComponent(form.formId)}"
                        + "&formName=${carlos:forUriComponent(form.formName)}"
                        + demographic + "</c:set>")
                .contains("data-preview-url=\"${carlos:forHtmlAttribute(eFormPreview)}\"")
                .contains("data-preview-url=\"${carlos:forHtmlAttribute(documentPreview)}\"")
                .contains("data-preview-url=\"${carlos:forHtmlAttribute(labPreview)}\"")
                .contains("data-preview-url=\"${carlos:forHtmlAttribute(labVersionPreview)}\"")
                .contains("data-preview-url=\"${carlos:forHtmlAttribute(hrmPreview)}\"")
                .contains("data-preview-url=\"${carlos:forHtmlAttribute(hrmVersionPreview)}\"")
                .contains("data-preview-url=\"${carlos:forHtmlAttribute(formPreview)}\"")
                .doesNotContain("onclick=\"");
    }

    @Test
    @DisplayName("Attachment preview URLs should encode dynamic form parameters")
    void shouldEncodeDynamicParameters_inFormPreviewUrls() throws Exception {
        String attachmentsJs = normalizeWhitespace(Files.readString(CONSULT_ATTACHMENTS_JS, StandardCharsets.UTF_8));
        String floatingToolbarJs = normalizeWhitespace(Files.readString(EFORM_FLOATING_TOOLBAR_JS, StandardCharsets.UTF_8));

        String preview = "'previewEncounterForm?formId=' + encodeURIComponent(formValue)"
                + " + '&formName=' + encodeURIComponent(formName)"
                + " + '&demographicNo=' + encodeURIComponent(demographicNo)";
        assertThat(attachmentsJs).contains(preview);
        assertThat(floatingToolbarJs).contains(preview);
    }

    @Test
    @DisplayName("Consult page should expose attachment panel without gating it on consult write")
    void shouldExposeAttachmentPanel_withConsultReadAccess() throws Exception {
        String assembler = normalizeWhitespace(Files.readString(CONSULT_ASSEMBLER, StandardCharsets.UTF_8));
        String jsp = normalizeWhitespace(Files.readString(CONSULT_JSP, StandardCharsets.UTF_8));
        int panelStart = jsp.indexOf("id=\"attachedDocumentTable\"");
        int panelEnd = jsp.indexOf("id=\"attachedEFormsTable\"", panelStart);

        assertThat(assembler)
                .contains("String consultSecurityTarget = StringUtils.isNullOrEmpty(demo) ? null : demo;")
                .contains("securityInfoManager.hasPrivilege(user, \"_con\", SecurityInfoManager.READ, consultSecurityTarget)")
                .contains("thisForm.iseReferral()");
        assertThat(panelStart).isPositive();
        assertThat(panelEnd).isGreaterThan(panelStart);
        assertThat(jsp.substring(panelStart, panelEnd))
                .contains("id=\"attachDocumentPanelBtn\"")
                .contains("<c:if test=\"${page.eReferral}\">")
                .contains("id=\"isOceanEReferral\"")
                .doesNotContain("canWriteConsult");
        assertThat(jsp).doesNotContain("<security:oscarSec roleName");
    }

    @Test
    @DisplayName("Consult page should authorize the resolved request demographic before loading patient data")
    void shouldAuthorizeResolvedRequestDemographic_beforeLoadingPatientData() throws Exception {
        String assembler = normalizeWhitespace(Files.readString(CONSULT_ASSEMBLER, StandardCharsets.UTF_8));
        int open = assembler.indexOf("editSnapshot = editSnapshotLoader.load(");
        int authorizedPatient = assembler.indexOf("verifiedConsultPatient = editSnapshot.patient();");
        int demographic = assembler.indexOf("Demographic demographic = demographicManager.getDemographic(user, verifiedConsultPatient);");
        assertThat(open).isGreaterThanOrEqualTo(0);
        assertThat(authorizedPatient).isGreaterThan(open);
        assertThat(demographic).isGreaterThan(authorizedPatient);
        assertThat(assembler)
                .contains("String demo = verifiedConsultPatient == null ? null : verifiedConsultPatient.toString();")
                .contains("editSnapshot.storedHrms()")
                .contains("thisForm = editSnapshot.form();")
                .doesNotContain("consultUtil.estRequestFromId(", ".fillFormValues(LoggedInInfo");
    }

    @Test
    @DisplayName("Consult page should not expose write-only actions in read-only mode")
    void shouldGateWriteOnlyConsultActions_withConsultWriteAccess() throws Exception {
        String assembler = normalizeWhitespace(Files.readString(CONSULT_ASSEMBLER, StandardCharsets.UTF_8));
        String jsp = normalizeWhitespace(Files.readString(CONSULT_JSP, StandardCharsets.UTF_8));
        String attachmentsJs = normalizeWhitespace(Files.readString(CONSULT_ATTACHMENTS_JS, StandardCharsets.UTF_8));

        assertThat(assembler)
                .contains("canWriteConsult && thisForm.geteReferralId() == null");
        assertThat(jsp)
                .contains("<c:if test=\"${page.showActionButtons}\">")
                .contains("<c:if test=\"${page.showEditControls}\">");
        assertThat(attachmentsJs)
                .contains("if (settings.canWriteConsult && isOceanEReferral !== null"
                        + " && isOceanEReferral.value.toLowerCase() === 'true'"
                        + " && typeof window.attachOceanAttachments === 'function')")
                .contains("window.attachOceanAttachments();");
    }

    @Test
    @DisplayName("Consult page should disable editable fields without consult write access")
    void shouldDisableEditableConsultFields_withoutConsultWriteAccess() throws Exception {
        String assembler = normalizeWhitespace(Files.readString(CONSULT_ASSEMBLER, StandardCharsets.UTF_8));
        String requestJs = normalizeWhitespace(Files.readString(CONSULT_REQUEST_JS, StandardCharsets.UTF_8));
        String attachmentsJs = normalizeWhitespace(Files.readString(CONSULT_ATTACHMENTS_JS, StandardCharsets.UTF_8));

        assertThat(assembler)
                .contains("boolean readOnlyConsult = !canWriteConsult;")
                .contains("boolean disableFields = readOnlyConsult || thisForm.iseReferral();")
                .contains("if (canWriteConsult && effectiveRequestId == null && demo != null");
        assertThat(requestJs)
                .contains("if (!settings.disableFields || !formEl) return;")
                .contains("if (settings.readOnlyConsult) return;")
                .contains("if (!settings.readOnlyConsult && formEl.elements.providerNo)")
                .contains("disableIfExists(document.getElementById('providerNoSelect'), disabled);");
        assertThat(attachmentsJs)
                .contains("if (settings.disableFields === true) { jQuery(\"#formList input[type='checkbox']\").prop('disabled', true); }");
    }

    private static String normalizeWhitespace(String value) {
        return value.replaceAll("\\s+", " ").trim();
    }
}
