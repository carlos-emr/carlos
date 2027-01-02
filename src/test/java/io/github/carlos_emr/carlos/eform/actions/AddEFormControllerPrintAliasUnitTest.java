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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.eform.actions;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.email.core.EmailComposeStaging;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;


/**
 * {@code print=true} is the legacy contract of {@code library/eforms/printControl.js}: the "PDF" and
 * "Submit &amp; PDF" buttons it injects beside an eForm's SubmitButton. The Rich Text Letter loads that
 * library, and the eForm Generator and Visual Editor emit it into every generated clinic eForm.
 *
 * <p>Until this alias existed the flag resolved to a {@code print} result that {@code eform/addEForm}
 * never declared — an error page after the record had already been saved. In practice that was masked
 * by {@code printControl.js} never appending its hidden input, so the buttons were a plain Save with no
 * PDF. The flag is one more way to ask for the PDF of the toolbar.</p>
 *
 * @since 2026-09-02
 */
@DisplayName("AddEFormController legacy print flag")
@Tag("unit")
@Tag("eform")
class AddEFormControllerPrintAliasUnitTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EFormUtil> eFormUtilMock;
    private MockedStatic<EFormLoader> eFormLoaderMock;
    private AutoCloseable mockitoMocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private EformDataManager mockEformDataManager;
    @Mock private DocumentAttachmentManager mockDocumentAttachmentManager;
    @Mock private EmailManager mockEmailManager;
    @Mock private DemographicManager mockDemographicManager;
    @Mock private EFormRenderApprovalService mockRenderApprovalService;
    @Mock private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoMocks = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(EformDataManager.class, mockEformDataManager);
        var transactions = spy(new io.github.carlos_emr.carlos.test.unit.RecordingTransactionManager());
        registerMock(org.springframework.transaction.PlatformTransactionManager.class, transactions);
        registerMock(DocumentAttachmentManager.class, mockDocumentAttachmentManager);
        registerMock(EmailManager.class, mockEmailManager);
        // generateFileName() resolves the patient's name for the download filename.
        registerMock(DemographicManager.class, mockDemographicManager);
        // offerDownloadApproval() issues the one-time approval ticket when the render is refused.
        registerMock(EFormRenderApprovalService.class, mockRenderApprovalService);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("doc1");

        eFormUtilMock = mockStatic(EFormUtil.class);
        HashMap<String, Object> eformData = new HashMap<>();
        eformData.put("formName", "Rich Text Letter");
        eformData.put("formHtml", "");
        eformData.put("formSubject", "");
        eformData.put("formDate", "");
        eformData.put("formFileName", "RichTextLetter.html");
        eformData.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(eformData);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);

        eFormLoaderMock = mockStatic(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(mock(EFormLoader.class));
        eFormLoaderMock.when(EFormLoader::getOpener).thenReturn("oscarOPEN=");

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockEformDataManager.saveEformData(any(LoggedInInfo.class), any())).thenReturn(42);
        when(mockDemographicManager.getDemographicFormattedName(any(LoggedInInfo.class), anyInt()))
                .thenReturn("SMITH, JANE");

        mockRequest.setParameter("efmfid", "3");
        mockRequest.setParameter("efmdemographic_no", "123");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(Integer.valueOf("123")))).thenReturn(true);
        mockRequest.setParameter(io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.PARAMETER,
                io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.issue(mockRequest.getSession(),
                        mockRequest.getParameter("efmfid"), "123"));
        // What printControl.js's "PDF" button posts, alongside the letter itself.
        mockRequest.setParameter("print", "true");
        mockRequest.setParameter("skipSave", "true");
        mockRequest.setParameter("Letter", "&lt;p&gt;Dear Dr. Smith&lt;/p&gt;");
    }

    @AfterEach
    void tearDown() throws Exception {
        if (eFormLoaderMock != null) eFormLoaderMock.close();
        if (eFormUtilMock != null) eFormUtilMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (mockitoMocks != null) mockitoMocks.close();
    }

    private void stubSuccessfulRender() throws PDFGenerationException {
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenReturn(new EformDataManager.EformPdfRender(Path.of("letter.pdf"),
                        new EFormRenderCompletenessReport(0, 0, 0, 0, false, false, false, false, false)));
        when(mockDocumentAttachmentManager.convertPDFToBase64(any())).thenReturn("JVBERi0=");
    }

    @Test
    @DisplayName("should save and return the mapped download result when the legacy print flag is posted")
    void shouldReturnDownload_whenLegacyPrintFlagPosted() throws Exception {
        stubSuccessfulRender();

        String result = SubmittedEForm.save(mockRequest, mockResponse);

        assertThat(result).isEqualTo(EFormResultPageComposer.STORED_FORM);
        assertThat(mockRequest.getAttribute("isDownload")).isEqualTo("true");
        assertThat(mockRequest.getAttribute("eFormPDF")).isEqualTo("JVBERi0=");
        assertThat((String) mockRequest.getAttribute("eFormPDFName")).endsWith("_SMITH.pdf");
        assertThat(mockRequest.getAttribute("fdid")).isEqualTo("42");
        // "PDF" (skipSave=true) is a preview: the window stays open, so no auto-close flag. The
        // "Submit & PDF" submission (skipSave=false) sets it; AddEFormControllerTemplateWriteUnitTest
        // covers that path because it needs the template-write scaffolding.
        assertThat(mockRequest.getAttribute("isSuccess_Autoclose")).isNull();
        // The render works from the stored record, so the letter is persisted first (skipSave is
        // advisory only) — exactly once.
        verify(mockEformDataManager, times(1)).saveEformData(any(LoggedInInfo.class), any());
        verify(mockDocumentAttachmentManager, times(1))
                .renderEFormPacketWithCompleteness(eq(mockRequest), eq(mockResponse), isNull());
        // Same as every other download/fax/email path: no chart-note template write.
        eFormUtilMock.verify(
                () -> EFormUtil.writeEformTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()),
                never());
    }

    @Test
    @DisplayName("should surface the mapped error result when the print-alias render fails")
    void shouldReturnMappedError_whenPrintRenderFails() throws Exception {
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenThrow(new PDFGenerationException("headless browser unavailable"));

        String result = SubmittedEForm.save(mockRequest, mockResponse);

        assertThat(result).isEqualTo(EFormResultPageComposer.STORED_FORM);
        assertThat(mockRequest.getAttribute("error")).isEqualTo("true");
        assertThat(mockRequest.getAttribute("errorMessage"))
                .isEqualTo("This eForm (and attachments, if applicable) could not be downloaded.");
    }

    @Test
    @DisplayName("should offer the download approval when the print-alias render is incomplete")
    void shouldOfferDownloadApproval_whenPrintRenderIncomplete() throws Exception {
        EFormRenderCompletenessReport report =
                new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false, false);
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenThrow(new EformContentUnavailableException("incomplete", 42, report));
        when(mockRenderApprovalService.issue(any(), any(), anyInt(), anyString(), any(), any(), any(), anyInt()))
                .thenReturn("ticket");

        String result = SubmittedEForm.save(mockRequest, mockResponse);

        assertThat(result).isEqualTo(SubmittedEForm.INCOMPLETE);
        assertThat(mockRequest.getAttribute("approvalAction")).isEqualTo("eform/downloadEFormPdf");
        assertThat(mockRequest.getAttribute("renderApproval")).isEqualTo("ticket");
        // A preview keeps its window open, so the approval page carries no auto-close intent.
        assertThat(mockRequest.getAttribute("approvalAutoClose")).isNull();
    }

    @Test
    void shouldShowOnlyPagesThatExist_afterASave() {
        assertThat(PageRoutes.of("/eform/addEForm").pages()).containsExactlyInAnyOrder(
                "/WEB-INF/jsp/eform/efmshowform_data.jsp", "/WEB-INF/jsp/eform/EFormRenderMissingContent.jsp",
                "/WEB-INF/jsp/eform/EFormRenderCapacity.jsp", "/WEB-INF/jsp/eform/EFormFaxPreparation.jsp",
                "/WEB-INF/jsp/eform/EFormFollowUpNotice.jsp");
    }

    /** What the buttons of the toolbar send instead of the letter's own buttons. */
    private String go(String step, String... values) {
        mockRequest.setContextPath("/carlos");
        mockRequest.removeParameter("print");
        mockRequest.removeParameter("skipSave");
        mockRequest.setParameter(step, "true");
        for (int i = 0; i < values.length; i += 2) {
            mockRequest.setParameter(values[i], values[i + 1]);
        }
        return SubmittedEForm.save(mockRequest, mockResponse);
    }

    @Test
    void shouldGoToTheFax_withTheRecipientThatTheFormNames() {
        assertThat(go("faxEForm", "recipient", "FAKE & Smith", "recipientFaxNumber", "555 1234", "letterheadFax", "Clinic#1"))
                .isEqualTo(SubmittedEForm.FAX);
        assertThat(mockRequest.getAttribute("preparedFaxTarget")).isEqualTo("/carlos/fax/PrepareFax?"
                + "transactionId=42&transactionType=EFORM&demographicNo=123&recipient=FAKE+%26+Smith"
                + "&recipientFaxNumber=555+1234&letterheadFax=Clinic%231");
        assertThat(mockResponse.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(mockResponse.getStatus()).isEqualTo(200);
    }

    @Test
    void shouldGoToTheFax_withoutARecipient() {
        assertThat(go("faxEForm", "recipient", "")).isEqualTo(SubmittedEForm.FAX);
        assertThat(mockRequest.getAttribute("preparedFaxTarget").toString()).endsWith("&demographicNo=123");
    }

    /** The fields of the letter would be sent a second time, past the rules of the firewall for them. */
    @Test
    void shouldSendNoFieldOfTheForm_toTheFax() throws IOException {
        String jsp = Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/eform/EFormFaxPreparation.jsp"));
        String script = Files.readString(Path.of("src/main/webapp/js/eform/eformFaxPreparation.js"));
        assertThat(jsp).contains("method=\"post\"", "<csrf:tokenname/>", "<csrf:tokenvalue/>",
                "${requestScope.preparedFaxTarget}", "context=\"htmlAttribute\"",
                "id=\"eform-fax-preparation\"",
                "<carlos:script src=\"/js/eform/eformFaxPreparation.js\" defer=\"defer\"/>");
        assertThat(jsp).doesNotContain("paramValues", "parameterMap", "carlos-image-link", "sendRedirect");
        assertThat(jsp.split("<input ", -1)).hasSize(2);
        assertThat(script).contains("document.getElementById('eform-fax-preparation')", "form.requestSubmit()");
    }

    @Test
    void shouldGoToTheEmail_withTheDraftOfThisWindow() {
        String target = go("emailEForm", "docNo", "11");
        assertThat(target).startsWith("redirect:/email/emailComposeAction?draft=");
        var draft = EmailComposeStaging.take(mockRequest.getSession(), target.substring(target.lastIndexOf('=') + 1));
        assertThat(draft.fdid()).isEqualTo("42");
        assertThat(draft.demographicNo()).isEqualTo("123");
        assertThat(draft.attachedDocuments()).containsExactly("11");
    }
}
