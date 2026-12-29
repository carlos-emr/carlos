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
package io.github.carlos_emr.carlos.share.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ViewShareCalendarPopupController Unit Tests")
@Tag("unit")
@Tag("gate")
class ViewShareCalendarPopupControllerTest extends CarlosUnitTestBase {

    private static final String ALLOWED_OBJECTS =
            "_appointment,_report,_admin.reporting,_billing,_admin.billing,_admin";

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private ViewShareCalendarPopupController action;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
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
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), eq("r"), isNull()))
                .thenReturn(false);
        action = newController(ViewShareCalendarPopupController.class);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
    }

    @Test
    void shouldReturnSuccess_whenPrivilegeGranted() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldReturnSuccess_onHead_whenPrivilegeGranted() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("HEAD");

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldThrow_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class)
                .hasMessageContaining("share/CalendarPopup");
    }

    @Test
    void shouldThrow_whenPrivilegeMissing() {
        assertThatThrownBy(() -> action.execute()).isInstanceOf(SecurityException.class)
                .hasMessageContaining("share/CalendarPopup");
    }

    @Test
    void shouldSend405_onPost() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("POST");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    void shouldAcceptValidFormDateBoxTarget_whenGrammarMatches() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "/carlos/billing/CA/BC/ViewBillingSim");
        mockRequest.setParameter("param", "&formdatebox=document.forms[0].xml_vdate.value");

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(mockRequest.getAttribute("calendarFormDateBoxTarget"))
                .isEqualTo(new ViewShareCalendarPopupController.FormDateBoxTarget(0, "xml_vdate"));
    }

    @Test
    void shouldReturn400_whenFormDateBoxContainsJavaScriptInjection() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("param", "&formdatebox=alert(document.domain);//");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldReturn400_whenUrlFromIsJavascriptOrExternalUrl() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "javascript:alert(1)//");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);

        mockResponse = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);
        mockRequest.setParameter("urlfrom", "https://evil.example/phish");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldReturn400_whenQueryTailContainsInjectionCharacters() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "/carlos/provider/providercontrol");
        mockRequest.setParameter("param", "&view=0\";alert(1);//");

        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldAcceptValidRelativeUrlFromAndQueryTail_whenSafe() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "/carlos/provider/providercontrol");
        mockRequest.setParameter("param", "&view=0&displaymode=day&dboperation=searchappointmentday");

        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldHandleNullAndEmptyHelperInputs_whenValidatingCalendarParams() throws Exception {
        assertThat(ViewShareCalendarPopupController.parseFormDateBoxTarget(null)).isEmpty();
        assertThat(ViewShareCalendarPopupController.parseFormDateBoxTarget("&view=0")).isEmpty();
        assertThat(ViewShareCalendarPopupController.isValidUrlFrom(null)).isTrue();
        assertThat(ViewShareCalendarPopupController.isValidUrlFrom("")).isTrue();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail(null)).isTrue();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("")).isTrue();

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "");
        mockRequest.setParameter("param", "");
        assertThat(action.execute()).isEqualTo(PageSupport.SUCCESS);
    }

    @Test
    void shouldRejectReservedPropertyNames_inFormDateBoxTarget() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        for (String reserved : new String[]{"__proto__", "constructor", "prototype", "item", "namedItem"}) {
            assertThat(ViewShareCalendarPopupController.parseFormDateBoxTarget(
                    "&formdatebox=document.forms[0]." + reserved + ".value")).isEmpty();
        }
        mockRequest.setParameter("param", "&formdatebox=document.forms[0].__proto__.value");
        assertThat(action.execute()).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
    }

    @Test
    void shouldValidateQueryTailEdgeCases_inLinearTime() {
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("view=0")).isFalse();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&novalue")).isFalse();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&=val")).isFalse();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&bad key=1")).isFalse();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&k=bad\"val")).isFalse();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&a=1&")).isFalse();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&a&b=1")).isFalse();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&k=")).isTrue();
        assertThat(ViewShareCalendarPopupController.isValidQueryTail("&a=1&b=2%203")).isTrue();
    }
}
