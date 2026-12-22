/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.web;

import org.junit.jupiter.params.provider.NullSource;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import org.springframework.mock.web.MockHttpSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.commn.model.FormBPMH;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Opening and saving the BPMH form (#4731): {@code fetch()} used a handler field that only
 * {@code save()} and {@code print()} set, so every open threw {@code NullPointerException}; the
 * page read a bean nothing exposed; and the save redirect left the application's context path.
 */
@DisplayName("BpmhFormRetrieve2Action Tests")
@Tag("unit")
@Tag("form")
class BpmhFormRetrieve2ActionUnitTest extends CarlosUnitTestBase {

    private MockedStatic<ServletActionContext> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;

    @Mock
    private SecurityInfoManager securityInfoManager;
    @Mock
    private LoggedInInfo loggedInInfo;
    @Mock
    private HttpServletRequest request;
    @Mock
    private HttpServletResponse response;
    @Mock
    private BpmhForm2Handler handler;

    private final io.github.carlos_emr.carlos.commn.model.Provider preparer =
            new io.github.carlos_emr.carlos.commn.model.Provider();
    private final BpmhForm2Bean filled = new BpmhForm2Bean();
    private BpmhForm2Bean handedToHandler;
    private BpmhFormRetrieve2Action action;
    private boolean reviewTransactionActive;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        var ledger = io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.class;
        registerMock(ledger, mock(ledger));
        servletActionContextMock = mockStatic(ServletActionContext.class);
        servletActionContextMock.when(ServletActionContext::getRequest).thenReturn(request);
        servletActionContextMock.when(ServletActionContext::getResponse).thenReturn(response);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), anyInt())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_form"), eq("r"), org.mockito.ArgumentMatchers.nullable(Integer.class))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_form"), eq("w"), anyInt())).thenReturn(true);
        when(handler.getBpmhFormBean()).thenReturn(filled);
        var session = new MockHttpSession();
        when(request.getSession()).thenReturn(session);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("001");
        preparer.setProviderNo("001");
        when(loggedInInfo.getLoggedInProvider()).thenReturn(preparer);
        when(request.getParameter(FormSubmissionGuard.PARAMETER)).thenReturn(
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BPMH_REVIEW, "1001/001"));

        action = new BpmhFormRetrieve2Action() {
            @Override
            <T> T inReviewTransaction(java.util.function.Supplier<T> work) {
                assertThat(reviewTransactionActive).isFalse();
                reviewTransactionActive = true;
                try {
                    return work.get();
                } finally {
                    reviewTransactionActive = false;
                }
            }

            @Override
            BpmhForm2Handler newHandler(BpmhForm2Bean bean) {
                handedToHandler = bean;
                return handler;
            }
        };
    }

    @AfterEach
    void tearDown() throws Exception {
        loggedInInfoMock.close();
        servletActionContextMock.close();
        mocks.close();
        ActionContext.clear();
    }

    @Test
    void shouldOpenNewForm_forPatientWithoutSavedForm() {
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("0");

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        assertThat(handedToHandler).isNotNull();
        verify(handler).setDemographicNo(1001);
        verify(handler, never()).setFormHistory(any());
        verify(handler).populateFormBean();
        verify(request).setAttribute("bpmh", filled);
        var token = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(request).setAttribute(eq("bpmhSubmissionToken"), token.capture());
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token.getValue(), FormSubmissionGuard.Scope.BPMH_REVIEW, "1001/001", 0);
        assertThat(attempt.verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        attempt.claim().close();
        assertThat(filled.getFormId()).as("a new form is id 0, which the page offers Save for").isEqualTo("0");
        assertThat(filled.getProvider()).isSameAs(preparer);
        assertThat(filled.getFormDate()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"fetch", "print"})
    void shouldShowAReviewNoticeWithoutRenderingMedicationOrPrinting_whenSavedHistoryIsUnreadable(String method) throws Exception {
        var saved = new FormBPMH();
        saved.setDemographicNo(1001);
        when(handler.getFormHistory()).thenReturn(saved);
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("7");
        when(request.getParameter("method")).thenReturn(method);
        when(request.getMethod()).thenReturn("print".equals(method) ? "POST" : "GET");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("7");
        action.setForm(posted);
        org.mockito.Mockito.doThrow(BpmhForm2Handler.UnreadableMedicationHistory.class).when(handler).populateFormBean();

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(HttpServletResponse.SC_CONFLICT);
        verify(request).setAttribute("bpmhUnreadableHistory", true);
        verify(request, never()).setAttribute(eq("bpmh"), any());
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldOpenSavedForm_whenFormIdGiven() {
        FormBPMH saved = new FormBPMH();
        saved.setDemographicNo(1001);
        when(handler.getFormHistory()).thenReturn(saved);
        var originalPreparer = new io.github.carlos_emr.carlos.commn.model.Provider();
        originalPreparer.setProviderNo("002");
        filled.setProvider(originalPreparer);
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("7");

        String result = action.execute();
        assertThat(filled.getProvider()).isSameAs(originalPreparer);

        assertThat(result).isEqualTo(ActionSupport.SUCCESS);
        verify(handler).setFormHistory(7);
        verify(handler).populateFormBean();
        verify(request).setAttribute("bpmh", filled);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"", "invalid", "00", "+0", "-1"})
    void shouldRejectAnInvalidFormIdentifier_beforeSaving(String formId) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        var posted = new BpmhForm2Bean();
        posted.setFormId(formId);
        posted.setDemographicNo("1001");
        action.setForm(posted);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(400);
        verify(handler, never()).savePreparedHistory(any());
    }

    @Test
    void shouldRedirectWithinContextPath_afterSave() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        when(request.getContextPath()).thenReturn("/carlos");
        when(handler.savePreparedHistory(org.mockito.ArgumentMatchers.any())).thenReturn(42);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);

        String result = action.execute();

        assertThat(result).isEqualTo(ActionSupport.NONE);
        assertThat(handedToHandler).isNotSameAs(posted);
        assertThat(handedToHandler.getDemographicNo()).isEqualTo("1001");
        verify(handler).setDemographicNo(1001);
        verify(handler).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        assertThat(filled.getFormDate()).as("the saved copy carries the date it was prepared").isNotNull();
        assertThat(filled.getEditDate()).isNotNull();
        verify(response).sendRedirect("/carlos/formBPMH?method=fetch&demographic_no=1001&formId=42&provNo=");
    }

    @Test
    void shouldReturnTheFirstHistory_afterALostSaveRedirect() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        when(request.getContextPath()).thenReturn("/carlos");
        when(handler.savePreparedHistory(org.mockito.ArgumentMatchers.any())).thenReturn(42);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("old chart");
        filled.setReviewToken("current chart");
        action.setForm(posted);
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(409);
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());

        posted.setReviewToken("current chart");
        String target = "/carlos/formBPMH?method=fetch&demographic_no=1001&formId=42&provNo=";
        org.mockito.Mockito.doThrow(new java.io.IOException("connection closed")).doNothing().when(response).sendRedirect(target);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).sendError(500);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(handler).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        verify(response, org.mockito.Mockito.times(2)).sendRedirect(target);
    }

    @ParameterizedTest
    @ValueSource(strings = {"print", "save"})
    void shouldRedisplayACorrectedDraftAfterItsEarlierVersionWasSaved(String method) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        when(handler.savePreparedHistory(any())).thenReturn(42);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        var row = new BpmhDrug();
        row.setReportedMedication("Reported medication");
        row.setPatientReportedUse("One daily");
        posted.setDrugs(new java.util.ArrayList<>(java.util.List.of(row)));
        action.setForm(posted);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        row.setPatientReportedUse("One every other day");
        when(request.getParameter("method")).thenReturn(method);
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhSavedDraftChanged", true);
        verify(request).setAttribute("bpmh", filled);
        assertThat(handedToHandler.getDrugs().getFirst().getPatientReportedUse()).isEqualTo("One every other day");
        verify(handler).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
        verify(handler, never()).setFormHistory(42);
        var tokens = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(request, times(2)).setAttribute(eq("bpmhSubmissionToken"), tokens.capture());
        assertThat(tokens.getAllValues().get(1)).isNotEqualTo(tokens.getAllValues().get(0));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.NullSource
    @ValueSource(strings = {"wrong token", "another-patient", "another-provider"})
    void shouldRefuseANewSnapshot_whenTheSubmissionTokenIsMissingOrMisbound(String token) {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        if ("another-patient".equals(token) || "another-provider".equals(token)) {
            token = FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.BPMH_REVIEW,
                    "another-patient".equals(token) ? "1002/001" : "1001/002");
        }
        when(request.getParameter(FormSubmissionGuard.PARAMETER)).thenReturn(token);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        action.setForm(posted);
        assertThat(action.execute()).isEqualTo(FormSubmissionGuard.REFUSED_RESULT);
        verify(response).setStatus(409);
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldKeepOnlyEditableFields_fromPostedForm() {
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setNote("FAKE note");
        posted.setConfirm(true);
        posted.setAllergiesString("FAKE posted allergy");
        posted.setFamilyDrName("FAKE posted doctor");
        BpmhDrug row = new BpmhDrug();
        row.setId("55");
        row.setInstruction("continue");
        row.setWhat("posted what");
        BpmhDrug noId = new BpmhDrug();
        noId.setWhat("row without an id");
        posted.setDrugs(new java.util.ArrayList<>(java.util.List.of(row, noId)));

        BpmhForm2Bean editable = BpmhFormRetrieve2Action.editableFields(posted);

        assertThat(editable.getDemographicNo()).isEqualTo("1001");
        assertThat(editable.getFormId()).isEqualTo("0");
        assertThat(editable.getNote()).isEqualTo("FAKE note");
        assertThat(editable.isConfirm()).isTrue();
        assertThat(editable.getAllergiesString()).isNull();
        assertThat(editable.getFamilyDrName()).isNull();
        assertThat(editable.getDrugs()).hasSize(1);
        assertThat(editable.getDrugs().get(0).getId()).isEqualTo("55");
        assertThat(editable.getDrugs().get(0).getInstruction()).isEqualTo("continue");
        assertThat(editable.getDrugs().get(0).getWhat()).isNotEqualTo("posted what");
    }

    @Test
    void shouldRefuseOpeningNewForm_whenPatientIsRestrictedForUser() {
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("0");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 1001)).thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_demographic)");

        verify(handler, never()).populateFormBean();
        verify(request, never()).setAttribute(eq("bpmh"), any());
    }

    @Test
    void shouldRefuseHistory_whenTheFormBelongsToAnotherPatient() {
        // The handler adopts the saved form's patient, so a request naming a patient the user may read
        // cannot open another patient's saved form.
        FormBPMH saved = new FormBPMH();
        saved.setDemographicNo(2002);
        when(handler.getFormHistory()).thenReturn(saved);
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("7");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 2002)).thenReturn(true);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(404);

        verify(handler, never()).populateFormBean();
    }

    @Test
    void shouldRefuseSaving_whenPatientIsRestrictedForUser() {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 1001)).thenReturn(false);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        action.setForm(posted);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class);

        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @CsvSource({"GET, save", "HEAD, save", "GET, print", "HEAD, print"})
    @DisplayName("should answer 405 and store nothing when save or print is not posted")
    void shouldStoreNothing_whenSaveOrPrintIsNotPosted(String httpMethod, String method) throws Exception {
        when(request.getMethod()).thenReturn(httpMethod);
        when(request.getParameter("method")).thenReturn(method);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        action.setForm(posted);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        verify(response).setHeader("Allow", "POST");
        verify(response).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(handedToHandler).as("no handler is built, so nothing is loaded or stored").isNull();
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should still open a form by GET")
    void shouldOpenForm_whenRequestedByGet() {
        when(request.getMethod()).thenReturn("GET");
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("0");

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        verify(handler).populateFormBean();
        verify(response, never()).setHeader("Allow", "POST");
    }

    @Test
    @DisplayName("should let a posted print through to the print path")
    void shouldReachPrint_whenPrintIsPosted() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);

        // The print path built its handler and loaded the form; it then stops at the PDF template, which
        // this unit test has no servlet context for.
        assertThat(handedToHandler).isNotNull();
        verify(handler).populateFormBean();
        verify(response, never()).sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"previous", "current"})
    void shouldReloadTheChartAndPreserveTheDraft_withoutSavingOrPrinting(String token) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("review");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setNote("Draft text");
        posted.setReviewToken(token);
        filled.setReviewToken("current");
        action.setForm(posted);
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(handedToHandler.getNote()).isEqualTo("Draft text");
        verify(request, "previous".equals(token) ? times(1) : never()).setAttribute("bpmhReviewChanged", true);
        verify(request).setAttribute("bpmh", filled);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "print"})
    void shouldShowChartConflictBeforeSavingOrPrinting(String method) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn(method);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("earlier-chart");
        filled.setReviewToken("current-chart");
        action.setForm(posted);
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhReviewChanged", true);
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "print"})
    void shouldKeepTheDraftAndAllowCorrection_whenTheSnapshotExceedsDatabaseCapacity(String method) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn(method);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);
        var snapshot = new FormBPMH();
        when(handler.prepareHistory()).thenThrow(new BpmhForm2Handler.HistoryCapacityExceeded()).thenReturn(snapshot);

        try (var controllers = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf.PDFController.class)) {
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(controllers.constructed()).isEmpty();
        }
        verify(response).setStatus(400);
        verify(request).setAttribute("bpmh", filled);
        verify(request).setAttribute("bpmhHistoryTooLarge", true);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();

        when(request.getParameter("method")).thenReturn("save");
        when(handler.savePreparedHistory(snapshot)).thenReturn(42);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(handler).savePreparedHistory(snapshot);
        assertThat(handedToHandler.getDrugs()).as("an empty submitted chart is a reviewed medication list").isEmpty();
    }

    @Test
    void shouldShowAReadOnlyNotice_whenASavedHistoryRemainsLockedOnRetry() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("42");
        var conflict = new jakarta.persistence.PersistenceException(new java.sql.SQLException("lock", "40001", 1213));
        var locked = new BpmhFormRetrieve2Action() {
            @Override <T> T inReviewTransaction(java.util.function.Supplier<T> work) { throw conflict; }
        };
        locked.setForm(posted);
        assertThat(locked.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhHistoryBusy", true);
        verify(request).setAttribute("bpmhHistoryUnavailable", true);
        verify(request, never()).setAttribute(eq("bpmhReviewChanged"), any());
        verify(request, never()).setAttribute(eq("bpmh"), any());
        verify(response, never()).getOutputStream();
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "print"})
    void shouldReturnTheReviewedDraft_whenTheSubmittingProviderCannotBeIdentified(String method) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn(method);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);
        when(handler.prepareHistory()).thenThrow(BpmhForm2Handler.MissingHistoryProvider.class);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);

        verify(response).setStatus(400);
        verify(request).setAttribute("bpmhMissingProvider", true);
        verify(request).setAttribute("bpmh", filled);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRefuseAnInvalidHistoryId_whenSavingOrPrintingDirectly(boolean print) throws Exception {
        var reviewed = new BpmhForm2Bean();
        reviewed.setDemographicNo("1001");
        reviewed.setFormId(print ? "-1" : "57");
        action.setForm(reviewed);
        assertThat(print ? action.print(loggedInInfo) : action.save(loggedInInfo)).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(400);
        verify(handler, never()).savePreparedHistory(any());
    }

    private void postChartRows(int count) {
        String[] ids = new String[count], versions = new String[count], names = new String[count];
        String[] uses = new String[count], instructions = new String[count];
        for (int i = 0; i < count; i++) {
            ids[i] = Integer.toString(i + 1);
            versions[i] = "review-" + ids[i];
            names[i] = "";
            uses[i] = "Reported use " + ids[i];
            instructions[i] = "Instruction " + ids[i];
        }
        when(request.getParameterValues("bpmhMedicationId")).thenReturn(ids);
        when(request.getParameterValues("bpmhReviewedVersion")).thenReturn(versions);
        when(request.getParameterValues("bpmhReportedMedication")).thenReturn(names);
        when(request.getParameterValues("bpmhReportedUse")).thenReturn(uses);
        when(request.getParameterValues("bpmhInstruction")).thenReturn(instructions);
    }

    @ParameterizedTest
    @CsvSource({"save,partial", "print,partial", "save,empty", "print,empty", "save,extra", "print,extra",
            "save,stale", "print,stale", "save,complete"})
    void shouldRequireEveryReviewedChartRowBeforeSavingOrPrinting(String method, String submission) throws Exception {
        int count = switch (submission) {
            case "empty" -> 0;
            case "partial" -> 1;
            case "extra" -> 3;
            default -> 2;
        };
        var dao = org.mockito.Mockito.mock(DrugDao.class);
        var first = new Drug();
        first.setId(1);
        var second = new Drug();
        second.setId(2);
        when(dao.findByDemographicId(1001, false)).thenReturn(java.util.List.of(first, second));
        var chart = new BpmhForm2Handler();
        chart.setDemographicNo(1001);
        chart.setDrugDao(dao);
        chart.setDrugReasonDao(org.mockito.Mockito.mock(DrugReasonDao.class));
        chart.setBpmhFormBean(new BpmhForm2Bean());
        chart.setFormBeanDrugList(null);

        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken(chart.getBpmhFormBean().getReviewToken());
        action.setForm(posted);
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn(method);
        if (count > 0) {
            postChartRows(count);
            String[] versions = request.getParameterValues("bpmhReviewedVersion");
            versions[0] = chart.getBpmhFormBean().getDrugs().get(0).getReviewedVersion();
            if (count > 1) versions[1] = chart.getBpmhFormBean().getDrugs().get(1).getReviewedVersion();
            if ("stale".equals(submission)) versions[1] = "another revision";
        }
        org.mockito.Mockito.doAnswer(call -> {
            chart.setBpmhFormBean(handedToHandler);
            chart.setFormBeanDrugList(null);
            return null;
        }).when(handler).populateFormBean();
        when(handler.getBpmhFormBean()).thenAnswer(call -> chart.getBpmhFormBean());

        if ("complete".equals(submission)) {
            when(handler.savePreparedHistory(any())).thenReturn(42);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            verify(handler).savePreparedHistory(any());
            assertThat(chart.getBpmhFormBean().getDrugs()).extracting(BpmhDrug::getInstruction)
                    .containsExactly("Instruction 1", "Instruction 2");
            return;
        }
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhReviewChanged", true);
        verify(handler, never()).prepareHistory();
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
        var draft = chart.getBpmhFormBean();
        assertThat(draft.getReviewToken()).isEqualTo(posted.getReviewToken());
        if (count > 0) assertThat(draft.getDrugs().get(0).getInstruction()).isEqualTo("Instruction 1");
        if (count > 2) assertThat(draft.getRemovedReviewRows()).extracting(BpmhDrug::getId).containsExactly("3");
        else assertThat(draft.getDrugs().get(1).isReviewChanged()).isTrue();
    }

    private static void assertAllChartRows(BpmhForm2Bean bean) {
        assertThat(bean.getDrugs()).hasSize(257);
        for (int i = 0; i < 257; i++) {
            var row = bean.getDrugs().get(i);
            String id = Integer.toString(i + 1);
            assertThat(row.getId()).isEqualTo(id);
            assertThat(row.getReviewedVersion()).isEqualTo("review-" + id);
            assertThat(row.getPatientReportedUse()).isEqualTo("Reported use " + id);
            assertThat(row.getInstruction()).isEqualTo("Instruction " + id);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "duplicateId", "invalidId", "missingVersionList", "shortVersionList",
            "invalidZero", "missingIds", "missingNames", "missingUses", "missingInstructions",
            "shortNames", "shortUses", "shortInstructions", "mixed", "mixedIndex", "chartName", "reportedVersion", "tooManyReported"})
    void shouldBindEveryChartRowAndRejectAmbiguousSubmissions(String shape) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);
        postChartRows(257);
        String[] ids = request.getParameterValues("bpmhMedicationId");
        switch (shape) {
            case "invalidZero" -> ids[256] = "0";
            case "missingIds" -> when(request.getParameterValues("bpmhMedicationId")).thenReturn(null);
            case "missingNames" -> when(request.getParameterValues("bpmhReportedMedication")).thenReturn(null);
            case "missingUses" -> when(request.getParameterValues("bpmhReportedUse")).thenReturn(null);
            case "missingInstructions" -> when(request.getParameterValues("bpmhInstruction")).thenReturn(null);
            case "shortNames" -> when(request.getParameterValues("bpmhReportedMedication")).thenReturn(new String[1]);
            case "shortUses" -> when(request.getParameterValues("bpmhReportedUse")).thenReturn(new String[1]);
            case "shortInstructions" -> when(request.getParameterValues("bpmhInstruction")).thenReturn(new String[1]);
            case "duplicateId" -> ids[256] = ids[0];
            case "invalidId" -> ids[256] = "0001";
            case "missingVersionList" -> when(request.getParameterValues("bpmhReviewedVersion")).thenReturn(null);
            case "shortVersionList" -> when(request.getParameterValues("bpmhReviewedVersion")).thenReturn(new String[0]);
            case "mixed" -> posted.setDrugs(java.util.List.of(new BpmhDrug()));
            case "mixedIndex" -> when(request.getParameterValues("bpmhRowIndex")).thenReturn(new String[]{"0"});
            case "chartName" -> request.getParameterValues("bpmhReportedMedication")[0] = "Substituted name";
            case "reportedVersion" -> ids[256] = "";
            case "tooManyReported" -> {
                java.util.Arrays.fill(ids, "");
                java.util.Arrays.fill(request.getParameterValues("bpmhReviewedVersion"), "");
                java.util.Arrays.fill(request.getParameterValues("bpmhReportedMedication"), "Additional item");
            }
        }
        when(handler.savePreparedHistory(any())).thenReturn(42);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        if ("save".equals(shape)) {
            assertAllChartRows(handedToHandler);
            verify(handler).savePreparedHistory(any());
        } else {
            verify(response).setStatus(400);
            verify(handler, never()).savePreparedHistory(any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"valid", "emptyId", "unexpectedId", "duplicate", "missing", "outOfRange", "mixed", "chartName",
            "mixedUse", "mixedName", "unknownIndex", "tooManyRows", "omittedChart"})
    void shouldBindClinicalTextToItsReviewedRow_beforeStoringTheMedicationHistory(String shape) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        var chart = new BpmhDrug();
        chart.setId("55");
        chart.setReviewedVersion("chart version");
        if ("mixed".equals(shape)) chart.setInstruction("legacy field");
        if ("mixedUse".equals(shape)) chart.setPatientReportedUse("legacy field");
        if ("mixedName".equals(shape)) chart.setReportedMedication("legacy field");
        if ("emptyId".equals(shape) || "unexpectedId".equals(shape)) {
            posted.setDrugs(java.util.List.of(chart));
            when(request.getParameter("form.drugs[2].id")).thenReturn("emptyId".equals(shape) ? "" : "57");
        } else {
            var additional = "omittedChart".equals(shape) ? new BpmhDrug() : null;
            posted.setDrugs(java.util.Arrays.asList(chart, additional, new BpmhDrug()));
        }
        String[] indices = switch (shape) {
            case "duplicate" -> new String[]{"2", "2"};
            case "outOfRange" -> new String[]{"256", "0"};
            case "unknownIndex" -> new String[]{"2", "unknown"};
            case "tooManyRows" -> new String[257];
            case "omittedChart" -> new String[]{"2", "1"};
            default -> new String[]{"2", "0"};
        };
        when(request.getParameterValues("bpmhRowIndex")).thenReturn(indices);
        when(request.getParameterValues("bpmhReportedMedication")).thenReturn(
                new String[]{"Reported supplement", "chartName".equals(shape) ? "Unreviewed name" : ""});
        when(request.getParameterValues("bpmhReportedUse")).thenReturn(new String[]{"With meals", "As needed"});
        when(request.getParameterValues("bpmhInstruction")).thenReturn("missing".equals(shape)
                ? new String[]{"Only one"} : new String[]{"Verify on Monday", "Continue until reviewed"});
        when(handler.savePreparedHistory(any())).thenReturn(42);
        action.setForm(posted);
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        if ("valid".equals(shape) || "emptyId".equals(shape)) {
            assertThat(handedToHandler.getDrugs()).extracting(BpmhDrug::getId).containsExactly(null, "55");
            assertThat(handedToHandler.getDrugs().get(0).getReportedMedication()).isEqualTo("Reported supplement");
            assertThat(handedToHandler.getDrugs().get(1).getInstruction()).isEqualTo("Continue until reviewed");
            assertThat(handedToHandler.getDrugs().get(1).getReviewedVersion()).isEqualTo("chart version");
            verify(handler).savePreparedHistory(any());
        } else {
            verify(response).setStatus(400);
            verify(handler, never()).savePreparedHistory(any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"bpmhRowIndex", "bpmhReportedMedication", "bpmhReportedUse", "bpmhInstruction"})
    void shouldRejectMissingClinicalFields_beforeSavingAnyMedicationHistory(String omitted) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        var chart = new BpmhDrug();
        chart.setId("55");
        posted.setDrugs(java.util.List.of(chart));
        action.setForm(posted);
        var fields = java.util.Map.of("bpmhRowIndex", "0", "bpmhReportedMedication", "",
                "bpmhReportedUse", "With meals", "bpmhInstruction", "Reviewed");
        fields.forEach((name, value) -> {
            if (!name.equals(omitted)) when(request.getParameterValues(name)).thenReturn(new String[]{value});
        });

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(400);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldKeepOnlyTheEditableDraft_whenTheChartCannotBeReadAfterRollback() {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setNote("Current note");
        posted.setReviewToken("stale");
        var reported = new BpmhDrug();
        reported.setReportedMedication("Written medicine");
        reported.setPatientReportedUse("Patient's words");
        posted.setDrugs(java.util.List.of(reported));
        var conflict = new jakarta.persistence.PersistenceException(new java.sql.SQLException("lock", "40001", 1213));
        var locked = new BpmhFormRetrieve2Action() {
            @Override <T> T inReviewTransaction(java.util.function.Supplier<T> work) { throw conflict; }
        };
        locked.setForm(posted);
        assertThat(locked.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(409);
        var draft = org.mockito.ArgumentCaptor.forClass(BpmhForm2Bean.class);
        verify(request).setAttribute(eq("bpmh"), draft.capture());
        assertThat(draft.getValue().getNote()).isEqualTo("Current note");
        assertThat(draft.getValue().getDrugs().getFirst().getPatientReportedUse()).isEqualTo("Patient's words");
        assertThat(draft.getValue().getReviewToken()).isEqualTo("stale");
        verify(request).setAttribute("bpmhReviewUnavailable", true);
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldSayThatNothingWasSaved_whenAnInstalledFormKeepsTheHistories() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);
        when(handler.savePreparedHistory(any())).thenThrow(new RehabSubmission.Stale());

        assertThat(action.execute()).isEqualTo("submissionRefused");

        verify(response).setStatus(409);
        verify(request).setAttribute("formSubmissionMessageKey", "global.formSubmission.stale");
    }

    @Test
    void shouldReturnConflict_whenSavingHistoryEncountersAWrappedDatabaseLock() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);
        when(handler.savePreparedHistory(org.mockito.ArgumentMatchers.any())).thenThrow(new jakarta.persistence.PersistenceException(
                new java.sql.SQLException("synthetic lock timeout", "HY000", 1205)));
        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhReviewChanged", true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "print"})
    void shouldRequireFormWritePrivilege_whenCreatingNewSnapshot(String method) {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn(method);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", 1001)).thenReturn(false);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");

        verify(handler, never()).populateFormBean();
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldDeliverASavedPdfToAReadOnlyUser_whenTheHistoryStillBelongsToThePatient(
            boolean stillOwned, @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        var pdf = java.nio.file.Files.writeString(tempDir.resolve("history.pdf"), "%PDF-saved");
        var servletContext = org.mockito.Mockito.mock(jakarta.servlet.ServletContext.class);
        when(servletContext.getRealPath(any())).thenReturn(tempDir.resolve("template.pdf").toString());
        servletActionContextMock.when(ServletActionContext::getServletContext).thenReturn(servletContext);
        var recordedResponse = new org.springframework.mock.web.MockHttpServletResponse();
        action.response = recordedResponse;
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", 1001)).thenReturn(false);
        FormBPMH saved = new FormBPMH();
        saved.setDemographicNo(1001);
        when(handler.getFormHistory()).thenReturn(saved, stillOwned ? saved : null);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("7");
        action.setForm(posted);

        try (var controllers = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf.PDFController.class,
                (controller, ctx) -> {
                    when(controller.getFileName()).thenReturn("history.pdf");
                    when(controller.getOutputPath()).thenReturn(pdf.toString());
                })) {
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(controllers.constructed()).hasSize(1);
        }
        assertThat(recordedResponse.getStatus()).isEqualTo(stillOwned ? 200 : 404);
        if (stillOwned) {
            assertThat(recordedResponse.getContentType()).isEqualTo("application/pdf");
            assertThat(recordedResponse.getContentAsString()).isEqualTo("%PDF-saved");
        } else {
            assertThat(recordedResponse.getContentAsByteArray()).isEmpty();
        }
        verify(handler, org.mockito.Mockito.times(2)).setFormHistory(7);
        verify(handler).populateFormBean();
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        assertThat(pdf).doesNotExist();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 2002)
    void shouldReturnNotFoundWithoutPrinting_whenSavedHistoryIsMissingOrBelongsToAnotherPatient(
            Integer savedPatient) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        if (savedPatient != null) {
            FormBPMH saved = new FormBPMH();
            saved.setDemographicNo(savedPatient);
            when(handler.getFormHistory()).thenReturn(saved);
        }
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("7");
        action.setForm(posted);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(HttpServletResponse.SC_NOT_FOUND);
        verify(handler, never()).populateFormBean();
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldRejectNegativeFormId_beforePreparingPrint() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("-5");
        action.setForm(posted);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(HttpServletResponse.SC_BAD_REQUEST);
        assertThat(handedToHandler).isNull();
        verify(handler, never()).populateFormBean();
    }

    @Test
    void shouldRejectWhitespaceReportedMedication_andPreserveRowText() {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("save");
        BpmhDrug reported = new BpmhDrug();
        reported.setReportedMedication("   ");
        reported.setPatientReportedUse("Takes at bedtime");
        reported.setInstruction("Clarify product name");
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        posted.setDrugs(new java.util.ArrayList<>(java.util.List.of(reported)));
        filled.setReviewToken("reviewed");
        filled.setDrugs(new java.util.ArrayList<>(java.util.List.of(reported)));
        action.setForm(posted);

        assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
        verify(response).setStatus(HttpServletResponse.SC_BAD_REQUEST);
        verify(request).setAttribute("bpmhInvalidReportedMedication", true);
        assertThat(handedToHandler.getDrugs()).hasSize(1);
        assertThat(handedToHandler.getDrugs().get(0).getPatientReportedUse()).isEqualTo("Takes at bedtime");
        assertThat(handedToHandler.getDrugs().get(0).getInstruction()).isEqualTo("Clarify product name");
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldSetNoStoreCacheHeadersAndDeleteTempPdf_whenPrintSucceeds(@org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        java.nio.file.Path generatedPdf = tempDir.resolve("bpmh-test.pdf");
        byte[] pdfBytes = "%PDF-1.4\n%%EOF\n".getBytes(java.nio.charset.StandardCharsets.ISO_8859_1);
        java.nio.file.Files.write(generatedPdf, pdfBytes);

        var servletContext = org.mockito.Mockito.mock(jakarta.servlet.ServletContext.class);
        when(servletContext.getRealPath(any())).thenReturn(tempDir.resolve("template.pdf").toString());
        servletActionContextMock.when(ServletActionContext::getServletContext).thenReturn(servletContext);

        var written = new java.io.ByteArrayOutputStream();
        when(response.getOutputStream()).thenReturn(new jakarta.servlet.ServletOutputStream() {
            @Override public boolean isReady() { return true; }
            @Override public void setWriteListener(jakarta.servlet.WriteListener writeListener) {}
            @Override public void write(int b) { written.write(b); }
        });

        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        when(handler.savePreparedHistory(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            assertThat(reviewTransactionActive).isTrue();
            return 42;
        });
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        var rechecked = org.mockito.Mockito.mock(BpmhForm2Handler.class);
        var recheckedValues = new BpmhForm2Bean();
        recheckedValues.setReviewToken("reviewed");
        when(rechecked.getBpmhFormBean()).thenReturn(recheckedValues);
        action = org.mockito.Mockito.spy(action);
        org.mockito.Mockito.doReturn(handler, rechecked).when(action).newHandler(any(BpmhForm2Bean.class));
        action.setForm(posted);
        postChartRows(257);

        try (var controllers = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf.PDFController.class,
                (controller, ctx) -> {
                    org.mockito.Mockito.doAnswer(call -> {
                        assertThat(reviewTransactionActive).as("PDF rendering holds no chart transaction").isFalse();
                        return null;
                    }).when(controller).writeDataToPDF(eq(filled), any(String[].class), eq("history"));
                    when(controller.getFileName()).thenReturn("bpmh-test.pdf");
                    when(controller.getOutputPath()).thenReturn(generatedPdf.toString());
                })) {
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(controllers.constructed()).hasSize(1);
        }

        var capturedRows = org.mockito.ArgumentCaptor.forClass(BpmhForm2Bean.class);
        verify(action, org.mockito.Mockito.times(2)).newHandler(capturedRows.capture());
        capturedRows.getAllValues().forEach(BpmhFormRetrieve2ActionUnitTest::assertAllChartRows);
        verify(response).reset();
        verify(response).setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        verify(response).setHeader("Pragma", "no-cache");
        verify(response).setContentType("application/pdf");
        verify(response).setContentLength(pdfBytes.length);
        verify(handler).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        verify(rechecked).populateFormBean();
        verify(rechecked, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        assertThat(written.toByteArray()).isEqualTo(pdfBytes);
        assertThat(java.nio.file.Files.exists(generatedPdf)).isFalse();

        // A fresh Save request from the same rendering must reuse the row committed by Print.
        posted.setDrugs(null);
        when(request.getParameter("method")).thenReturn("save");
        when(request.getContextPath()).thenReturn("/carlos");
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).sendRedirect("/carlos/formBPMH?method=fetch&demographic_no=1001&formId=42&provNo=");
        verify(handler).savePreparedHistory(org.mockito.ArgumentMatchers.any());
    }

    @ParameterizedTest
    @CsvSource({"chart,409,success", "directive,403,none"})
    void shouldDiscardTheRenderedPdf_whenTheChartOrAccessChangesBeforeSaving(
            String change, int expectedStatus, String expectedResult,
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path tempDir) throws Exception {
        var pdf = java.nio.file.Files.writeString(tempDir.resolve("review.pdf"), "%PDF-reviewed");
        var servletContext = org.mockito.Mockito.mock(jakarta.servlet.ServletContext.class);
        when(servletContext.getRealPath(any())).thenReturn(tempDir.resolve("template.pdf").toString());
        servletActionContextMock.when(ServletActionContext::getServletContext).thenReturn(servletContext);
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        action.setForm(posted);

        try (var controllers = org.mockito.Mockito.mockConstruction(
                io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.pdf.PDFController.class,
                (controller, ctx) -> {
                    when(controller.getFileName()).thenReturn("review.pdf");
                    when(controller.getOutputPath()).thenReturn(pdf.toString());
                    org.mockito.Mockito.doAnswer(call -> {
                        if ("chart".equals(change)) {
                            filled.setReviewToken("later chart revision");
                        } else {
                            when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", 1001))
                                    .thenThrow(new io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException());
                        }
                        return null;
                    }).when(controller).writeDataToPDF(eq(filled), any(String[].class), eq("history"));
                })) {
            assertThat(action.execute()).isEqualTo(expectedResult);
            assertThat(controllers.constructed()).hasSize(1);
        }
        verify(response).setStatus(expectedStatus);
        if ("chart".equals(change)) verify(request).setAttribute("bpmhReviewChanged", true);
        verify(handler, never()).savePreparedHistory(org.mockito.ArgumentMatchers.any());
        verify(response, never()).getOutputStream();
        assertThat(java.nio.file.Files.exists(pdf)).isFalse();
    }

    @Test
    void shouldRejectAFormRequestWithoutAPatientBeforeReadingTheChart() {
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(400);
        org.mockito.Mockito.verifyNoInteractions(handler);
    }

    @Test
    void shouldReturnForbiddenWhenThePatientsDirectiveDeniesTheForm() {
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", 1001))
                .thenThrow(new io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException());
        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(403);
        org.mockito.Mockito.verifyNoInteractions(handler);
    }

    @Test
    void shouldDenyAccess_whenFormReadPrivilegeMissingOnFetchOrSavedPrint() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_form"), eq("r"), org.mockito.ArgumentMatchers.nullable(Integer.class))).thenReturn(false);
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("0");

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");

        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("print");
        BpmhForm2Bean savedHistory = new BpmhForm2Bean();
        savedHistory.setDemographicNo("1001");
        savedHistory.setFormId("9");
        action.setForm(savedHistory);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        org.mockito.Mockito.verifyNoInteractions(handler);
    }

    /**
     * A chart review redisplays an unsaved draft, which the page offers only for a new form (id 0). A review
     * posted for a saved history is refused before the chart or the history is read.
     */
    @Test
    void shouldRefuseAChartReview_forASavedHistory() {
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("review");
        BpmhForm2Bean saved = new BpmhForm2Bean();
        saved.setDemographicNo("1001");
        saved.setFormId("7");
        action.setForm(saved);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(400);
        org.mockito.Mockito.verifyNoInteractions(handler);
    }

    /** Opening a form needs 0 for a new form or a saved history's id; any other history number is refused. */
    @ParameterizedTest
    @ValueSource(strings = {"-1", "invalid"})
    void shouldRefuseOpeningAForm_withAnInvalidHistoryNumber(String formId) {
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn(formId);

        assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
        verify(response).setStatus(400);
        org.mockito.Mockito.verifyNoInteractions(handler);
    }

    /**
     * The re-check that guards a redisplayed draft names the privilege it found missing. It named
     * {@code _demographic} for both, so a user refused for want of form read was sent to get a right they had.
     */
    @ParameterizedTest
    @ValueSource(strings = {"_demographic", "_form"})
    void shouldNameTheWithdrawnReadObject_whenTheDraftIsRedisplayed(String withdrawn) {
        // The first check grants the privilege; the re-check before the draft is shown again refuses it.
        when(securityInfoManager.hasPrivilege(loggedInInfo, withdrawn, "r", 1001)).thenReturn(true, false);
        when(request.getMethod()).thenReturn("POST");
        when(request.getParameter("method")).thenReturn("review");
        BpmhForm2Bean draft = new BpmhForm2Bean();
        draft.setDemographicNo("1001");
        draft.setFormId("0");
        action.setForm(draft);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (" + withdrawn + ")");
        verify(securityInfoManager, times(2)).hasPrivilege(loggedInInfo, withdrawn, "r", 1001);
        org.mockito.Mockito.verifyNoInteractions(handler);
    }
}
