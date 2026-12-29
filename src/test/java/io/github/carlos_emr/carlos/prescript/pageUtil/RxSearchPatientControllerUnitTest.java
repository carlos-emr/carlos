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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;

import jakarta.servlet.http.HttpServletRequest;

import java.util.HashMap;
import java.util.Map;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("RxSearchPatientController Tests")
@Tag("unit")
@Tag("prescript")
class RxSearchPatientControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<RxPatientData> rxPatientDataMock;
    private AutoCloseable mocks;
    private final Map<String, Object> requestAttributes = new HashMap<>();

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;
    @Mock
    private DemographicManager mockDemographicManager;
    @Mock
    private AllergyDao mockAllergyDao;
    @Mock
    private PartialDateDao mockPartialDateDao;
    @Mock
    private LoggedInInfo mockLoggedInInfo;
    @Mock
    private HttpServletRequest mockRequest;

    private RxSearchPatientController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        // Bootstrap RxPatientData if this test loads it first. Search is mocked at the
        // action's collaborator boundary: its static manager may belong to an earlier test.
        registerMock(DemographicManager.class, mockDemographicManager);
        registerMock(AllergyDao.class, mockAllergyDao);
        registerMock(PartialDateDao.class, mockPartialDateDao);
        rxPatientDataMock = mockStatic(RxPatientData.class);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(true);
        doAnswer(invocation -> {
            requestAttributes.put(invocation.getArgument(0), invocation.getArgument(1));
            return null;
        }).when(mockRequest).setAttribute(anyString(), any());

        action = newController(RxSearchPatientController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (rxPatientDataMock != null) {
            rxPatientDataMock.close();
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
        if (mocks != null) {
            mocks.close();
        }
    }

    @Test
    void shouldRejectBlankSurname_withoutCallingPatientLookup() {
        when(mockRequest.getParameter("surname")).thenReturn("   ");

        String result = action.execute();

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(requestAttributes).containsEntry(RxSearchPatientController.ATTR_SEARCH_PERFORMED, Boolean.TRUE)
                .containsEntry(RxSearchPatientController.ATTR_SEARCH_SURNAME, "");
        assertThat((RxPatientData.Patient[]) requestAttributes.get(RxSearchPatientController.ATTR_SEARCH_RESULTS)).isEmpty();
        rxPatientDataMock.verifyNoInteractions();
    }

    @Test
    void shouldPopulateSearchResults_forMatchingSurname() {
        Demographic first = new Demographic();
        first.setDemographicNo(101);
        first.setFirstName("Alice");
        first.setLastName("Smith");
        Demographic second = new Demographic();
        second.setDemographicNo(202);
        second.setFirstName("Bob");
        second.setLastName("Smith");

        when(mockRequest.getParameter("surname")).thenReturn(" Smith ");
        RxPatientData.Patient[] expected = {
                new RxPatientData.Patient(first), new RxPatientData.Patient(second)
        };
        rxPatientDataMock.when(() -> RxPatientData.PatientSearch(mockLoggedInInfo, "Smith", ""))
                .thenReturn(expected);

        String result = action.execute();
        RxPatientData.Patient[] results =
                (RxPatientData.Patient[]) requestAttributes.get(RxSearchPatientController.ATTR_SEARCH_RESULTS);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(requestAttributes).containsEntry(RxSearchPatientController.ATTR_SEARCH_PERFORMED, Boolean.TRUE)
                .containsEntry(RxSearchPatientController.ATTR_SEARCH_SURNAME, "Smith");
        assertThat(results).isSameAs(expected);
        rxPatientDataMock.verify(() -> RxPatientData.PatientSearch(mockLoggedInInfo, "Smith", ""));
        assertThat(results[0].getDemographicNo()).isEqualTo(101);
        assertThat(results[0].getFirstName()).isEqualTo("Alice");
        assertThat(results[1].getDemographicNo()).isEqualTo(202);
        assertThat(results[1].getFirstName()).isEqualTo("Bob");
    }

    @Test
    void shouldUseCurrentManager_whenSpringContextChanges() {
        rxPatientDataMock.when(() -> RxPatientData.PatientSearch(mockLoggedInInfo, "Smith", "")).thenCallRealMethod();
        when(mockRequest.getParameter("surname")).thenReturn("Smith");
        when(mockDemographicManager.searchDemographic(mockLoggedInInfo, "Smith,")).thenReturn(List.of());
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        var replacement = org.mockito.Mockito.mock(DemographicManager.class);
        Demographic patient = new Demographic();
        patient.setDemographicNo(303);
        when(replacement.searchDemographic(mockLoggedInInfo, "Smith,")).thenReturn(List.of(patient));
        registerMock(DemographicManager.class, replacement);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);

        RxPatientData.Patient[] results =
                (RxPatientData.Patient[]) requestAttributes.get(RxSearchPatientController.ATTR_SEARCH_RESULTS);
        assertThat(results).hasSize(1);
        assertThat(results[0].getDemographicNo()).isEqualTo(303);
        org.mockito.Mockito.verify(replacement).searchDemographic(mockLoggedInInfo, "Smith,");
    }

    @Test
    void shouldExposeEmptyResults_forNoMatches() {
        when(mockRequest.getParameter("surname")).thenReturn("NoMatches");
        rxPatientDataMock.when(() -> RxPatientData.PatientSearch(mockLoggedInInfo, "NoMatches", ""))
                .thenReturn(new RxPatientData.Patient[0]);

        String result = action.execute();
        RxPatientData.Patient[] results =
                (RxPatientData.Patient[]) requestAttributes.get(RxSearchPatientController.ATTR_SEARCH_RESULTS);

        assertThat(result).isEqualTo(PageSupport.SUCCESS);
        assertThat(requestAttributes).containsEntry(RxSearchPatientController.ATTR_SEARCH_PERFORMED, Boolean.TRUE)
                .containsEntry(RxSearchPatientController.ATTR_SEARCH_SURNAME, "NoMatches");
        assertThat(results).isEmpty();
    }

    @Test
    void shouldThrow_whenDemographicReadPrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_demographic"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_demographic");
        rxPatientDataMock.verifyNoInteractions();
    }
}
