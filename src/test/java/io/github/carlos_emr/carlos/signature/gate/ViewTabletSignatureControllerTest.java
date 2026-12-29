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
package io.github.carlos_emr.carlos.signature.gate;

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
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

@DisplayName("ViewTabletSignatureController Unit Tests")
@Tag("unit")
@Tag("gate")
class ViewTabletSignatureControllerTest extends CarlosUnitTestBase {

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private ViewTabletSignatureController action;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("GET");
        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_con"), eq("w"), isNull()))
                .thenReturn(true);
        when(mockLoggedInInfo.getLoggedInProviderNo()).thenReturn("999998");
        mockRequest.getSession();
        mockRequest.setParameter("demographicNo", "42");
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", "w", (String) null)).thenReturn(true);
        when(mockSecurityInfoManager.hasPrivilege(mockLoggedInInfo, "_eform", "w", "42")).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(mockLoggedInInfo, 42)).thenReturn(true);
        action = newController(ViewTabletSignatureController.class);
    }

    @AfterEach
    void tearDown() {
        mockRequest.getSession().invalidate();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    @Test
    void shouldReturnSuccess_whenAuthorized() throws Exception {
        assertThat(action.execute(mockRequest, mockResponse)).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("captureModule")).isEqualTo("E_FORM");
        assertThat(mockRequest.getAttribute("capturePatient")).isEqualTo("42");
    }

    @Test
    void shouldRefuseMismatchedPatient_whenPadAlreadyIssued() throws Exception {
        action.execute(mockRequest, mockResponse);
        mockRequest.setParameter("signatureRequestId", (String) mockRequest.getAttribute("signatureRequestId"));
        mockRequest.setParameter("demographicNo", "41");
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldThrow_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
        assertThatThrownBy(() -> DeclaredRights.check(action, "execute", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class);
    }

    @Test
    void shouldThrow_whenPrivilegeDenied() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_eform"), eq("w"), isNull()))
                .thenReturn(false);
        assertThatThrownBy(() -> action.execute(mockRequest, mockResponse)).isInstanceOf(SecurityException.class)
                .hasMessageContaining("capture unavailable");
    }

    @Test
    void shouldSend405_onPost() throws Exception {
        mockRequest.setMethod("POST");
        DeclaredMethods.refuse(action, "execute", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }
}
