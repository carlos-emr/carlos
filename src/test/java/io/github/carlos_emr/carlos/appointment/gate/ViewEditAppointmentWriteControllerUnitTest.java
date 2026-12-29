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
package io.github.carlos_emr.carlos.appointment.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Tests for the {@code appointment/editappointment} gate.
 *
 * <p>editappointment.jsp parses {@code appointment_no} and looks the record up unguarded, so a
 * request with no id, a non-numeric one, or one matching no row answered HTTP 500 out of the
 * compiled JSP (#3729). The gate now answers those three cases itself, and must still forward
 * the request the day sheet actually makes.
 */
@DisplayName("ViewEditAppointmentWriteController Unit Tests")
@Tag("unit")
@Tag("gate")
class ViewEditAppointmentWriteControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    @Mock private OscarAppointmentDao mockAppointmentDao;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private ViewEditAppointmentWriteController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("GET");
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(OscarAppointmentDao.class, mockAppointmentDao);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("w"), isNull()))
                .thenReturn(true);
        action = newController(ViewEditAppointmentWriteController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldRefuseEditWhenStoredPatientIsLocked() throws Exception {
        mockRequest.setParameter("appointment_no", "11");
        Appointment stored = new Appointment();
        stored.setDemographicNo(42);
        when(mockAppointmentDao.find(11)).thenReturn(stored);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_appointment", "w", "42")).thenReturn(true);
        org.junit.jupiter.api.Assertions.assertEquals("none", action.execute());
        org.junit.jupiter.api.Assertions.assertEquals(403, mockResponse.getStatus());
    }

    @Test
    @DisplayName("should forward when appointment_no resolves to a real appointment")
    void shouldForwardToEditForm_whenAppointmentExists() throws Exception {
        mockRequest.setParameter("appointment_no", "11");
        when(mockAppointmentDao.find(11)).thenReturn(new Appointment());

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockResponse.getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("should answer 400 when appointment_no is absent")
    void shouldAnswerBadRequest_whenAppointmentNoAbsent() throws Exception {
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockAppointmentDao);
    }

    @Test
    @DisplayName("should answer 400 when appointment_no is not a number")
    void shouldAnswerBadRequest_whenAppointmentNoNonNumeric() throws Exception {
        mockRequest.setParameter("appointment_no", "abc");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockAppointmentDao);
    }

    /**
     * editappointment.jsp re-parses the raw request parameter, so the gate must not accept a
     * shape the JSP cannot. Trimming here made " 11 " resolve in the gate and throw in the JSP,
     * which left it with a null appointment and answered 500 — the failure the gate exists to
     * prevent. Reproduced against a running instance before the fix.
     */
    @Test
    @DisplayName("should answer 400 when appointment_no is padded with whitespace")
    void shouldAnswerBadRequest_whenAppointmentNoWhitespacePadded() throws Exception {
        mockRequest.setParameter("appointment_no", " 11 ");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockAppointmentDao);
    }

    @Test
    @DisplayName("should answer 400 when appointment_no is not positive")
    void shouldAnswerBadRequest_whenAppointmentNoNotPositive() throws Exception {
        mockRequest.setParameter("appointment_no", "0");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(400);
        verifyNoInteractions(mockAppointmentDao);
    }

    @Test
    @DisplayName("should answer 404 when appointment_no matches no appointment")
    void shouldAnswerNotFound_whenAppointmentMissing() throws Exception {
        mockRequest.setParameter("appointment_no", "999999");
        when(mockAppointmentDao.find(999999)).thenReturn(null);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(404);
    }

    /**
     * The identifier is PHI-correlating, so it must not be echoed into a browser-visible
     * error message.
     */
    @Test
    @DisplayName("should not echo the appointment identifier in the error message")
    void shouldNotEchoIdentifier_inErrorMessage() throws Exception {
        mockRequest.setParameter("appointment_no", "999999");
        when(mockAppointmentDao.find(999999)).thenReturn(null);

        action.execute();

        assertThat(mockResponse.getErrorMessage()).doesNotContain("999999");
    }

    @Test
    @DisplayName("should reject before validating when _appointment write is denied")
    void shouldRejectRequest_whenAppointmentWriteDenied() {
        mockRequest.setParameter("appointment_no", "11");
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> action.execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_appointment");

        verifyNoInteractions(mockAppointmentDao);
    }
}
