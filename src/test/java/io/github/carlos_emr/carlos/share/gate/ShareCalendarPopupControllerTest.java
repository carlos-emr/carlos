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

import io.github.carlos_emr.carlos.app.mvc.DeclaredMethods;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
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
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@DisplayName("ShareCalendarPopupController Unit Tests")
@Tag("unit")
@Tag("gate")
class ShareCalendarPopupControllerTest extends CarlosUnitTestBase {

    private static final String ALLOWED_OBJECTS =
            "_appointment,_report,_admin.reporting,_billing,_admin.billing,_admin";

    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    @Mock private SecurityInfoManager mockSecurityInfoManager;
    @Mock private LoggedInInfo mockLoggedInInfo;
    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private ShareCalendarPopupController action;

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
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), anyString(), eq("r"), isNull()))
                .thenReturn(false);
        action = newController(ShareCalendarPopupController.class);
    }

    private String show() throws Exception {
        return PageRequests.call(action, "show", mockRequest, mockResponse);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
    }

    @Test
    void shouldReturnSuccess_whenPrivilegeGranted() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);

        assertThat(show()).isEqualTo("share/CalendarPopup");
    }

    @Test
    void shouldReturnSuccess_onHead_whenPrivilegeGranted() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("HEAD");

        assertThat(show()).isEqualTo("share/CalendarPopup");
    }

    @Test
    void shouldThrow_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> DeclaredRights.check(action, "show", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
    }

    @Test
    void shouldThrow_whenPrivilegeMissing() {
        assertThatThrownBy(() -> DeclaredRights.check(action, "show", mockSecurityInfoManager, mockRequest)).isInstanceOf(SecurityException.class)
                .hasMessage("missing required sec object (_appointment)");
    }

    @Test
    void shouldSend405_onPost() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setMethod("POST");

        DeclaredMethods.refuse(action, "show", mockRequest, mockResponse);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
    }

    @Test
    void shouldAcceptValidFormDateBoxTarget_whenGrammarMatches() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "/carlos/billing/CA/BC/SimulateTeleplanFile");
        mockRequest.setParameter("param", "&formdatebox=document.forms[0].xml_vdate.value");

        assertThat(show()).isEqualTo("share/CalendarPopup");
        assertThat(mockRequest.getAttribute("calendarFormDateBoxTarget"))
                .isEqualTo(new CalendarPopupParameters.FormDateBoxTarget(0, "xml_vdate"));
    }

    @Test
    void shouldReturn400_whenFormDateBoxContainsJavaScriptInjection() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("param", "&formdatebox=alert(document.domain);//");

        assertThatThrownBy(this::show).isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("400");
    }

    @Test
    void shouldReturn400_whenUrlFromIsJavascriptOrExternalUrl() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "javascript:alert(1)//");

        assertThatThrownBy(this::show).isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("400");

        mockRequest.setParameter("urlfrom", "https://evil.example/phish");

        assertThatThrownBy(this::show).isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("400");
    }

    @Test
    void shouldReturn400_whenQueryTailContainsInjectionCharacters() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "/carlos/provider/providercontrol");
        mockRequest.setParameter("param", "&view=0\";alert(1);//");

        assertThatThrownBy(this::show).isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("400");
    }

    @Test
    void shouldAcceptValidRelativeUrlFromAndQueryTail_whenSafe() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "/carlos/provider/providercontrol");
        mockRequest.setParameter("param", "&view=0&displaymode=day&dboperation=searchappointmentday");

        assertThat(show()).isEqualTo("share/CalendarPopup");
    }

    @Test
    void shouldHandleNullAndEmptyHelperInputs_whenValidatingCalendarParams() throws Exception {
        assertThat(CalendarPopupParameters.parseFormDateBoxTarget(null)).isEmpty();
        assertThat(CalendarPopupParameters.parseFormDateBoxTarget("&view=0")).isEmpty();
        assertThat(CalendarPopupParameters.isValidUrlFrom(null)).isTrue();
        assertThat(CalendarPopupParameters.isValidUrlFrom("")).isTrue();
        assertThat(CalendarPopupParameters.isValidQueryTail(null)).isTrue();
        assertThat(CalendarPopupParameters.isValidQueryTail("")).isTrue();

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("urlfrom", "");
        mockRequest.setParameter("param", "");
        assertThat(show()).isEqualTo("share/CalendarPopup");
    }

    @Test
    void shouldRejectReservedPropertyNames_inFormDateBoxTarget() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        for (String reserved : new String[]{"__proto__", "constructor", "prototype", "item", "namedItem"}) {
            assertThat(CalendarPopupParameters.parseFormDateBoxTarget(
                    "&formdatebox=document.forms[0]." + reserved + ".value")).isEmpty();
        }
        mockRequest.setParameter("param", "&formdatebox=document.forms[0].__proto__.value");
        assertThatThrownBy(this::show).isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("400");
    }

    @Test
    void shouldValidateQueryTailEdgeCases_inLinearTime() {
        assertThat(CalendarPopupParameters.isValidQueryTail("view=0")).isFalse();
        assertThat(CalendarPopupParameters.isValidQueryTail("&novalue")).isFalse();
        assertThat(CalendarPopupParameters.isValidQueryTail("&=val")).isFalse();
        assertThat(CalendarPopupParameters.isValidQueryTail("&bad key=1")).isFalse();
        assertThat(CalendarPopupParameters.isValidQueryTail("&k=bad\"val")).isFalse();
        assertThat(CalendarPopupParameters.isValidQueryTail("&a=1&")).isFalse();
        assertThat(CalendarPopupParameters.isValidQueryTail("&a&b=1")).isFalse();
        assertThat(CalendarPopupParameters.isValidQueryTail("&k=")).isTrue();
        assertThat(CalendarPopupParameters.isValidQueryTail("&a=1&b=2%203")).isTrue();
    }

    @Test
    void shouldAssembleViewModel_withDeltaRolloverAndMobileFlag() throws Exception {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.getSession(true).setAttribute("mobileOptimized", Boolean.TRUE);
        mockRequest.setParameter("urlfrom", "/carlos/provider/providercontrol");
        mockRequest.setParameter("param", "&view=0");
        mockRequest.setParameter("year", "2026");
        mockRequest.setParameter("month", "12");
        mockRequest.setParameter("delta", "1");

        assertThat(show()).isEqualTo("share/CalendarPopup");
        ShareCalendarPopupViewModel page = (ShareCalendarPopupViewModel) mockRequest.getAttribute("page");
        assertThat(page.year()).isEqualTo(2027);
        assertThat(page.month()).isEqualTo(1);
        assertThat(page.mobileOptimized()).isTrue();
        assertThat(page.urlFrom()).isEqualTo("/carlos/provider/providercontrol");
        assertThat(page.param()).isEqualTo("&view=0");
        assertThat(page.months()).hasSize(12);
        assertThat(page.weeks()).isNotEmpty();
    }

    @Test
    void shouldReturn400_whenYearMonthOrDeltaIsNotNumeric() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq(ALLOWED_OBJECTS), eq("r"), isNull()))
                .thenReturn(true);
        mockRequest.setParameter("year", "FAKE");

        assertThatThrownBy(this::show).isInstanceOf(ResponseStatusException.class).hasMessageStartingWith("400");
    }
}
