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
package io.github.carlos_emr.carlos.commn.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Hashtable;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetUserCreatedDao;
import io.github.carlos_emr.carlos.commn.model.FlowSheetUserCreated;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementFlowSheet;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;

/** A new flowsheet is stored first and then made known, once for each time the form was opened. */
@DisplayName("Creating a flowsheet")
@Tag("unit")
@Tag("clinical")
class FlowsheetCreateControllerUnitTest extends CarlosUnitTestBase {

    private static final String CREATE = "/encounter/oscarMeasurements/adminFlowsheet/CreateFlowsheet";
    private static final String FORM = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet.jsp";
    private static final String EDITOR = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp";

    private final MeasurementTemplateFlowSheetConfig known = mock(MeasurementTemplateFlowSheetConfig.class);
    private final Hashtable<String, String> names = new Hashtable<>(Map.of("U1", "Existing 1", "U3", "Existing 3"));
    private FlowSheetUserCreatedDao stored;
    private SecurityInfoManager security;
    private PageServletFixture pages;
    private HttpSession session;
    private MockHttpServletRequest request;
    private MockedStatic<MeasurementTemplateFlowSheetConfig> lookup;

    @BeforeEach
    void prepare() {
        stored = createAndRegisterMock(FlowSheetUserCreatedDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao.class);
        createAndRegisterMock(PlatformTransactionManager.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosNewFlowsheetViewModelAssembler.class);
        security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_admin.flowsheet"), eq("w"), any())).thenReturn(true);
        lookup = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        lookup.when(MeasurementTemplateFlowSheetConfig::getInstance).thenReturn(known);
        when(known.getFlowsheetDisplayNames()).thenReturn(names);
        when(known.addFlowsheet(any(), any())).thenAnswer(call -> {
            MeasurementFlowSheet added = call.getArgument(0);
            names.put(added.getName(), added.getDisplayName());
            return added.getName();
        });
        doAnswer(call -> {
            ReflectionTestUtils.setField((Object) call.getArgument(0), "id", 42);
            return null;
        }).when(stored).persist(any(FlowSheetUserCreated.class));
        pages = PageServletFixture.withRegisteredMocks(FlowsheetCreateController.class);
        session = pages.signedIn("GET", CREATE).getSession();
    }

    @AfterEach
    void release() {
        pages.close();
        lookup.close();
    }

    private MockHttpServletResponse create(Map<String, String> changed) throws Exception {
        request = pages.request("POST", CREATE);
        request.setSession(session);
        Map.of("displayName", " Clinic Diabetes Flow ", "dxcodeTriggers", " icd9:250 ", "warningColour", "yellow",
                "recommendationColour", "green").forEach(request::setParameter);
        changed.forEach(request::setParameter);
        return pages.send(request);
    }

    @Test
    void shouldOpenTheEditor_afterTheFlowsheetIsStoredAndMadeKnown() throws Exception {
        when(security.hasPrivilege(any(), eq("_flowsheet"), eq("w"), any())).thenReturn(true);

        assertThat(create(Map.of()).getForwardedUrl()).isEqualTo(EDITOR);

        assertThat(request.getAttribute("flowsheet")).as("the names U1 and U3 are taken").isEqualTo("U4");
        var saved = ArgumentCaptor.forClass(FlowSheetUserCreated.class);
        verify(stored).persist(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("U4");
        assertThat(saved.getValue().getDisplayName()).isEqualTo("Clinic Diabetes Flow");
        assertThat(saved.getValue().getDxcodeTriggers()).isEqualTo("icd9:250");
        assertThat(saved.getValue().getWarningColour()).isEqualTo("yellow");
        assertThat(saved.getValue().getRecommendationColour()).isEqualTo("green");
        assertThat(saved.getValue().getArchived()).isFalse();
        assertThat(saved.getValue().getCreatedDate()).isNotNull();
        var added = ArgumentCaptor.forClass(MeasurementFlowSheet.class);
        verify(known).addFlowsheet(added.capture(), eq(42));
        assertThat(added.getValue().getName()).isEqualTo("U4");
        assertThat(added.getValue().getDisplayName()).isEqualTo("Clinic Diabetes Flow");
    }

    @ParameterizedTest
    @ValueSource(strings = {"_admin", "_admin.flowsheet"})
    void shouldConfirmTheFlowsheet_whenTheUserMayNotEditIt(String right) throws Exception {
        when(security.hasPrivilege(any(), eq("_admin.flowsheet"), eq("w"), any())).thenReturn(false);
        when(security.hasPrivilege(any(), eq(right), eq("w"), any())).thenReturn(true);

        assertThat(create(Map.of()).getForwardedUrl()).isEqualTo(FORM);

        assertThat(request.getAttribute("createdFlowsheetName")).isEqualTo("Clinic Diabetes Flow");
        verify(stored).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    void shouldCreateNothing_withoutTheRightToAdministerFlowsheets() throws Exception {
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(false);
        when(security.hasPrivilege(any(), eq("_flowsheet"), eq("w"), any())).thenReturn(true);
        assertThat(create(Map.of()).getStatus()).isEqualTo(403);
        for (String verb : List.of("GET", "HEAD", "PUT")) {
            assertThat(pages.send(pages.signedIn(verb, CREATE)).getStatus()).as(verb).isEqualTo(405);
        }

        verifyNoInteractions(stored);
    }

    @ParameterizedTest
    @CsvSource({"dxcodeTriggers,'',Diagnosis code triggers are required to create a flowsheet.",
            "dxcodeTriggers,'   ',Diagnosis code triggers are required to create a flowsheet.",
            "displayName,'',A display name is required to create a flowsheet.",
            "displayName,'   ',A display name is required to create a flowsheet."})
    void shouldShowTheFormAgain_whenAValueIsMissing(String field, String value, String message) throws Exception {
        MockHttpServletResponse response = create(Map.of(field, value));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(FORM);
        assertThat(request.getAttribute("errorMessage")).isEqualTo(message);
        verifyNoInteractions(stored);
        verify(known, never()).addFlowsheet(any(), any());
    }

    @Test
    void shouldReportTriggersFirst_whenBothTriggersAndDisplayNameAreBlank() throws Exception {
        MockHttpServletResponse response = create(Map.of("displayName", "   ", "dxcodeTriggers", "   "));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(FORM);
        assertThat(request.getAttribute("errorMessage"))
                .isEqualTo("Diagnosis code triggers are required to create a flowsheet.");
        verifyNoInteractions(stored);
        verify(known, never()).addFlowsheet(any(), any());
    }

    @ParameterizedTest
    @CsvSource({"dxcodeTriggers,Diagnosis code triggers are required to create a flowsheet.",
            "displayName,A display name is required to create a flowsheet."})
    void shouldShowTheFormAgain_whenAValueIsUnicodeWhitespace(String field, String message) throws Exception {
        MockHttpServletResponse response = create(Map.of(field, "\u3000"));

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getForwardedUrl()).isEqualTo(FORM);
        assertThat(request.getAttribute("errorMessage")).isEqualTo(message);
        verifyNoInteractions(stored);
        verify(known, never()).addFlowsheet(any(), any());
    }

    @Test
    void shouldNotMakeTheFlowsheetKnown_whenItCannotBeStored() throws Exception {
        doThrow(new IllegalStateException("FAKE failure")).when(stored).persist(any(FlowSheetUserCreated.class));

        assertThat(create(Map.of()).getStatus()).isEqualTo(500);

        verify(known, never()).addFlowsheet(any(), any());
    }

    @Test
    void shouldCreateOneFlowsheet_whenTheSameFormIsSentTwice() throws Exception {
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.FLOWSHEET_CREATE, null);
        create(Map.of(FormSubmissionGuard.PARAMETER, token));

        assertThat(create(Map.of(FormSubmissionGuard.PARAMETER, token, "displayName", "Repeat Must Not Be Shown")).getForwardedUrl())
                .isEqualTo(FORM);

        assertThat(request.getAttribute("createdFlowsheetName")).isEqualTo("Clinic Diabetes Flow");
        verify(stored).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    void shouldRefuseTheRepeat_whenTheFlowsheetIsNoLongerKnown() throws Exception {
        String token = FormSubmissionGuard.issue(session, FormSubmissionGuard.Scope.FLOWSHEET_CREATE, null);
        create(Map.of(FormSubmissionGuard.PARAMETER, token));
        names.clear();

        MockHttpServletResponse response = create(Map.of(FormSubmissionGuard.PARAMETER, token));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verify(stored).persist(any(FlowSheetUserCreated.class));
    }

    @Test
    void shouldCreateNothing_whenTheFormWasNotIssuedToThisSession() throws Exception {
        MockHttpServletResponse response = create(Map.of(FormSubmissionGuard.PARAMETER, UUID.randomUUID().toString()));

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/formSubmissionRefused.jsp");
        verifyNoInteractions(stored);
    }
}
