/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.tickler.gate;

import java.nio.file.Files;
import java.nio.file.Path;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.TicklerManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests verifying patient-record lockout and parameter-validation enforcement in
 * {@link ViewTicklerEdit2Action} and defense-in-depth checks in {@code ticklerEdit.jsp}
 * (#6616, #6865).
 *
 * @since 2026-12-06
 */
@DisplayName("ViewTicklerEdit2Action patient lockout unit tests")
@Tag("unit")
@Tag("security")
@Tag("tickler")
class ViewTicklerEditPatientLockUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager security;
    private TicklerManager ticklers;
    private LoggedInInfo user;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<ServletActionContext> servlet;
    private MockedStatic<LoggedInInfo> sessions;

    @BeforeEach
    void setUpGate() {
        security = mock(SecurityInfoManager.class);
        ticklers = mock(TicklerManager.class);
        user = mock(LoggedInInfo.class);
        when(user.getLoggedInProviderNo()).thenReturn("999998");
        when(security.hasPrivilege(eq(user), eq("_tickler"), eq("w"), (String) isNull())).thenReturn(true);
        when(security.hasPrivilege(eq(user), eq("_tickler"), eq("w"), anyString())).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(eq(user), anyInt())).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        registerMock(TicklerManager.class, ticklers);

        request = new MockHttpServletRequest("GET", "/tickler/ViewTicklerEdit");
        response = new MockHttpServletResponse();
        servlet = mockStatic(ServletActionContext.class);
        servlet.when(ServletActionContext::getRequest).thenReturn(request);
        servlet.when(ServletActionContext::getResponse).thenReturn(response);
        sessions = mockStatic(LoggedInInfo.class);
        sessions.when(() -> LoggedInInfo.getLoggedInInfoFromSession(request)).thenReturn(user);
    }

    @AfterEach
    void closeStatics() {
        sessions.close();
        servlet.close();
    }

    private String execute() throws Exception {
        return new ViewTicklerEdit2Action(security, ticklers).execute();
    }

    @Test
    @DisplayName("should forward and set authorized tickler attribute when target patient is unlocked")
    void shouldForwardWithAuthorizedTickler_whenPatientIsUnlocked() throws Exception {
        request.setParameter("tickler_no", "42");
        when(ticklers.getTicklerDemographicNo(user, 42)).thenReturn(1001);

        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute(ViewTicklerEdit2Action.AUTHORIZED_TICKLER_ATTRIBUTE)).isEqualTo(42);
        verify(security).hasPrivilege(user, "_tickler", "w", "1001");
        verify(security).isAllowedAccessToPatientRecord(user, 1001);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    @DisplayName("should refuse edit view with SecurityException when target patient record is locked")
    void shouldRefuseTicklerEdit_whenPatientRecordIsLocked(String method) {
        request.setMethod(method);
        request.setParameter("tickler_no", "42");
        when(ticklers.getTicklerDemographicNo(user, 42)).thenReturn(1001);
        when(security.isAllowedAccessToPatientRecord(user, 1001)).thenReturn(false);

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("Patient record access denied");
        assertThat(request.getAttribute(ViewTicklerEdit2Action.AUTHORIZED_TICKLER_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should refuse edit view when patient-scoped _tickler w privilege is denied")
    void shouldRefuseTicklerEdit_whenPatientScopedWriteDenied() {
        request.setParameter("tickler_no", "42");
        when(ticklers.getTicklerDemographicNo(user, 42)).thenReturn(1001);
        when(security.hasPrivilege(user, "_tickler", "w", "1001")).thenReturn(false);

        assertThatThrownBy(this::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_tickler)");
        assertThat(request.getAttribute(ViewTicklerEdit2Action.AUTHORIZED_TICKLER_ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should forward without patient lookup when tickler_no is absent")
    void shouldForwardWithoutLookup_whenTicklerNoIsAbsent() throws Exception {
        assertThat(execute()).isEqualTo(ActionSupport.SUCCESS);
        assertThat(request.getAttribute(ViewTicklerEdit2Action.AUTHORIZED_TICKLER_ATTRIBUTE)).isNull();
        verifyNoInteractions(ticklers);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "abc", "42.5", "2147483648"})
    @DisplayName("should return HTTP 400 without querying ticklers when tickler_no is malformed")
    void shouldReturnBadRequest_whenTicklerNoIsMalformed(String badTicklerNo) throws Exception {
        request.setParameter("tickler_no", badTicklerNo);

        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(ticklers);
    }

    @Test
    @DisplayName("should return HTTP 400 when repeated tickler_no values conflict")
    void shouldReturnBadRequest_whenRepeatedTicklerNosConflict() throws Exception {
        request.setParameter("tickler_no", "42", "43");

        assertThat(execute()).isEqualTo(ActionSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(400);
        verifyNoInteractions(ticklers);
    }

    @Test
    @DisplayName("should enforce PatientRecordAccess in ticklerEdit.jsp before loading demographic details")
    void shouldEnforcePatientRecordAccess_inTicklerEditJspBeforeDemographicLoad() throws Exception {
        String jsp = Files.readString(Path.of(System.getProperty("user.dir"),
                "src/main/webapp/WEB-INF/jsp/tickler/ticklerEdit.jsp"));
        int guardIndex = jsp.indexOf("PatientRecordAccess.require(securityInfoManager, loggedInInfo");
        int demographicLoadIndex = jsp.indexOf("demographicManager.getDemographicWithExt(loggedInInfo, t.getDemographicNo())");

        assertThat(guardIndex).isPositive();
        assertThat(demographicLoadIndex).isGreaterThan(guardIndex);
    }
}
