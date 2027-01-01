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

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.FormBPMH;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhDrug;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.bean.BpmhForm2Bean;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.business.BpmhForm2Handler;
import io.github.carlos_emr.carlos.form.pharmaForms.formBPMH.service.BpmhSubmissionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.transaction.PlatformTransactionManager;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.registered;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Opening, reviewing, printing and saving the BPMH form (#4731): verifies the stateless
 * Spring MVC endpoints ({@code GET /formBPMH}, {@code POST /formBPMHSave},
 * {@code POST /formBPMHReview}, {@code POST /formBPMHPrint}) and serializable
 * {@link BpmhSubmissionService} delegation.
 */
@DisplayName("BpmhFormRetrieveController Tests")
@Tag("unit")
@Tag("form")
class BpmhFormRetrieveControllerUnitTest extends CarlosUnitTestBase {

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

    private final Provider preparer = new Provider();
    private final BpmhForm2Bean filled = new BpmhForm2Bean();
    private final Map<String, String[]> requestParams = new LinkedHashMap<>();
    private BpmhForm2Bean handedToHandler;
    private BpmhSubmissionService submissionService;
    private BpmhFormRetrieveController action;
    private boolean reviewTransactionActive;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class))).thenReturn(loggedInInfo);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), isNull())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_demographic"), eq("r"), anyInt())).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_form"), eq("r"), nullable(Integer.class))).thenReturn(true);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_form"), eq("w"), anyInt())).thenReturn(true);
        when(handler.getBpmhFormBean()).thenReturn(filled);
        requestParams.clear();
        when(request.getParameterValues(anyString())).thenAnswer(inv -> requestParams.get(inv.getArgument(0)));
        when(request.getParameter(anyString())).thenAnswer(inv -> {
            String[] values = requestParams.get(inv.getArgument(0));
            return values == null || values.length == 0 ? null : values[0];
        });
        when(request.getParameterMap()).thenReturn(requestParams);
        var session = new MockHttpSession();
        when(request.getSession()).thenReturn(session);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn("001");
        preparer.setProviderNo("001");
        when(loggedInInfo.getLoggedInProvider()).thenReturn(preparer);
        when(request.getParameter(FormSubmissionGuard.PARAMETER)).thenReturn(
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BPMH_REVIEW, "1001/001"));

        submissionService = new BpmhSubmissionService(registered(SecurityInfoManager.class),
                registered(PlatformTransactionManager.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.AllergyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicCustDao.class),
                mock(DrugDao.class),
                mock(DrugReasonDao.class),
                mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9Dao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9SynonymDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicContactDao.class),
                mock(io.github.carlos_emr.carlos.form.OriginalFormTable.class),
                mock(io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.class),
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService.class)) {
            @Override
            protected <T> T inReviewTransaction(Supplier<T> work) {
                assertThat(reviewTransactionActive).isFalse();
                reviewTransactionActive = true;
                try {
                    return work.get();
                } finally {
                    reviewTransactionActive = false;
                }
            }

            @Override
            public BpmhForm2Handler newHandler(BpmhForm2Bean bean) {
                handedToHandler = bean;
                return handler;
            }
        };
        action = new BpmhFormRetrieveController(registered(SecurityInfoManager.class), submissionService);
    }

    @AfterEach
    void tearDown() throws Exception {
        loggedInInfoMock.close();
        mocks.close();
    }

    private void setParam(String name, String... values) {
        if (values == null) {
            requestParams.remove(name);
        } else {
            requestParams.put(name, values);
        }
    }

    private void postForm(BpmhForm2Bean posted) {
        if (posted.getDemographicNo() != null && !posted.getDemographicNo().isEmpty()) {
            setParam("form.demographicNo", posted.getDemographicNo());
        } else {
            requestParams.remove("form.demographicNo");
        }
        if (posted.getFormId() != null) {
            setParam("form.formId", posted.getFormId());
        } else {
            requestParams.remove("form.formId");
        }
        if (posted.getNote() != null && !posted.getNote().isEmpty()) {
            setParam("form.note", posted.getNote());
        } else {
            requestParams.remove("form.note");
        }
        if (posted.getReviewToken() != null) {
            setParam("form.reviewToken", posted.getReviewToken());
        } else {
            requestParams.remove("form.reviewToken");
        }
        if (posted.isConfirm()) {
            setParam("form.confirm", "true");
        } else {
            requestParams.remove("form.confirm");
        }
        if (posted.getDrugs() != null) {
            for (int i = 0; i < posted.getDrugs().size(); i++) {
                BpmhDrug drug = posted.getDrugs().get(i);
                if (drug == null) {
                    continue;
                }
                boolean anyField = false;
                if (drug.getId() != null) {
                    setParam("form.drugs[" + i + "].id", drug.getId());
                    anyField = true;
                }
                if (drug.getReviewedVersion() != null) {
                    setParam("form.drugs[" + i + "].reviewedVersion", drug.getReviewedVersion());
                    anyField = true;
                }
                if (drug.getInstruction() != null) {
                    setParam("form.drugs[" + i + "].instruction", drug.getInstruction());
                    anyField = true;
                }
                if (drug.getPatientReportedUse() != null) {
                    setParam("form.drugs[" + i + "].patientReportedUse", drug.getPatientReportedUse());
                    anyField = true;
                }
                if (drug.getReportedMedication() != null) {
                    setParam("form.drugs[" + i + "].reportedMedication", drug.getReportedMedication());
                    anyField = true;
                }
                if (!anyField) {
                    setParam("form.drugs[" + i + "].id", "");
                }
            }
        }
    }

    @Test
    void shouldOpenNewForm_forPatientWithoutSavedForm() {
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("0");

        String result = action.open(request, response);

        assertThat(result).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        assertThat(handedToHandler).isNotNull();
        verify(handler).setDemographicNo(1001);
        verify(handler, never()).setFormHistory(any());
        verify(handler).populateFormBean();
        verify(request).setAttribute("bpmh", filled);
        var token = ArgumentCaptor.forClass(String.class);
        verify(request).setAttribute(eq("bpmhSubmissionToken"), token.capture());
        var attempt = FormSubmissionGuard.attempt(request.getSession(), token.getValue(),
                FormSubmissionGuard.Scope.BPMH_REVIEW, "1001/001", 0);
        assertThat(attempt.verdict()).isEqualTo(FormSubmissionGuard.Verdict.PROCEED);
        attempt.claim().close();
        assertThat(filled.getFormId()).as("a new form is id 0, which the page offers Save for").isEqualTo("0");
        assertThat(filled.getProvider()).isSameAs(preparer);
        assertThat(filled.getFormDate()).isNull();
    }

    @Test
    void shouldShowAReviewNoticeWithoutRenderingMedication_whenSavedHistoryIsUnreadable() throws Exception {
        var saved = new FormBPMH();
        saved.setDemographicNo(1001);
        when(handler.getFormHistory()).thenReturn(saved);
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("7");
        when(request.getParameter("method")).thenReturn("fetch");
        when(request.getMethod()).thenReturn("GET");
        doThrow(BpmhForm2Handler.UnreadableMedicationHistory.class).when(handler).populateFormBean();

        assertThat(action.open(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(HttpServletResponse.SC_CONFLICT);
        verify(request).setAttribute("bpmhUnreadableHistory", true);
        verify(request, never()).setAttribute(eq("bpmh"), any());
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldOpenSavedForm_whenFormIdGiven() {
        FormBPMH saved = new FormBPMH();
        saved.setDemographicNo(1001);
        when(handler.getFormHistory()).thenReturn(saved);
        var originalPreparer = new Provider();
        originalPreparer.setProviderNo("002");
        filled.setProvider(originalPreparer);
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("7");

        String result = action.open(request, response);
        assertThat(filled.getProvider()).isSameAs(originalPreparer);

        assertThat(result).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(handler).setFormHistory(7);
        verify(handler).populateFormBean();
        verify(request).setAttribute("bpmh", filled);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "invalid", "00", "+0", "-1"})
    void shouldRejectAnInvalidFormIdentifier_beforeSaving(String formId) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        var posted = new BpmhForm2Bean();
        posted.setFormId(formId);
        posted.setDemographicNo("1001");
        postForm(posted);
        assertThat(action.save(request, response)).isNull();
        verify(response).setStatus(400);
        verify(handler, never()).savePreparedHistory(any());
    }

    @Test
    void shouldRedirectWithinContextPath_afterSave() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getContextPath()).thenReturn("/carlos");
        when(handler.savePreparedHistory(any())).thenReturn(42);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);

        String result = action.save(request, response);

        assertThat(result).isNull();
        assertThat(handedToHandler).isNotSameAs(posted);
        assertThat(handedToHandler.getDemographicNo()).isEqualTo("1001");
        verify(handler).setDemographicNo(1001);
        verify(handler).savePreparedHistory(any());
        assertThat(filled.getFormDate()).as("the saved copy carries the date it was prepared").isNotNull();
        assertThat(filled.getEditDate()).isNotNull();
        verify(response).sendRedirect("/carlos/formBPMH?method=fetch&demographic_no=1001&formId=42&provNo=");
    }

    @Test
    void shouldReturnTheFirstHistory_afterALostSaveRedirect() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getContextPath()).thenReturn("/carlos");
        when(handler.savePreparedHistory(any())).thenReturn(42);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("old chart");
        filled.setReviewToken("current chart");
        postForm(posted);
        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(409);
        verify(handler, never()).savePreparedHistory(any());

        setParam("form.reviewToken", "current chart");
        String target = "/carlos/formBPMH?method=fetch&demographic_no=1001&formId=42&provNo=";
        doThrow(new IOException("connection closed")).doNothing().when(response).sendRedirect(target);
        assertThat(action.save(request, response)).isNull();
        verify(response).sendError(500);
        assertThat(action.save(request, response)).isNull();
        verify(handler).savePreparedHistory(any());
        verify(response, times(2)).sendRedirect(target);
    }

    @Test
    void shouldRedisplayACorrectedDraft_afterItsEarlierVersionWasSaved() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(handler.savePreparedHistory(any())).thenReturn(42);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        var row = new BpmhDrug();
        row.setReportedMedication("Reported medication");
        row.setPatientReportedUse("One daily");
        posted.setDrugs(new ArrayList<>(List.of(row)));
        postForm(posted);
        assertThat(action.save(request, response)).isNull();
        setParam("form.drugs[0].patientReportedUse", "One every other day");
        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhSavedDraftChanged", true);
        verify(request).setAttribute("bpmh", filled);
        assertThat(handedToHandler.getDrugs().getFirst().getPatientReportedUse()).isEqualTo("One every other day");
        verify(handler).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
        verify(handler, never()).setFormHistory(42);
        var tokens = ArgumentCaptor.forClass(String.class);
        verify(request, times(2)).setAttribute(eq("bpmhSubmissionToken"), tokens.capture());
        assertThat(tokens.getAllValues().get(1)).isNotEqualTo(tokens.getAllValues().get(0));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"wrong token", "another-patient", "another-provider"})
    void shouldRefuseANewSnapshot_whenTheSubmissionTokenIsMissingOrMisbound(String token) {
        when(request.getMethod()).thenReturn("POST");
        if ("another-patient".equals(token) || "another-provider".equals(token)) {
            token = FormSubmissionGuard.issue(request.getSession(), FormSubmissionGuard.Scope.BPMH_REVIEW,
                    "another-patient".equals(token) ? "1002/001" : "1001/002");
        }
        when(request.getParameter(FormSubmissionGuard.PARAMETER)).thenReturn(token);
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        postForm(posted);
        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.REFUSED_VIEW);
        verify(response).setStatus(409);
        verify(handler, never()).savePreparedHistory(any());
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
        posted.setDrugs(new ArrayList<>(List.of(row, noId)));

        BpmhForm2Bean editable = BpmhFormRetrieveController.editableFields(posted);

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

        assertThatThrownBy(() -> action.open(request, response))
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

        assertThat(action.open(request, response)).isNull();
        verify(response).setStatus(404);

        verify(handler, never()).populateFormBean();
    }

    @Test
    void shouldRefuseSaving_whenPatientIsRestrictedForUser() {
        when(request.getMethod()).thenReturn("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", 1001)).thenReturn(false);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        postForm(posted);

        assertThatThrownBy(() -> action.save(request, response)).isInstanceOf(SecurityException.class);

        verify(handler, never()).savePreparedHistory(any());
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /formBPMHSave", "HEAD, /formBPMHSave",
            "GET, /formBPMHReview", "HEAD, /formBPMHReview",
            "GET, /formBPMHPrint", "HEAD, /formBPMHPrint"
    })
    @DisplayName("should answer 405 and store nothing when save, review or print is not posted")
    void shouldStoreNothing_whenSaveOrPrintIsNotPosted(String httpMethod, String path) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(BpmhFormRetrieveController.class, () -> action)) {
            MockHttpServletRequest httpRequest = pages.signedIn(httpMethod, path);
            httpRequest.setParameter("form.demographicNo", "1001");
            httpRequest.setParameter("form.formId", "0");

            MockHttpServletResponse httpResponse = pages.send(httpRequest);

            assertThat(httpResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            assertThat(httpResponse.getHeader("Allow")).contains("POST");
            assertThat(handedToHandler).as("no handler is built, so nothing is loaded or stored").isNull();
            verify(handler, never()).savePreparedHistory(any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"save", "print", "review"})
    void shouldRejectRetiredMethodSelector_whenOpeningByGet(String retiredMethod) throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(BpmhFormRetrieveController.class, () -> action)) {
            MockHttpServletRequest httpRequest = pages.signedIn("GET", "/formBPMH");
            httpRequest.setParameter("method", retiredMethod);
            httpRequest.setParameter("demographic_no", "1001");
            httpRequest.setParameter("formId", "0");

            MockHttpServletResponse httpResponse = pages.send(httpRequest);

            assertThat(httpResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            verifyNoInteractions(handler);
        }
    }

    @Test
    @DisplayName("should still open a form by GET")
    void shouldOpenForm_whenRequestedByGet() throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(BpmhFormRetrieveController.class, () -> action)) {
            MockHttpServletRequest httpRequest = pages.signedIn("GET", "/formBPMH");
            httpRequest.setParameter("demographic_no", "1001");
            httpRequest.setParameter("formId", "0");

            MockHttpServletResponse httpResponse = pages.send(httpRequest);

            assertThat(httpResponse.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(httpResponse.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form/pharmaForms/formBPMH.jsp");
            verify(handler).populateFormBean();
            assertThat(httpResponse.getHeader("Allow")).isNull();
        }
    }

    @Test
    void shouldKeepRequestStateIsolated_whenOneControllerServesTwoDifferentPatients() throws Exception {
        var seenBeans = new ArrayList<BpmhForm2Bean>();
        var isolatedService = new BpmhSubmissionService(registered(SecurityInfoManager.class),
                registered(PlatformTransactionManager.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.AllergyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicCustDao.class),
                mock(DrugDao.class),
                mock(DrugReasonDao.class),
                mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9Dao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9SynonymDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicContactDao.class),
                mock(io.github.carlos_emr.carlos.form.OriginalFormTable.class),
                mock(io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.class),
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService.class)) {
            @Override
            protected <T> T inReviewTransaction(Supplier<T> work) {
                return work.get();
            }

            @Override
            public BpmhForm2Handler newHandler(BpmhForm2Bean bean) {
                seenBeans.add(bean);
                BpmhForm2Handler localHandler = mock(BpmhForm2Handler.class);
                BpmhForm2Bean chart = new BpmhForm2Bean();
                chart.setReviewToken("tok-" + bean.getDemographicNo());
                chart.setNote(bean.getNote());
                when(localHandler.getBpmhFormBean()).thenReturn(chart);
                when(localHandler.savePreparedHistory(any())).thenReturn(Integer.parseInt(bean.getDemographicNo()));
                return localHandler;
            }
        };
        var sharedController = new BpmhFormRetrieveController(registered(SecurityInfoManager.class), isolatedService);
        var session = new MockHttpSession();
        var req1 = new MockHttpServletRequest("POST", "/formBPMHSave");
        req1.setSession(session);
        req1.setContextPath("/carlos");
        req1.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BPMH_REVIEW, "1001/001"));
        req1.setParameter("form.demographicNo", "1001");
        req1.setParameter("form.formId", "0");
        req1.setParameter("form.note", "FAKE first patient note");
        req1.setParameter("form.reviewToken", "tok-1001");
        var res1 = new MockHttpServletResponse();

        var req2 = new MockHttpServletRequest("POST", "/formBPMHSave");
        req2.setSession(session);
        req2.setContextPath("/carlos");
        req2.setParameter(FormSubmissionGuard.PARAMETER,
                FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.BPMH_REVIEW, "1002/001"));
        req2.setParameter("form.demographicNo", "1002");
        req2.setParameter("form.formId", "0");
        req2.setParameter("form.note", "FAKE second patient note");
        req2.setParameter("form.reviewToken", "tok-1002");
        var res2 = new MockHttpServletResponse();

        assertThat(sharedController.save(req1, res1)).isNull();
        assertThat(sharedController.save(req2, res2)).isNull();

        assertThat(res1.getRedirectedUrl()).isEqualTo("/carlos/formBPMH?method=fetch&demographic_no=1001&formId=1001&provNo=");
        assertThat(res2.getRedirectedUrl()).isEqualTo("/carlos/formBPMH?method=fetch&demographic_no=1002&formId=1002&provNo=");
        assertThat(seenBeans).hasSize(2);
        assertThat(seenBeans.get(0).getNote()).isEqualTo("FAKE first patient note");
        assertThat(seenBeans.get(1).getNote()).isEqualTo("FAKE second patient note");
    }

    @ParameterizedTest
    @ValueSource(strings = {"previous", "current"})
    void shouldReloadTheChartAndPreserveTheDraft_withoutSavingOrPrinting(String token) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setNote("Draft text");
        posted.setReviewToken(token);
        filled.setReviewToken("current");
        postForm(posted);
        assertThat(action.review(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        assertThat(handedToHandler.getNote()).isEqualTo("Draft text");
        verify(request, "previous".equals(token) ? times(1) : never()).setAttribute("bpmhReviewChanged", true);
        verify(request).setAttribute("bpmh", filled);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldShowChartConflict_beforeSaving() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("earlier-chart");
        filled.setReviewToken("current-chart");
        postForm(posted);
        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhReviewChanged", true);
        verify(handler, never()).savePreparedHistory(any());
    }

    @Test
    void shouldKeepTheDraftAndAllowCorrection_whenTheSnapshotExceedsDatabaseCapacity() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);
        var snapshot = new FormBPMH();
        when(handler.prepareHistory()).thenThrow(new BpmhForm2Handler.HistoryCapacityExceeded()).thenReturn(snapshot);

        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(400);
        verify(request).setAttribute("bpmh", filled);
        verify(request).setAttribute("bpmhHistoryTooLarge", true);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();

        when(handler.savePreparedHistory(snapshot)).thenReturn(42);
        assertThat(action.save(request, response)).isNull();
        verify(handler).savePreparedHistory(snapshot);
        assertThat(handedToHandler.getDrugs()).as("an empty submitted chart is a reviewed medication list").isEmpty();
    }

    @Test
    void shouldReturnTheReviewedDraft_whenTheSubmittingProviderCannotBeIdentified() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);
        when(handler.prepareHistory()).thenThrow(BpmhForm2Handler.MissingHistoryProvider.class);

        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);

        verify(response).setStatus(400);
        verify(request).setAttribute("bpmhMissingProvider", true);
        verify(request).setAttribute("bpmh", filled);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldRefuseASavedHistory_whenSavingDirectly() throws Exception {
        var reviewed = new BpmhForm2Bean();
        reviewed.setDemographicNo("1001");
        reviewed.setFormId("57");
        postForm(reviewed);
        assertThat(action.save(request, response)).isNull();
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
    @ValueSource(strings = {"partial", "empty", "extra", "stale", "complete"})
    void shouldRequireEveryReviewedChartRow_beforeSaving(String submission) throws Exception {
        int count = switch (submission) {
            case "empty" -> 0;
            case "partial" -> 1;
            case "extra" -> 3;
            default -> 2;
        };
        var dao = mock(DrugDao.class);
        var first = new Drug();
        first.setId(1);
        var second = new Drug();
        second.setId(2);
        when(dao.findByDemographicId(1001, false)).thenReturn(List.of(first, second));
        var chart = new BpmhForm2Handler();
        chart.setDemographicNo(1001);
        chart.setDrugDao(dao);
        chart.setDrugReasonDao(mock(DrugReasonDao.class));
        chart.setBpmhFormBean(new BpmhForm2Bean());
        chart.setFormBeanDrugList(null);

        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken(chart.getBpmhFormBean().getReviewToken());
        postForm(posted);
        when(request.getMethod()).thenReturn("POST");
        if (count > 0) {
            postChartRows(count);
            String[] versions = request.getParameterValues("bpmhReviewedVersion");
            versions[0] = chart.getBpmhFormBean().getDrugs().get(0).getReviewedVersion();
            if (count > 1) {
                versions[1] = chart.getBpmhFormBean().getDrugs().get(1).getReviewedVersion();
            }
            if ("stale".equals(submission)) {
                versions[1] = "another revision";
            }
        }
        doAnswer(call -> {
            chart.setBpmhFormBean(handedToHandler);
            chart.setFormBeanDrugList(null);
            return null;
        }).when(handler).populateFormBean();
        when(handler.getBpmhFormBean()).thenAnswer(call -> chart.getBpmhFormBean());

        if ("complete".equals(submission)) {
            when(handler.savePreparedHistory(any())).thenReturn(42);
            assertThat(action.save(request, response)).isNull();
            verify(handler).savePreparedHistory(any());
            assertThat(chart.getBpmhFormBean().getDrugs()).extracting(BpmhDrug::getInstruction)
                    .containsExactly("Instruction 1", "Instruction 2");
            return;
        }
        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhReviewChanged", true);
        verify(handler, never()).prepareHistory();
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
        var draft = chart.getBpmhFormBean();
        assertThat(draft.getReviewToken()).isEqualTo(posted.getReviewToken());
        if (count > 0) {
            assertThat(draft.getDrugs().get(0).getInstruction()).isEqualTo("Instruction 1");
        }
        if (count > 2) {
            assertThat(draft.getRemovedReviewRows()).extracting(BpmhDrug::getId).containsExactly("3");
        } else {
            assertThat(draft.getDrugs().get(1).isReviewChanged()).isTrue();
        }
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
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);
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
            case "mixed" -> setParam("form.drugs[0].id", "");
            case "mixedIndex" -> when(request.getParameterValues("bpmhRowIndex")).thenReturn(new String[]{"0"});
            case "chartName" -> request.getParameterValues("bpmhReportedMedication")[0] = "Substituted name";
            case "reportedVersion" -> ids[256] = "";
            case "tooManyReported" -> {
                Arrays.fill(ids, "");
                Arrays.fill(request.getParameterValues("bpmhReviewedVersion"), "");
                Arrays.fill(request.getParameterValues("bpmhReportedMedication"), "Additional item");
            }
            default -> { }
        }
        when(handler.savePreparedHistory(any())).thenReturn(42);
        assertThat(action.save(request, response)).isNull();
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
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        var chart = new BpmhDrug();
        chart.setId("55");
        chart.setReviewedVersion("chart version");
        if ("mixed".equals(shape)) {
            chart.setInstruction("legacy field");
        }
        if ("mixedUse".equals(shape)) {
            chart.setPatientReportedUse("legacy field");
        }
        if ("mixedName".equals(shape)) {
            chart.setReportedMedication("legacy field");
        }
        if ("emptyId".equals(shape) || "unexpectedId".equals(shape)) {
            posted.setDrugs(List.of(chart));
            when(request.getParameter("form.drugs[2].id")).thenReturn("emptyId".equals(shape) ? "" : "57");
        } else {
            var additional = "omittedChart".equals(shape) ? new BpmhDrug() : null;
            posted.setDrugs(Arrays.asList(chart, additional, new BpmhDrug()));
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
        postForm(posted);
        assertThat(action.save(request, response)).isNull();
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
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        var chart = new BpmhDrug();
        chart.setId("55");
        posted.setDrugs(List.of(chart));
        postForm(posted);
        var fields = Map.of("bpmhRowIndex", "0", "bpmhReportedMedication", "",
                "bpmhReportedUse", "With meals", "bpmhInstruction", "Reviewed");
        fields.forEach((name, value) -> {
            if (!name.equals(omitted)) {
                when(request.getParameterValues(name)).thenReturn(new String[]{value});
            }
        });

        assertThat(action.save(request, response)).isNull();
        verify(response).setStatus(400);
        verify(handler, never()).savePreparedHistory(any());
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldKeepOnlyTheEditableDraft_whenTheChartCannotBeReadAfterRollback() {
        when(request.getMethod()).thenReturn("POST");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setNote("Current note");
        posted.setReviewToken("stale");
        var reported = new BpmhDrug();
        reported.setReportedMedication("Written medicine");
        reported.setPatientReportedUse("Patient's words");
        posted.setDrugs(List.of(reported));
        var conflict = new PersistenceException(new SQLException("lock", "40001", 1213));
        var lockedService = new BpmhSubmissionService(registered(SecurityInfoManager.class),
                registered(PlatformTransactionManager.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.AllergyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicCustDao.class),
                mock(DrugDao.class),
                mock(DrugReasonDao.class),
                mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9Dao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.Icd9SynonymDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.FormBPMHDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ContactSpecialtyDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.ProfessionalContactDao.class),
                mock(io.github.carlos_emr.carlos.commn.dao.DemographicContactDao.class),
                mock(io.github.carlos_emr.carlos.form.OriginalFormTable.class),
                mock(io.github.carlos_emr.carlos.commn.dao.CdsImportPreparationDao.class),
                mock(io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportConfigurationService.class)) {
            @Override
            protected <T> T inReviewTransaction(Supplier<T> work) {
                throw conflict;
            }
        };
        var locked = new BpmhFormRetrieveController(registered(SecurityInfoManager.class), lockedService);
        postForm(posted);
        assertThat(locked.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(409);
        var draft = ArgumentCaptor.forClass(BpmhForm2Bean.class);
        verify(request).setAttribute(eq("bpmh"), draft.capture());
        assertThat(draft.getValue().getNote()).isEqualTo("Current note");
        assertThat(draft.getValue().getDrugs().getFirst().getPatientReportedUse()).isEqualTo("Patient's words");
        assertThat(draft.getValue().getReviewToken()).isEqualTo("stale");
        verify(request).setAttribute("bpmhReviewUnavailable", true);
        verify(handler, never()).savePreparedHistory(any());
    }

    @Test
    void shouldSayThatNothingWasSaved_whenAnInstalledFormKeepsTheHistories() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);
        when(handler.savePreparedHistory(any())).thenThrow(new StaleFormRevisionException());

        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.REFUSED_VIEW);

        verify(response).setStatus(409);
        verify(request).setAttribute("formSubmissionMessageKey", "global.formSubmission.stale");
    }

    @Test
    void shouldReturnConflict_whenSavingHistoryEncountersAWrappedDatabaseLock() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        var posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);
        when(handler.savePreparedHistory(any())).thenThrow(new PersistenceException(
                new SQLException("synthetic lock timeout", "HY000", 1205)));
        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(409);
        verify(request).setAttribute("bpmhReviewChanged", true);
    }

    @Test
    void shouldRequireFormWritePrivilege_whenCreatingNewSnapshot() {
        when(request.getMethod()).thenReturn("POST");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", "w", 1001)).thenReturn(false);
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);

        assertThatThrownBy(() -> action.save(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");

        verify(handler, never()).populateFormBean();
        verify(handler, never()).savePreparedHistory(any());
    }

    @Test
    void shouldRejectWhitespaceReportedMedication_andPreserveRowText() {
        when(request.getMethod()).thenReturn("POST");
        BpmhDrug reported = new BpmhDrug();
        reported.setReportedMedication("   ");
        reported.setPatientReportedUse("Takes at bedtime");
        reported.setInstruction("Clarify product name");
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        posted.setDrugs(new ArrayList<>(List.of(reported)));
        filled.setReviewToken("reviewed");
        filled.setDrugs(new ArrayList<>(List.of(reported)));
        postForm(posted);

        assertThat(action.save(request, response)).isEqualTo(BpmhFormRetrieveController.BPMH_VIEW);
        verify(response).setStatus(HttpServletResponse.SC_BAD_REQUEST);
        verify(request).setAttribute("bpmhInvalidReportedMedication", true);
        assertThat(handedToHandler.getDrugs()).hasSize(1);
        assertThat(handedToHandler.getDrugs().get(0).getPatientReportedUse()).isEqualTo("Takes at bedtime");
        assertThat(handedToHandler.getDrugs().get(0).getInstruction()).isEqualTo("Clarify product name");
        verify(handler, never()).savePreparedHistory(any());
    }

    @Test
    void shouldSaveEveryReviewedChartRow_insideTheReviewTransaction() throws Exception {
        when(request.getMethod()).thenReturn("POST");
        when(request.getContextPath()).thenReturn("/carlos");
        var savedInsideTransaction = new AtomicReference<Boolean>(false);
        when(handler.savePreparedHistory(any())).thenAnswer(call -> {
            assertThat(reviewTransactionActive).isTrue();
            savedInsideTransaction.set(true);
            return 42;
        });
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId("0");
        posted.setReviewToken("reviewed");
        filled.setReviewToken("reviewed");
        postForm(posted);
        postChartRows(257);

        assertThat(action.save(request, response)).isNull();

        assertThat(savedInsideTransaction.get()).isTrue();
        assertAllChartRows(handedToHandler);
        verify(handler).savePreparedHistory(any());
        verify(response).sendRedirect("/carlos/formBPMH?method=fetch&demographic_no=1001&formId=42&provNo=");
    }

    /** The paper of this form travels with its package. Print stored a new history, so nothing may be stored for it now. */
    @ParameterizedTest
    @ValueSource(strings = {"0", "7", "-5"})
    void shouldExplainThatThePrintedPageIsMissing_withoutReadingOrSaving(String formId) throws Exception {
        when(request.getMethod()).thenReturn("POST");
        BpmhForm2Bean posted = new BpmhForm2Bean();
        posted.setDemographicNo("1001");
        posted.setFormId(formId);
        postForm(posted);

        assertThat(action.print(request, response)).isNull();

        verify(request).setAttribute(RefusalNotice.KEY_ATTRIBUTE, "error.refusal.formPrintedPageMissing");
        verify(response).sendError(eq(422), any());
        assertThat(handedToHandler).isNull();
        verifyNoInteractions(handler);
        verify(response, never()).getOutputStream();
    }

    @Test
    void shouldRejectAFormRequestWithoutAPatientBeforeReadingTheChart() {
        assertThat(action.open(request, response)).isNull();
        verify(response).setStatus(400);
        verifyNoInteractions(handler);
    }

    @Test
    void shouldReturnForbiddenWhenThePatientsDirectiveDeniesTheForm() {
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_form", "r", 1001))
                .thenThrow(new PatientDirectiveException());
        assertThat(action.open(request, response)).isNull();
        verify(response).setStatus(403);
        verifyNoInteractions(handler);
    }

    @Test
    void shouldDenyAccess_whenFormReadPrivilegeMissingOnFetchOrSavedPrint() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_form"), eq("r"), nullable(Integer.class))).thenReturn(false);
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn("0");

        assertThatThrownBy(() -> action.open(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");

        when(request.getMethod()).thenReturn("POST");
        BpmhForm2Bean savedHistory = new BpmhForm2Bean();
        savedHistory.setDemographicNo("1001");
        savedHistory.setFormId("9");
        postForm(savedHistory);

        assertThatThrownBy(() -> action.print(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_form)");
        verifyNoInteractions(handler);
    }

    /**
     * A chart review redisplays an unsaved draft, which the page offers only for a new form (id 0). A review
     * posted for a saved history is refused before the chart or the history is read.
     */
    @Test
    void shouldRefuseAChartReview_forASavedHistory() {
        when(request.getMethod()).thenReturn("POST");
        BpmhForm2Bean saved = new BpmhForm2Bean();
        saved.setDemographicNo("1001");
        saved.setFormId("7");
        postForm(saved);

        assertThat(action.review(request, response)).isNull();
        verify(response).setStatus(400);
        verifyNoInteractions(handler);
    }

    /** Opening a form needs 0 for a new form or a saved history's id; any other history number is refused. */
    @ParameterizedTest
    @ValueSource(strings = {"-1", "invalid"})
    void shouldRefuseOpeningAForm_withAnInvalidHistoryNumber(String formId) {
        when(request.getParameter("demographic_no")).thenReturn("1001");
        when(request.getParameter("formId")).thenReturn(formId);

        assertThat(action.open(request, response)).isNull();
        verify(response).setStatus(400);
        verifyNoInteractions(handler);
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
        BpmhForm2Bean draft = new BpmhForm2Bean();
        draft.setDemographicNo("1001");
        draft.setFormId("0");
        postForm(draft);

        assertThatThrownBy(() -> action.review(request, response))
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (" + withdrawn + ")");
        verify(securityInfoManager, times(2)).hasPrivilege(loggedInInfo, withdrawn, "r", 1001);
        verifyNoInteractions(handler);
    }
}
