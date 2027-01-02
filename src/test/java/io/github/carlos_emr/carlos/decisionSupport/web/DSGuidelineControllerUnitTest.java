/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.decisionSupport.web;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.decisionSupport.model.DSCondition;
import io.github.carlos_emr.carlos.decisionSupport.model.DSConsequence;
import io.github.carlos_emr.carlos.decisionSupport.model.DSDemographicAccess;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class DSGuidelineControllerUnitTest extends CarlosUnitTestBase {
    private static final String ADDRESS = "/encounter/decisionSupport/";
    private static final String PAGES = "/WEB-INF/jsp/encounter/decisionSupport/";

    private final DSService service = mock(DSService.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final DemographicManager patients = mock(DemographicManager.class);
    private final GuidelineConditionLoader conditions = spy(new GuidelineConditionLoader());
    private final CarlosGuidelineListViewModelAssembler listViewModel = new CarlosGuidelineListViewModelAssembler();
    private final CarlosGuidelineDetailViewModelAssembler detailViewModel = new CarlosGuidelineDetailViewModelAssembler();
    private PageServletFixture pages;
    private MockHttpServletRequest request;

    @BeforeEach
    void prepare() {
        for (String object : List.of("_demographic", "_eChart")) {
            when(security.hasPrivilege(any(), eq(object), eq("r"), isNull())).thenReturn(true);
            when(security.hasPrivilege(any(), eq(object), eq("r"), eq("101"))).thenReturn(true);
        }
        when(security.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(true);
        pages = PageServletFixture.with(security, DSGuidelineController.class,
                () -> new DSGuidelineController(security, service, patients, conditions, listViewModel, detailViewModel));
        open("guidelineList");
        request.setParameter("provider_no", "42");
    }

    @AfterEach
    void close() {
        pages.close();
    }

    private void open(String address) {
        request = pages.signedIn("GET", ADDRESS + address);
    }

    private MockHttpServletResponse send() throws Exception {
        return pages.send(request);
    }

    @Test
    void shouldEvaluateListWithLoggedInContext_whenPatientIsSelected() throws Exception {
        var passed = mock(DSGuideline.class);
        var failed = mock(DSGuideline.class);
        when(passed.getId()).thenReturn(7);
        when(failed.getId()).thenReturn(8);
        when(passed.evaluateBoolean(any(), eq("101"))).thenReturn(true);
        when(failed.evaluateBoolean(any(), eq("101"))).thenReturn(false);
        var guidelines = List.of(passed, failed);
        when(service.getDsGuidelinesByProvider("42")).thenReturn(guidelines);
        request.setParameter("demographic_no", "101");

        assertEquals(PAGES + "guidelineList.jsp", send().getForwardedUrl());

        assertSame(guidelines, request.getAttribute("guidelines"));
        assertEquals(Map.of(7, true, 8, false), request.getAttribute("guidelineResults"));
        var page = (CarlosGuidelineListViewModel) request.getAttribute("page");
        assertNotNull(page);
        assertEquals("101", page.demographicNo());
        assertTrue(page.showEvaluation());
        assertEquals(2, page.rows().size());
        assertTrue(page.rows().get(0).passed());
        assertEquals("/encounter/decisionSupport/guidelineDetail?guidelineId=7&provider_no=42&demographic_no=101",
                page.rows().get(0).detailUrl());
        assertFalse(page.rows().get(1).passed());
        verify(passed).evaluateBoolean(argThat(user -> "999998".equals(user.getLoggedInProviderNo())), eq("101"));
        verify(failed).evaluateBoolean(argThat(user -> "999998".equals(user.getLoggedInProviderNo())), eq("101"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void shouldReturnMetadataWithoutEvaluation_whenNoPatientIsSelected(String patient) throws Exception {
        var guideline = mock(DSGuideline.class);
        when(service.getDsGuidelinesByProvider("42")).thenReturn(List.of(guideline));
        if (patient != null) request.setParameter("demographic_no", patient);

        assertEquals(PAGES + "guidelineList.jsp", send().getForwardedUrl());

        assertEquals(Map.of(), request.getAttribute("guidelineResults"));
        var page = (CarlosGuidelineListViewModel) request.getAttribute("page");
        assertNotNull(page);
        assertNull(page.demographicNo());
        assertFalse(page.showEvaluation());
        verify(guideline, never()).evaluate(any(), any());
        verify(guideline, never()).evaluate(any(), any(), any());
        verify(guideline, never()).evaluate(any(), any(), any(), any());
        verify(guideline, never()).evaluateBoolean(any(), any());
    }

    @Test
    void shouldReturnEmptyList_whenProviderIsAbsent() throws Exception {
        request.removeParameter("provider_no");
        request.setParameter("demographic_no", "101");

        assertEquals(PAGES + "guidelineList.jsp", send().getForwardedUrl());

        assertEquals(List.of(), request.getAttribute("guidelines"));
        assertEquals(Map.of(), request.getAttribute("guidelineResults"));
        var page = (CarlosGuidelineListViewModel) request.getAttribute("page");
        assertNotNull(page);
        assertEquals(List.of(), page.rows());
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @CsvSource({"guidelineList,_demographic", "guidelineList,_eChart", "guidelineDetail,_demographic", "guidelineDetail,_eChart"})
    void shouldRefuseEvaluation_whenReadPermissionIsMissing(String address, String object) throws Exception {
        open(address);
        request.setParameter("guidelineId", "5");
        request.setParameter("provider_no", "42");
        assertRefusedWithout(object, null);
        request.setParameter("demographic_no", "101");
        assertRefusedWithout(object, "101");
    }

    private void assertRefusedWithout(String object, String patient) throws Exception {
        when(security.hasPrivilege(any(), eq(object), eq("r"), eq(patient))).thenReturn(false);
        assertEquals(403, send().getStatus());
        when(security.hasPrivilege(any(), eq(object), eq("r"), eq(patient))).thenReturn(true);
        verifyNoInteractions(service, patients, conditions);
    }

    @ParameterizedTest
    @ValueSource(strings = {"guidelineList", "guidelineDetail"})
    void shouldRefuseEvaluation_whenTheChartIsLocked(String address) throws Exception {
        open(address);
        request.setParameter("guidelineId", "5");
        request.setParameter("demographic_no", "101");
        when(security.isAllowedAccessToPatientRecord(any(), eq(101))).thenReturn(false);
        assertEquals(403, send().getStatus());
        verifyNoInteractions(service, patients, conditions);
    }

    // #6328: the detail view says "not shown" for modules without a patient value instead of
    // reporting the designed null as "Error: Cannot get patient data".
    @ParameterizedTest
    @EnumSource(DSDemographicAccess.Module.class)
    void shouldFlagValuesShownFromModule_whenDetailListsConditions(DSDemographicAccess.Module module) throws Exception {
        DSCondition condition = new DSCondition();
        condition.setConditionType(module);
        var guideline = guidelineWith(condition);
        open("guidelineDetail");
        request.setParameter("guidelineId", "5");

        assertEquals(PAGES + "guidelineDetail.jsp", send().getForwardedUrl());

        assertSame(guideline, request.getAttribute("guideline"));
        assertEquals(List.of(new GuidelineCondition(condition, null, null, module.displaysPatientValues())),
                request.getAttribute("conditionResults"));
        assertNull(request.getAttribute("patientName"));
        var page = (CarlosGuidelineDetailViewModel) request.getAttribute("page");
        assertNotNull(page);
        assertEquals(List.of(new CarlosGuidelineDetailViewModel.ConditionRow(
                module.toString(), "", "", module.displaysPatientValues(), null, false, "even")),
                page.conditionRows());
        verifyNoInteractions(patients);
    }

    @Test
    void shouldNotShowValues_whenConditionHasNoModule() {
        assertFalse(new GuidelineCondition(new DSCondition(), null, null).valuesShown());
    }

    @Test
    void shouldShowWhatTheGuidelineSays_aboutThePatient() throws Exception {
        DSCondition condition = new DSCondition();
        var guideline = guidelineWith(condition);
        var consequence = new DSConsequence();
        consequence.setText("FAKE recommendation");
        var consequences = List.of(consequence);
        when(guideline.evaluate(any(), eq("101"))).thenReturn(consequences);
        var rows = List.of(new GuidelineCondition(condition, true, "FAKE value"));
        doReturn(rows).when(conditions).evaluate(eq(guideline), any(), eq("101"));
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE-Given");
        patient.setLastName("FAKE-Family");
        when(patients.getDemographic(any(), eq("101"))).thenReturn(patient);
        open("guidelineDetail");
        request.setParameter("guidelineId", "5");
        request.setParameter("demographic_no", "101");
        request.setParameter("provider_no", "42");

        assertEquals(PAGES + "guidelineDetail.jsp", send().getForwardedUrl());

        assertEquals("FAKE-Given FAKE-Family", request.getAttribute("patientName"));
        assertSame(consequences, request.getAttribute("consequences"));
        assertSame(rows, request.getAttribute("conditionResults"));
        var page = (CarlosGuidelineDetailViewModel) request.getAttribute("page");
        assertNotNull(page);
        assertEquals("FAKE-Given FAKE-Family", page.patientName());
        assertEquals(List.of("FAKE recommendation"), page.consequenceTexts());
        assertEquals("/encounter/decisionSupport/guidelineList?demographic_no=101&provider_no=42",
                page.guidelineListUrl());
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,101,400", "abc,101,400", "5,abc,400", "5,0,400", "6,101,404", "5,101,404"}, nullValues = "NULL")
    void shouldSayWhatIsWrong_whenGuidelineOrPatientIsUnusable(String guideline, String patient, int status) throws Exception {
        guidelineWith(new DSCondition());
        open("guidelineDetail");
        if (guideline != null) {
            request.setParameter("guidelineId", guideline);
        }
        request.setParameter("demographic_no", patient);

        assertEquals(status, send().getStatus());

        verifyNoInteractions(conditions);
    }

    /** The links as {@code RecordUxService} and {@code DecisionSupportSummary} write them into their REST answers. */
    @ParameterizedTest
    @CsvSource({"list,guidelineList", "detail,guidelineDetail"})
    void shouldPassOnThePublishedLinks_ofTheRestAnswers(String method, String address) throws Exception {
        open("guidelineAction");
        request.setParameter("method", method);
        request.setParameter("guidelineId", "5");
        request.setParameter("provider_no", "999998");
        request.setParameter("demographic_no", "101");

        assertEquals(ADDRESS + address, send().getForwardedUrl());

        verifyNoInteractions(service, patients, conditions);
    }

    @ParameterizedTest
    @CsvSource(value = {"GET,NULL,400", "GET,delete,400", "POST,list,405"}, nullValues = "NULL")
    void shouldRefuseEverythingElse_atThePublishedAddress(String http, String method, int status) throws Exception {
        request = pages.signedIn(http, ADDRESS + "guidelineAction");
        if (method != null) {
            request.setParameter("method", method);
        }

        assertEquals(status, send().getStatus());

        verifyNoInteractions(service, patients, conditions);
    }

    private DSGuideline guidelineWith(DSCondition condition) {
        var guideline = mock(DSGuideline.class);
        when(guideline.getConditions()).thenReturn(List.of(condition));
        when(service.findGuideline(5)).thenReturn(guideline);
        return guideline;
    }
}
