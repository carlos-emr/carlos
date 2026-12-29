/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRoutes;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@Tag("unit")
class DaySheetAcknowledgementAuthorizationUnitTest extends CarlosUnitTestBase {
    private SecurityInfoManager security;
    private LoggedInInfo actor;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servlet;
    @BeforeEach void prepare() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        actor = mock(LoggedInInfo.class);
        request = new MockHttpServletRequest("POST", "/report/ViewReportdaysheet");
        response = new MockHttpServletResponse();
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        when(security.hasPrivilege(actor, "_report", "r", null)).thenReturn(true);
        request.setParameter("acknowledge", "true");
        servlet = mockStatic(CurrentRequest.class);
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
    }
    @AfterEach void closeServlet() { servlet.close(); }
    /** What answers the address of the day sheet, built as the application builds it. */
    private static Object mappedAction() {
        return PageRoutes.of("/report/ViewReportdaysheet").newController();
    }
    @ParameterizedTest @NullAndEmptySource @ValueSource(strings={"new"})
    void shouldRefuseAcknowledgement_whenReportReaderCannotWriteAppointments(String mode) throws Exception {
        if (mode != null) request.setParameter("dsmode", mode);
        var action = mappedAction();
        assertThrows(SecurityException.class, () -> PageRoutes.of("/report/ViewReportdaysheet").call(action));
    }
    @ParameterizedTest @ValueSource(strings={"GET", "HEAD"})
    void shouldAllowReadOnlyPreview_withoutAppointmentWrite(String method) throws Exception {
        request.setMethod(method);
        assertEquals("success", PageRoutes.of("/report/ViewReportdaysheet").call(mappedAction()));
        verify(security, never()).hasPrivilege(actor, "_appointment", SecurityInfoManager.WRITE, null);
    }
    @Test void shouldAllowAcknowledgement_whenAppointmentWriteIsGranted() throws Exception {
        when(security.hasPrivilege(actor, "_appointment", SecurityInfoManager.WRITE, null)).thenReturn(true);
        assertEquals("success", PageRoutes.of("/report/ViewReportdaysheet").call(mappedAction()));
        verify(security).hasPrivilege(actor, "_appointment", SecurityInfoManager.WRITE, null);
    }
    @Test void shouldAllowAllModePost_withoutAppointmentWrite() throws Exception {
        request.setParameter("dsmode", "all");
        assertEquals("success", PageRoutes.of("/report/ViewReportdaysheet").call(mappedAction()));
        verify(security, never()).hasPrivilege(actor, "_appointment", SecurityInfoManager.WRITE, null);
    }
    @ParameterizedTest @NullAndEmptySource @ValueSource(strings={"false"})
    void shouldAllowAFilterPost_withoutAcknowledgement(String acknowledge) throws Exception {
        request.removeParameter("acknowledge");
        if (acknowledge != null) request.setParameter("acknowledge", acknowledge);
        assertEquals("success", PageRoutes.of("/report/ViewReportdaysheet").call(mappedAction()));
        verify(security, never()).hasPrivilege(actor, "_appointment", SecurityInfoManager.WRITE, null);
    }
    @Test void shouldKeepTheReportReadRequirement_whenAppointmentWriteIsGranted() throws Exception {
        when(security.hasPrivilege(actor, "_appointment", SecurityInfoManager.WRITE, null)).thenReturn(true);
        when(security.hasPrivilege(actor, "_report", "r", null)).thenReturn(false);
        var action = mappedAction();assertThrows(SecurityException.class, () -> PageRoutes.of("/report/ViewReportdaysheet").call(action));
    }
    @Test void shouldRefuseRequest_whenAnonymous() throws Exception {
        request.getSession().invalidate();
        var action = mappedAction();assertThrows(SecurityException.class, () -> PageRoutes.of("/report/ViewReportdaysheet").call(action));
    }
    @ParameterizedTest @ValueSource(strings={"PUT", "DELETE"})
    void shouldKeepMethodRefusal_beforeAnyPrivilegeCheck(String method) throws Exception {
        request.setMethod(method);
        assertEquals("none", PageRoutes.of("/report/ViewReportdaysheet").call(mappedAction()));assertEquals(405, response.getStatus());
        assertEquals("GET, HEAD, POST", response.getHeader("Allow"));
        verifyNoInteractions(security);
    }
}
