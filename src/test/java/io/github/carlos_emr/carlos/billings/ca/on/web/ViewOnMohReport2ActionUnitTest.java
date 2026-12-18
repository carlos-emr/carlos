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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohReportLoadResult;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohReportViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link ViewOnMohReport2Action}.
 *
 * @since 2026-12-18
 */
@DisplayName("ViewOnMohReport2Action Unit Tests")
@Tag("unit")
@Tag("billing")
class ViewOnMohReport2ActionUnitTest {

    @Test
    void shouldThrowSecurityException_whenAdminBillingWritePrivilegeDenied() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OnMohReportViewModelAssembler assembler = mock(OnMohReportViewModelAssembler.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(false);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            ViewOnMohReport2Action action = new ViewOnMohReport2Action(security, assembler);
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
        verify(assembler, never()).assemble(any(), any());
    }

    @Test
    void shouldPreferRequestAttributeFilenameOverParameter_whenChainedFromUploadAction() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OnMohReportViewModelAssembler assembler = mock(OnMohReportViewModelAssembler.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/billingLreport");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setAttribute("filename", "L1OU9999.XML");
        request.setParameter("filename", "L1ES0001.XML");
        request.setParameter("folder", "archive");

        OnMohReportViewModel model = new OnMohReportViewModel("L1OU9999.XML", "OU", "<REPORT/>");
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        when(assembler.assemble("L1OU9999.XML", "archive")).thenReturn(OnMohReportLoadResult.of(model, null));

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            ViewOnMohReport2Action action = new ViewOnMohReport2Action(security, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute("lreportModel")).isSameAs(model);
            assertThat(request.getAttribute("readError")).isNull();
        }
    }

    @Test
    void shouldSendHttp400AndReturnNoneWithoutModel_whenAssemblerRejectsInput() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OnMohReportViewModelAssembler assembler = mock(OnMohReportViewModelAssembler.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/billingLreport");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setParameter("filename", "../evil.xml");
        request.setParameter("folder", "outbox");

        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        when(assembler.assemble("../evil.xml", "outbox")).thenReturn(OnMohReportLoadResult.invalid());

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            ViewOnMohReport2Action action = new ViewOnMohReport2Action(security, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(request.getAttribute("lreportModel")).isNull();
            assertThat(request.getAttribute("readError")).isNull();
        }
    }
}
