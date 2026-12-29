/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.decisionSupport.web;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.decisionSupport.model.DSCondition;
import io.github.carlos_emr.carlos.decisionSupport.model.DSDemographicAccess;
import io.github.carlos_emr.carlos.decisionSupport.model.DSGuideline;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DSGuidelineControllerUnitTest extends CarlosUnitTestBase {
    private DSGuidelineController action;
    private MockHttpServletRequest request;
    private DSService service;
    private SecurityInfoManager security;
    private LoggedInInfo user;

    @BeforeEach
    void prepare() {
        request = new MockHttpServletRequest();
        user = mock(LoggedInInfo.class);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        service = mock(DSService.class);
        security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(user, "_demographic", "r", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_eChart", "r", null)).thenReturn(true);
        when(security.hasPrivilege(user, "_eChart", "r", "101")).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", "r", "101")).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(true);
        action = new DSGuidelineController(security, service);
        request.setParameter("provider_no", "42");
    }

    @Test
    void shouldEvaluateListWithLoggedInContext_whenPatientIsSelected() throws Exception {
        var passed = mock(DSGuideline.class);
        var failed = mock(DSGuideline.class);
        when(passed.getId()).thenReturn(7);
        when(failed.getId()).thenReturn(8);
        when(passed.evaluateBoolean(user, "101")).thenReturn(true);
        when(failed.evaluateBoolean(user, "101")).thenReturn(false);
        var guidelines = List.of(passed, failed);
        when(service.getDsGuidelinesByProvider("42")).thenReturn(guidelines);
        request.setParameter("demographic_no", "101");

        assertEquals("guidelineList", action.execute(request, new MockHttpServletResponse()));

        assertSame(guidelines, request.getAttribute("guidelines"));
        assertEquals(Map.of(7, true, 8, false), request.getAttribute("guidelineResults"));
        verify(passed).evaluateBoolean(user, "101");
        verify(failed).evaluateBoolean(user, "101");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void shouldReturnMetadataWithoutEvaluation_whenNoPatientIsSelected(String patient) throws Exception {
        var guideline = mock(DSGuideline.class);
        when(service.getDsGuidelinesByProvider("42")).thenReturn(List.of(guideline));
        if (patient != null) request.setParameter("demographic_no", patient);

        assertEquals("guidelineList", action.execute(request, new MockHttpServletResponse()));

        assertEquals(Map.of(), request.getAttribute("guidelineResults"));
        verifyNoInteractions(guideline);
    }

    @Test
    void shouldReturnEmptyList_whenProviderIsAbsent() throws Exception {
        request.removeParameter("provider_no");
        request.setParameter("demographic_no", "101");

        assertEquals("guidelineList", action.execute(request, new MockHttpServletResponse()));

        assertEquals(List.of(), request.getAttribute("guidelines"));
        assertEquals(Map.of(), request.getAttribute("guidelineResults"));
        verifyNoInteractions(service);
    }

    @Test
    void shouldRefuseEvaluation_whenReadPermissionIsMissing() {
        when(security.hasPrivilege(user, "_demographic", "r", null)).thenReturn(false);
        request.setParameter("demographic_no", "101");

        assertThrows(SecurityException.class, () -> DeclaredRights.check(action, "execute", security, request));

        verifyNoInteractions(service);
    }

    @Test
    void shouldRefuseEvaluation_whenChartPermissionIsMissing() {
        when(security.hasPrivilege(user, "_eChart", "r", null)).thenReturn(false);
        request.setParameter("demographic_no", "101");

        assertThrows(SecurityException.class, () -> action.execute(request, new MockHttpServletResponse()));

        verifyNoInteractions(service);
    }

    // #6328: the detail view says "not shown" for modules without a patient value instead of
    // reporting the designed null as "Error: Cannot get patient data".
    @ParameterizedTest
    @EnumSource(DSDemographicAccess.Module.class)
    void shouldFlagValuesShownFromModule_whenDetailListsConditions(DSDemographicAccess.Module module) throws Exception {
        DSCondition condition = new DSCondition();
        condition.setConditionType(module);
        var guideline = mock(DSGuideline.class);
        when(guideline.getConditions()).thenReturn(List.of(condition));
        when(service.findGuideline(5)).thenReturn(guideline);
        request.setParameter("method", "detail");
        request.setParameter("guidelineId", "5");

        assertEquals("guidelineDetail", action.execute(request, new MockHttpServletResponse()));

        @SuppressWarnings("unchecked")
        var rows = (List<DSGuidelineController.ConditionResult>) request.getAttribute("conditionResults");
        assertEquals(1, rows.size());
        assertSame(condition, rows.get(0).getCondition());
        assertEquals(module.displaysPatientValues(), rows.get(0).isValuesShown());
    }

    @Test
    void shouldNotShowValues_whenConditionHasNoModule() {
        assertFalse(action.new ConditionResult(new DSCondition(), null, null).isValuesShown());
        assertFalse(action.new ConditionResult(null, null, null).isValuesShown());
    }

    @Test
    void shouldRefuseEvaluation_whenTheChartIsLocked() {
        request.setParameter("demographic_no", "101");
        when(security.isAllowedAccessToPatientRecord(user, 101)).thenReturn(false);
        assertThrows(SecurityException.class, () -> action.execute(request, new MockHttpServletResponse()));
        verifyNoInteractions(service);
    }
}
