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

import io.github.carlos_emr.carlos.eform.EFormInstanceService;
import java.util.HashMap;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.eform.EFormLoader;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;
import io.github.carlos_emr.carlos.encounter.data.EctProgramManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.EmailManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The eForm template write must survive a refused eDoc render.
 *
 * <p>{@code EFormUtil.writeEformTemplate} is the only thing that produces an eForm's CPP and
 * encounter notes — EncounterNote, SocHistory, FamHistory, MedHistory, OngoingConcerns, RiskFactors,
 * Reminders, OMeds — plus any template-declared document, prevention, message, tickler or consult
 * request. It has exactly one call site.</p>
 *
 * <p>It used to sit in the final {@code else} of the workflow chain, which the save-as-eDoc branch's
 * approval return jumped over: an eForm saved as an eDoc, refused by the completeness gate and then
 * approved, created the eDoc, reported success, auto-closed, and left the chart notes permanently
 * unwritten. Nothing re-runs them — {@code writeEformTemplate} assigns a fresh UUID and persists
 * unconditionally, so a later retry would duplicate rather than reconcile.</p>
 *
 * <p>The second and third tests are the other half of the contract. Hoisting the write without
 * carrying the chain's condition would run it on the fax/print/download/email paths too, and because
 * it is not idempotent that would duplicate every note — a worse defect than the one being fixed.</p>
 *
 * @since 2026-07-27
 */
@DisplayName("AddEForm2Action template write")
@Tag("unit")
@Tag("eform")
class AddEForm2ActionTemplateWriteUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<EFormUtil> eFormUtilMock;
    private MockedStatic<EFormLoader> eFormLoaderMock;
    private MockedStatic<WebApplicationContextUtils> webApplicationContextUtilsMock;
    private AutoCloseable mockitoMocks;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private EformDataManager mockEformDataManager;
    @Mock private DocumentAttachmentManager mockDocumentAttachmentManager;
    @Mock private EmailManager mockEmailManager;    @Mock private EFormRenderApprovalService mockRenderApprovalService;
    @Mock private DemographicManager mockDemographicManager;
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
        // AddEForm2Action's constructor resolves this via SpringUtils regardless of the path taken.
        registerMock(EmailManager.class, mockEmailManager);
        // Reached through the template-write path this test exists to exercise.
        registerMock(DemographicManager.class, mockDemographicManager);
        // Resolved by offerEDocApproval when the render is refused.
        registerMock(EFormRenderApprovalService.class, mockRenderApprovalService);

        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("doc1");

        eFormUtilMock = mockStatic(EFormUtil.class);
        HashMap<String, Object> eformData = new HashMap<>();
        eformData.put("formName", "TestForm");
        eformData.put("formHtml", "<!--<template>chart</template>-->");
        registerMock(EFormInstanceService.class, mock(EFormInstanceService.class));
        eFormUtilMock.when(() -> EFormUtil.findIgnoreCase(anyString(), anyString(),
                org.mockito.ArgumentMatchers.anyInt())).thenCallRealMethod();
        eformData.put("formSubject", "");
        eformData.put("formDate", "");
        eformData.put("formFileName", "test.html");
        eformData.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(eformData);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);

        eFormLoaderMock = mockStatic(EFormLoader.class);
        eFormLoaderMock.when(EFormLoader::getInstance).thenReturn(mock(EFormLoader.class));
        eFormLoaderMock.when(EFormLoader::getOpener).thenReturn("oscarOPEN=");

        // EctProgram resolves its manager from the SERVLET CONTEXT, not SpringUtils, so
        // registerMock cannot reach it and an unmocked lookup NPEs on the mock request's context.
        // An empty program list makes getProgram(...) return "0" without touching a database.
        EctProgramManager programManager = mock(EctProgramManager.class);
        when(programManager.getProgramBeans(anyString(), isNull())).thenReturn(java.util.List.of());
        WebApplicationContext applicationContext = mock(WebApplicationContext.class);
        when(applicationContext.getBean("ectProgramManager")).thenReturn(programManager);
        webApplicationContextUtilsMock = mockStatic(WebApplicationContextUtils.class);
        webApplicationContextUtilsMock
                .when(() -> WebApplicationContextUtils.getWebApplicationContext(any()))
                .thenReturn(applicationContext);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockEformDataManager.saveEformData(any(LoggedInInfo.class), any())).thenReturn(42);
        // execute() feeds the demographic to MatchManager after the template write; a null one NPEs
        // there, which would mask the assertion this test is actually making.
        Demographic client = new Demographic();
        client.setDemographicNo(123);
        when(mockDemographicManager.getDemographic(any(LoggedInInfo.class), anyString())).thenReturn(client);

        mockRequest.setParameter("efmfid", "1");
        mockRequest.setParameter("efmdemographic_no", "123");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), eq("123"))).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(LoggedInInfo.class), eq(Integer.valueOf("123")))).thenReturn(true);
        mockRequest.setParameter(io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.PARAMETER,
                io.github.carlos_emr.carlos.eform.EFormSubmissionGuard.issue(mockRequest.getSession(),
                        mockRequest.getParameter("efmfid"), "123"));
    }

    @AfterEach
    void tearDown() throws Exception {
        if (webApplicationContextUtilsMock != null) webApplicationContextUtilsMock.close();
        if (eFormLoaderMock != null) eFormLoaderMock.close();
        if (eFormUtilMock != null) eFormUtilMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoMocks != null) mockitoMocks.close();
    }

    @ParameterizedTest
    @CsvSource({
            "OPR-2017, Custom title, Draft copy, ''",
            "Renamed, OPR-2017, Draft copy, ''",
            "OPR-2017, OPR-2017, Provider:MRP, Yes",
            "Postpartum Visit, Postnatal_Visit, Draft copy, Yes"
    })
    void shouldClearInheritedSignatureOnly_whenSavingOprDraft(String name, String title, String subject,
                                                             String expected) throws Exception {
        HashMap<String, Object> template = new HashMap<>();
        template.put("formName", name);
        template.put("formFileName", "OPR v1.55");
        template.put("formHtml", "<title>" + title + "</title>"
                + "<form id='OPR'><input type='hidden' name='frm_signSaved' value='Yes'></form>");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(template);
        mockRequest.setParameter("subject", subject);
        mockRequest.setParameter("frm_signSaved", "Yes");

        new AddEForm2Action().execute();

        var saved = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.eform.data.EForm.class);
        verify(mockEformDataManager).saveEformData(any(LoggedInInfo.class), saved.capture());
        assertThat(saved.getValue().getFormSubject()).isEqualTo(subject);
        assertThat(org.jsoup.Jsoup.parse(saved.getValue().getFormHtml())
                .selectFirst("input[name=frm_signSaved]").val()).isEqualTo(expected);
        var names = org.mockito.ArgumentCaptor.forClass(java.util.ArrayList.class);
        var values = org.mockito.ArgumentCaptor.forClass(java.util.ArrayList.class);
        eFormUtilMock.verify(() -> EFormUtil.addEFormValues(names.capture(), values.capture(), eq(42), eq(1), eq(123)));
        if (expected.isEmpty()) {
            assertThat(names.getValue()).doesNotContain("frm_signSaved");
        } else {
            assertThat(values.getValue().get(names.getValue().indexOf("frm_signSaved"))).isEqualTo(expected);
        }
    }

    @Test
    void shouldRetainExplicitClearsInSavedMarkup_withoutClearingAbsentFields() throws Exception {
        eFormUtilMock.close();
        eFormUtilMock = mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);
        eFormUtilMock.when(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .then(invocation -> null);
        HashMap<String, Object> template = new HashMap<>();
        template.put("formName", "Clear defaults");
        template.put("formHtml", "<html><body><input name='cleared' value='X'><input name='absent' value='X'></body></html>");
        template.put("formSubject", "");
        template.put("formDate", "");
        template.put("formFileName", "clear.html");
        template.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(template);
        mockRequest.setParameter("cleared", "");
        mockRequest.setParameter("whitespace", " \t ");
        mockRequest.setParameter("retained", " X ");
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("synthetic render failure"))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());
        AddEForm2Action action = spy(new AddEForm2Action());
        doReturn("Synthetic post-save failure").when(action).getText(anyString());
        action.execute();
        var names = org.mockito.ArgumentCaptor.forClass(java.util.ArrayList.class);
        var values = org.mockito.ArgumentCaptor.forClass(java.util.ArrayList.class);
        eFormUtilMock.verify(() -> EFormUtil.addEFormValues(names.capture(), values.capture(), eq(42), eq(1), eq(123)));
        assertThat(names.getValue()).doesNotContain("cleared", "whitespace", "absent");
        assertThat(values.getValue().get(names.getValue().indexOf("retained"))).isEqualTo(" X ");
        var savedForm = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.eform.data.EForm.class);
        verify(mockEformDataManager).saveEformData(any(LoggedInInfo.class), savedForm.capture());
        org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(savedForm.getValue().getFormHtml());
        assertThat(html.selectFirst("input[name=cleared]").val()).isEmpty();
        assertThat(html.selectFirst("input[name=absent]").val()).isEqualTo("X");
    }

    /**
     * A select submitted blank is forwarded like any other explicit clear. Its options carry no
     * {@code value} attribute, which jsoup reads as an empty string, so the save once marked every
     * option selected and the reopened form showed the last one.
     */
    @Test
    void shouldSelectOnlySubmittedOptions_whenSelectIsSubmittedBlankOrMultiple() throws Exception {
        eFormUtilMock.close();
        eFormUtilMock = mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);
        eFormUtilMock.when(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .then(invocation -> null);
        HashMap<String, Object> template = new HashMap<>();
        template.put("formName", "Select restore");
        template.put("formHtml", "<html><body>"
                + "<select name='blank'><option></option><option>Yes</option><option>No</option></select>"
                + "<select name='chosen'><option></option><option>Yes</option><option>No</option></select>"
                + "<select name='many' multiple><option>a</option><option value='b'>B</option><option selected>c</option></select>"
                + "</body></html>");
        template.put("formSubject", "");
        template.put("formDate", "");
        template.put("formFileName", "select.html");
        template.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(template);
        mockRequest.setParameter("blank", "");
        mockRequest.setParameter("chosen", "Yes");
        mockRequest.setParameter("many", "a", "b");
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("synthetic render failure"))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());
        AddEForm2Action action = spy(new AddEForm2Action());
        doReturn("Synthetic post-save failure").when(action).getText(anyString());

        action.execute();

        var savedForm = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.eform.data.EForm.class);
        verify(mockEformDataManager).saveEformData(any(LoggedInInfo.class), savedForm.capture());
        org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(savedForm.getValue().getFormHtml());
        assertThat(html.select("select[name=blank] option[selected]").eachText()).isEmpty();
        assertThat(html.select("select[name=blank] option[selected]")).hasSize(1);
        assertThat(html.select("select[name=blank] option").first().hasAttr("selected")).isTrue();
        assertThat(html.select("select[name=chosen] option[selected]").eachText()).containsExactly("Yes");
        assertThat(html.select("select[name=many] option[selected]").eachText()).containsExactly("a", "B");
        // The value rows keep one value per field, as before.
        var names = org.mockito.ArgumentCaptor.forClass(java.util.ArrayList.class);
        var values = org.mockito.ArgumentCaptor.forClass(java.util.ArrayList.class);
        eFormUtilMock.verify(() -> EFormUtil.addEFormValues(names.capture(), values.capture(), eq(42), eq(1), eq(123)));
        assertThat(names.getValue()).doesNotContain("blank");
        assertThat(values.getValue().get(names.getValue().indexOf("many"))).isEqualTo("a");
    }

    /**
     * The page reports which boxes and lists it showed empty, since a browser posts nothing for them.
     * The report shapes the stored form only: it is no field, so it gets no value row.
     */
    @Test
    void shouldStoreBoxesAndListsAsShown_fromThePagesReport() throws Exception {
        eFormUtilMock.close();
        eFormUtilMock = mockStatic(EFormUtil.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        eFormUtilMock.when(() -> EFormUtil.addEFormValues(any(), any(), anyInt(), anyInt(), anyInt()))
                .then(invocation -> null);
        eFormUtilMock.when(() -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()))
                .then(invocation -> null);
        HashMap<String, Object> template = new HashMap<>();
        template.put("formName", "Boxes");
        template.put("formHtml", "<html><body><form>"
                + "<input type='checkbox' id='cleared' name='cleared' checked>"
                + "<input type='checkbox' id='offByScript' name='offByScript' checked>"
                + "<input type='checkbox' id='first' name='shared'><input type='checkbox' id='second' name='shared'>"
                + "<select name='many' multiple><option selected>a</option></select>"
                + "</form></body></html>");
        template.put("formSubject", "");
        template.put("formDate", "");
        template.put("formFileName", "boxes.html");
        template.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(template);
        mockRequest.setParameter("shared", "on");
        mockRequest.setParameter("carlos-choice-state", choiceState(
                "{\"boxes\":{\"cleared\":\"0\",\"shared\":\"01\"},\"emptyLists\":[\"many\"]}"));
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("synthetic render failure"))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());
        AddEForm2Action action = spy(new AddEForm2Action());
        doReturn("Synthetic post-save failure").when(action).getText(anyString());

        action.execute();

        var savedForm = org.mockito.ArgumentCaptor.forClass(io.github.carlos_emr.carlos.eform.data.EForm.class);
        verify(mockEformDataManager).saveEformData(any(LoggedInInfo.class), savedForm.capture());
        org.jsoup.nodes.Document html = org.jsoup.Jsoup.parse(savedForm.getValue().getFormHtml());
        assertThat(html.select("input[checked]").eachAttr("id")).containsExactly("offByScript", "second");
        assertThat(html.select("option[selected]")).isEmpty();
        var names = org.mockito.ArgumentCaptor.forClass(java.util.ArrayList.class);
        eFormUtilMock.verify(() -> EFormUtil.addEFormValues(names.capture(), any(), eq(42), eq(1), eq(123)));
        assertThat(names.getValue()).contains("shared").doesNotContain("carlos-choice-state", "cleared", "many");
    }

    @Test
    void shouldRefuseSave_whenTheReportOfBoxesCannotBeRead() {
        mockRequest.setParameter("carlos-choice-state", choiceState("{\"boxes\":{\"FAKE-field\":\"maybe\"},\"emptyLists\":[]}"));
        AddEForm2Action action = spy(new AddEForm2Action());
        doReturn("FAKE refusal").when(action).getText("eform.submitProseRefused");

        assertThat(action.execute()).isEqualTo("none");

        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockEformDataManager, never()).saveEformData(any(), any());
        verifyTemplateWritten(false);
    }

    private static String choiceState(String json) {
        return java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void shouldWriteChartTemplateOnlyOnce_whenSubmissionIsReplayed() throws Exception {
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("synthetic render failure"))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());
        AddEForm2Action action = spy(new AddEForm2Action());
        doReturn("Check the patient eForms before reopening")
                .when(action).getText("eform.submitUnavailable");
        assertThat(action.execute()).isEqualTo("error");
        assertThat(action.execute()).isEqualTo("none");
        verifyTemplateWritten(true);
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
    }

    /**
     * A template whose stored file name is refused is answered before anything is stored, and the
     * answer must carry a failure status as well as the error page. The OSCAR 19 Rourke 2014 Sign &amp;
     * Save posts in the background and treats any 2xx answer as a completed save: it then opens the
     * next form, and when that form is not installed its notice tells the clinician the save is safe.
     */
    @Test
    @DisplayName("should answer with a failure status and write nothing when the template file name is refused")
    void shouldAnswerWithFailureStatus_whenTemplateFileNameIsRefused() throws Exception {
        HashMap<String, Object> template = new HashMap<>();
        template.put("formName", "Refused template");
        template.put("formHtml", "<html><body><input name='field' value=''></body></html>");
        template.put("formSubject", "");
        template.put("formDate", "");
        template.put("formFileName", ".hidden.html");
        template.put("formCreator", "doc1");
        eFormUtilMock.when(() -> EFormUtil.loadEForm(anyString())).thenReturn(template);

        assertThat(new AddEForm2Action().execute()).isEqualTo("error");

        assertThat(mockResponse.getStatus()).isEqualTo(500);
        assertThat(mockRequest.getAttribute("error")).isEqualTo("true");
        assertThat((String) mockRequest.getAttribute("errorMessage")).isNotBlank();
        verify(mockEformDataManager, never()).saveEformData(any(), any());
        verifyTemplateWritten(false);
    }

    @Test
    @DisplayName("should refuse the save before anything is stored when the session has no logged-in user")
    void shouldRefuseSave_whenSessionHasNoLoggedInUser() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> new AddEForm2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eform)");

        verify(mockEformDataManager, never()).saveEformData(any(), any());
        verifyTemplateWritten(false);
    }

    @Test
    @DisplayName("should refuse the save before anything is stored when the user lacks eForm write access")
    void shouldRefuseSave_whenUserLacksEFormWriteAccess() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> new AddEForm2Action().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_eform)");

        verify(mockEformDataManager, never()).saveEformData(any(), any());
        verifyTemplateWritten(false);
    }

    private void verifyTemplateWritten(boolean expected) {
        eFormUtilMock.verify(
                () -> EFormUtil.writeInstanceTemplate(any(), any(), any(), any(), anyString(), anyString(), anyString()),
                expected ? times(1) : never());
    }

    @Test
    @DisplayName("should still write the eForm template when the eDoc render is refused")
    void shouldStillWriteTemplate_whenEdocRenderRefused() throws Exception {
        mockRequest.setParameter("saveAsEdoc", "true");
        doThrow(new EformContentUnavailableException("incomplete", 42,
                new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false, false)))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());

        AddEForm2Action action = new AddEForm2Action();
        String result = action.execute();

        // The refusal is still offered for approval...
        assertThat(result).isEqualTo("missingContent");
        // ...and the chart notes were written before that return, not skipped by it.
        verifyTemplateWritten(true);
    }

    @Test
    void busyArchivePreservesSavedFormAndTemplateAndContinuesOnlyArchive() throws Exception {
        mockRequest.setParameter("saveAsEdoc", "true");
        mockRequest.setParameter("clinicalNote", "must not be replayed");
        doThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("capacity", true))
                .when(mockDocumentAttachmentManager).saveEFormAsEDoc(any(), any());
        when(mockRenderApprovalService.issueCapacityContinuation(any(), any(), eq(42), eq("123"),
                eq(EFormRenderApprovalService.Operation.EDOC))).thenReturn("continuation-ticket");

        assertThat(new AddEForm2Action().execute()).isEqualTo("renderBusy");
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(mockRequest.getAttribute("renderCapacityAction")).isEqualTo("/eform/saveEFormAsEDoc");
        assertThat(mockRequest.getAttribute("renderCapacityFields")).isEqualTo(java.util.Map.of(
                "fdid", "42", "demographicNo", "123", "renderApproval", "continuation-ticket", "autoClose", "true"));
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        verifyTemplateWritten(true);
    }

    @Test
    void busySubmitAndPdfPreservesSavedFormAndTemplateAndDownloadIntent() throws Exception {
        mockRequest.setParameter("print", "true");
        mockRequest.setParameter("skipSave", "false");
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenThrow(new io.github.carlos_emr.carlos.utility.PDFGenerationException("capacity", true));
        when(mockRenderApprovalService.issueCapacityContinuation(any(), any(), eq(42), eq("123"),
                eq(EFormRenderApprovalService.Operation.DOWNLOAD))).thenReturn("continuation-ticket");

        assertThat(new AddEForm2Action().execute()).isEqualTo("renderBusy");
        assertThat(mockResponse.getStatus()).isEqualTo(503);
        assertThat(mockRequest.getAttribute("renderCapacityAction")).isEqualTo("/eform/downloadEFormPdf");
        assertThat(mockRequest.getAttribute("renderCapacityFields")).isEqualTo(java.util.Map.of(
                "fdid", "42", "demographicNo", "123", "renderApproval", "continuation-ticket", "autoClose", "true"));
        verify(mockEformDataManager, times(1)).saveEformData(any(), any());
        verifyTemplateWritten(true);
    }

    @Test
    @DisplayName("should carry the Submit & PDF auto-close intent into the download approval page")
    void shouldCarryAutoCloseIntoApproval_whenSubmitAndPdfRefused() throws Exception {
        // The approval page posts to eform/downloadEFormPdf, not back to this action, so the only
        // way the approved download can still close the window is for the intent to ride along.
        mockRequest.setParameter("print", "true");
        mockRequest.setParameter("skipSave", "false");
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenThrow(new EformContentUnavailableException("incomplete", 42,
                        new EFormRenderCompletenessReport(1, 0, 0, 0, false, false, false, false, false)));
        when(mockRenderApprovalService.issue(any(), any(), anyInt(), anyString(), any(), any(), any(), anyInt()))
                .thenReturn("ticket");

        String result = new AddEForm2Action().execute();

        assertThat(result).isEqualTo("missingContent");
        assertThat(mockRequest.getAttribute("approvalAutoClose")).isEqualTo("true");
        // Refused or not, the flag that closes THIS response's window is never set on the approval page.
        assertThat(mockRequest.getAttribute("isSuccess_Autoclose")).isNull();
        verifyTemplateWritten(true);
    }

    // There is deliberately no separate "plain save writes the template" test. execute() continues
    // past the write into MatchManager's client matching, which needs real matcher data and NPEs
    // without it — mocking that chain would test PMmodule, not this contract. The eDoc test above
    // already covers the positive case: if the write never ran at all, it would fail.

    @Test
    @DisplayName("should not write the eForm template on the PDF preview path (print with skipSave)")
    void shouldNotWriteTemplate_onPrintPreviewPath() throws Exception {
        // Guards the hoist: the write moved above the eDoc block, and it must still be skipped for
        // the workflow paths that never performed it. writeEformTemplate is not idempotent, so
        // running it here would duplicate every CPP note, tickler and consult request.
        // print=true is the legacy printControl.js alias of the save-and-download workflow, so the
        // path now renders and returns the mapped "download" result instead of an unmapped "print".
        // printControl.js's "PDF" button sends skipSave=true: a preview, not a submission.
        mockRequest.setParameter("print", "true");
        mockRequest.setParameter("skipSave", "true");
        stubPrintRender();

        AddEForm2Action action = new AddEForm2Action();
        String result = action.execute();

        assertThat(result).isEqualTo("download");
        verifyTemplateWritten(false);
    }

    @Test
    @DisplayName("should still write the eForm template on Submit & PDF (print without skipSave)")
    void shouldWriteTemplate_onSubmitAndPdfPath() throws Exception {
        // Before the print alias these buttons reached the server as a plain save (their print flag
        // never arrived), so a generated eForm's configured notes, ticklers and consults were
        // created. "Submit & PDF" is still a submission and must keep those side effects.
        mockRequest.setParameter("print", "true");
        mockRequest.setParameter("skipSave", "false");
        stubPrintRender();

        AddEForm2Action action = new AddEForm2Action();
        String result = action.execute();

        assertThat(result).isEqualTo("download");
        // ...and, like every other submission, the result page closes the window afterwards.
        assertThat(mockRequest.getAttribute("isSuccess_Autoclose")).isEqualTo("true");
        verifyTemplateWritten(true);
    }

    private void stubPrintRender() throws Exception {
        when(mockDocumentAttachmentManager.renderEFormPacketWithCompleteness(any(), any(), isNull()))
                .thenReturn(new EformDataManager.EformPdfRender(java.nio.file.Path.of("letter.pdf"),
                        new EFormRenderCompletenessReport(0, 0, 0, 0, false, false, false, false, false)));
        when(mockDocumentAttachmentManager.convertPDFToBase64(any())).thenReturn("JVBERi0=");
    }
}
