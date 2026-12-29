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
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.Icd9Dao;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.commn.model.Icd9;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.dxresearch.bean.dxResearchBeanHandler;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("DxResearchController")
@Tag("unit")
@Tag("dxresearch")
class DxResearchControllerTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private DxresearchDAO mockDxresearchDao;
    @Mock private Icd9Dao mockIcd9Dao;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private DxResearchController action;
    private java.lang.reflect.Field securityField;
    private Object originalSecurityInfoManager;

    @BeforeEach
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(DxresearchDAO.class, mockDxresearchDao);
        registerMock(Icd9Dao.class, mockIcd9Dao);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_dxresearch"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyString())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        when(mockDxresearchDao.findByDemographicNoResearchCodeAndCodingSystem(any(), anyString(), anyString()))
                .thenReturn(Collections.emptyList());
        when(mockIcd9Dao.findByCodingSystem(anyString())).thenReturn(null);
        when(mockIcd9Dao.findByCode(anyString())).thenReturn(null);

        action = new DxResearchController() {
            @Override
            public String getText(String key, String[] args) {
                return "code not found";
            }
        };
        securityField = DxResearchController.class.getDeclaredField("securityInfoManager");
        securityField.setAccessible(true);
        originalSecurityInfoManager = securityField.get(null);
        securityField.set(null, mockSecurityInfoManager);
        action.setSelectedCodingSystem("icd9");
        action.setDemographicNo("12345");
        action.setProviderNo("999998");
        action.setForward("");
        action.setXml_research1("NOT-A-REAL-CODE");
        action.setXml_research2("");
        action.setXml_research3("");
        action.setXml_research4("");
        action.setXml_research5("");
    }

    @AfterEach
    void tearDown() throws IllegalAccessException {
        if (securityField != null) {
            securityField.set(null, originalSecurityInfoManager);
        }
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    @DisplayName("should send 405 on GET")
    void shouldSend405_onGet() throws Exception {
        mockRequest.setMethod("GET");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    @DisplayName("should return failure and expose action errors when code validation fails")
    void shouldReturnFailureAndExposeActionErrors_whenCodeValidationFails() throws Exception {
        String result = action.execute();

        assertThat(result).isEqualTo("failure");
        assertThat(mockResponse.getRedirectedUrl()).isNull();
        Object actionErrors = mockRequest.getAttribute("actionErrors");
        assertThat(actionErrors).isInstanceOf(Collection.class);
        assertThat((Collection<?>) actionErrors).isNotEmpty();
    }

    /** The patient's Audit Information page selects log rows by patient number. */
    @Test
    @DisplayName("should log an added diagnosis with the patient's number")
    void shouldLogThePatient_whenADiagnosisIsAdded() throws Exception {
        action.setXml_research1("250");
        Icd9 diabetes = new Icd9();
        when(mockIcd9Dao.findByCode("250")).thenReturn(diabetes);
        doAnswer(saved -> {
            saved.<Dxresearch>getArgument(0).setDxresearchNo(501);
            return null;
        }).when(mockDxresearchDao).persist(any());

        action.execute();

        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.ADD, "DX", "501", mockRequest.getRemoteAddr(), "12345"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("should log a re-activated diagnosis with the patient's number")
    void shouldLogThePatient_whenADiagnosisIsReactivated() throws Exception {
        action.setXml_research1("250");
        Dxresearch resolved = new Dxresearch();
        resolved.setDxresearchNo(502);
        resolved.setStatus('C');
        when(mockDxresearchDao.findByDemographicNoResearchCodeAndCodingSystem(12345, "250", "icd9"))
                .thenReturn(List.of(resolved));

        action.execute();

        assertThat(resolved.getStatus()).isEqualTo('A');
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.UPDATE, "DX", "502", mockRequest.getRemoteAddr(), "12345"));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldReRenderTheFormsOwnPatient_whenAnotherWindowOpenedARegistryLast() throws Exception {
        // Another window's registry, under the names the page used to read from the session. The
        // failure page renders the hidden patient field the next submission writes to (#4673).
        mockRequest.getSession().setAttribute("demographicNo", "67890");
        mockRequest.getSession().setAttribute("allDiagnostics", "patient 67890's diagnoses");

        assertThat(action.execute()).isEqualTo("failure");

        assertThat(mockRequest.getAttribute("demographicNo")).isEqualTo("12345");
        assertThat(mockRequest.getAttribute("allDiagnostics")).isInstanceOf(dxResearchBeanHandler.class);
        assertThat(mockRequest.getAttribute("providerNo")).isEqualTo("999998");
        verify(mockDxresearchDao, never()).persist(any());
    }

    @Test
    void shouldNotPublishAPatient_whenTheFormsPatientIsNotANumber() throws Exception {
        action.setDemographicNo("12345<script>");

        assertThat(action.execute()).isEqualTo("none");
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verify(mockDxresearchDao, never()).persist(any());

        assertThat(mockRequest.getAttribute("demographicNo")).isNull();
        assertThat(mockRequest.getAttribute("allDiagnostics")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "2147483647", "0000012345"})
    void shouldKeepAuthorizedPatient_whenValidIdentifierUsesTenDigits(String patient) throws Exception {
        action.setDemographicNo(patient);
        String canonicalPatient = Integer.toString(Integer.parseInt(patient));

        assertThat(action.execute()).isEqualTo("failure");

        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_dxresearch", "w", canonicalPatient);
        verify(mockSecurityInfoManager).hasPrivilege(mockLoggedInInfo, "_demographic", "r", canonicalPatient);
        verify(mockDxresearchDao).findByDemographicNoResearchCodeAndCodingSystem(
                Integer.valueOf(canonicalPatient), "NOT-A-REAL-CODE", "icd9");
        assertThat(mockRequest.getAttribute("demographicNo")).isEqualTo(canonicalPatient);
        assertThat(mockRequest.getAttribute("allDiagnostics")).isInstanceOf(dxResearchBeanHandler.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "2147483648", "99999999999", "-1", "1.0"})
    void shouldRejectPatient_beforeRegistryAccessForInvalidIdentifier(String patient) throws Exception {
        action.setDemographicNo(patient);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(mockDxresearchDao, mockIcd9Dao);
        assertThat(mockRequest.getAttribute("demographicNo")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"_dxresearch", "_demographic"})
    void shouldDenyMutation_whenPatientPrivilegeIsMissing(String object) {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, object,
                "_dxresearch".equals(object) ? "w" : "r", "12345")).thenReturn(false);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDxresearchDao, mockIcd9Dao);
        assertThat(mockRequest.getAttribute("demographicNo")).isNull();
    }

    @Test
    void shouldDenyMutationWithSecurityRefusal_whenRegistryModuleWritePrivilegeIsMissing() {
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_dxresearch", "w", (String) null))
                .thenReturn(false);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDxresearchDao, mockIcd9Dao);
        assertThat(mockRequest.getAttribute("demographicNo")).isNull();
    }

    @Test
    void shouldDenyMutation_whenPatientRecordIsRestricted() {
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 12345)).thenReturn(false);

        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class);
        verifyNoInteractions(mockDxresearchDao, mockIcd9Dao);
        assertThat(mockRequest.getAttribute("demographicNo")).isNull();
    }
}
