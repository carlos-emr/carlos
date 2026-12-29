/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.appointment.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.*;
import org.mockito.*;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ViewAppointmentSelfPostController Unit Tests")
@Tag("unit")
@Tag("gate")
class ViewAppointmentSelfPostControllerTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mocks;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private ViewAppointmentSelfPostController action;

    @BeforeEach
    void setUp() {
        mocks = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("w"), isNull()))
                .thenReturn(true);
        action = newController(ViewAppointmentSelfPostController.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mocks != null) mocks.close();
    }

    @Test
    void shouldReturnSuccess_onPostWithWritePriv() throws Exception {
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldReturnSuccess_onGetWithWritePriv() throws Exception {
        mockRequest.setMethod("GET");
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldThrow_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_appointment w");
    }

    @Test
    void shouldThrow_whenWritePrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_appointment"), eq("w"), isNull()))
                .thenReturn(false);
        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class)
                .hasMessageContaining("_appointment w");
    }

    @Test
    void shouldSend405_onDelete() throws Exception {
        mockRequest.setMethod("DELETE");
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("GET, HEAD, POST");
    }

    @Test
    void shouldSend405_onGetWhenTargetingAppointmentAddRecordPrint() throws Exception {
        mockRequest.setMethod("GET");
        mockRequest.setRequestURI("/carlos/appointment/appointmentaddrecordprint");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldReturnSuccess_onPostToAppointmentAddRecordPrint() throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setRequestURI("/carlos/appointment/appointmentaddrecordprint");
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldSend405_onGetWhenGroupapptParamPresent() throws Exception {
        mockRequest.setMethod("GET");
        mockRequest.setRequestURI("/carlos/appointment/appointmentgrouprecords");
        mockRequest.setParameter("groupappt", "Add Group Appointment");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    void shouldReturnSuccess_onPostWithGroupapptParam() throws Exception {
        mockRequest.setMethod("POST");
        mockRequest.setRequestURI("/carlos/appointment/appointmentgrouprecords");
        mockRequest.setParameter("groupappt", "Add Group Appointment");
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldReturnSuccess_onGetWithoutMutationIntent() throws Exception {
        // GET to appointmentgrouprecords without groupappt is a legitimate form-render.
        mockRequest.setMethod("GET");
        mockRequest.setRequestURI("/carlos/appointment/appointmentgrouprecords");
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    @DisplayName("should send 405 on GET to appointmentaddrecordprint with ;jsessionid= suffix (both servletPath and raw URI fallback)")
    void shouldSend405_onGetWithJsessionIdSuffixOnAppointmentAddRecordPrint() throws Exception {
        // Real Tomcat: servletPath is decoded without ;jsessionid=, while raw requestURI retains ;jsessionid=
        mockRequest.setMethod("GET");
        mockRequest.setContextPath("/carlos");
        mockRequest.setRequestURI("/carlos/appointment/appointmentaddrecordprint;jsessionid=0123456789ABCDEF");
        mockRequest.setServletPath("/appointment/appointmentaddrecordprint");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");

        // Fallback when only requestURI is populated (e.g. non-standard container or mock)
        MockHttpServletRequest fallbackRequest = new MockHttpServletRequest("GET",
                "/carlos/appointment/appointmentaddrecordprint;jsessionid=0123456789ABCDEF");
        fallbackRequest.setContextPath("/carlos");
        MockHttpServletResponse fallbackResponse = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(fallbackRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(fallbackResponse);

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(fallbackResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(fallbackResponse.getHeader("Allow")).isEqualTo("POST");
    }

    @Test
    @DisplayName("should send 405 on HEAD with ;jsessionid= or trailing slash on root deployment")
    void shouldSend405_onHeadWithJsessionIdOrTrailingSlash() throws Exception {
        mockRequest.setMethod("HEAD");
        mockRequest.setContextPath("");
        mockRequest.setRequestURI("/appointment/appointmentaddrecordprint/;jsessionid=ABCDEF");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    @DisplayName("should normalize canonicalRoutePath by stripping ;jsessionid= and trailing slashes")
    void shouldStripPathParametersAndTrailingSlashes_inCanonicalRoutePath() {
        MockHttpServletRequest rewritten = new MockHttpServletRequest("POST",
                "/carlos/appointment/appointmentgrouprecords;jsessionid=ABCDEF");
        rewritten.setContextPath("/carlos");
        assertThat(ViewAppointmentSelfPostController.canonicalRoutePath(rewritten))
                .isEqualTo("/appointment/appointmentgrouprecords");
    }
}
