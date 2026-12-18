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

import java.util.List;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.billings.ca.on.service.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFilesViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link OnMohFiles2Action}.
 *
 * @since 2026-12-18
 */
@DisplayName("OnMohFiles2Action Unit Tests")
@Tag("unit")
@Tag("billing")
class OnMohFiles2ActionUnitTest {

    @Test
    void shouldThrowSecurityException_whenAdminBillingWritePrivilegeDenied() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OnMohFileTransferService transfer = mock(OnMohFileTransferService.class);
        OnMohFilesViewModelAssembler assembler = mock(OnMohFilesViewModelAssembler.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(false);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohFiles2Action action = new OnMohFiles2Action(security, transfer, assembler);
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class)
                    .hasMessage("missing required sec object (_admin.billing)");
        }
        verify(transfer, never()).archiveFiles(any(), any(), any(), any());
    }

    @Test
    void shouldReturnHttp405WithAllowPost_whenGetCarriesArchiveOrUnzipIntent() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OnMohFileTransferService transfer = mock(OnMohFileTransferService.class);
        OnMohFilesViewModelAssembler assembler = mock(OnMohFilesViewModelAssembler.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);

        for (String paramName : new String[]{"mohFile", "unzipfile"}) {
            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
            MockHttpServletResponse response = new MockHttpServletResponse();
            request.setParameter("folder", "inbox");
            request.setParameter(paramName, "test.txt");

            try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
                 MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
                servletMock.when(ServletActionContext::getRequest).thenReturn(request);
                servletMock.when(ServletActionContext::getResponse).thenReturn(response);
                loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                        .thenReturn(loggedInInfo);

                OnMohFiles2Action action = new OnMohFiles2Action(security, transfer, assembler);
                assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
                assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
            }
        }
        verify(transfer, never()).archiveFiles(any(), any(), any(), any());
    }

    @Test
    void shouldDelegateToLocaleUtilsAndArchiveFiles_whenPostArchiveSubmitted() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OnMohFileTransferService transfer = mock(OnMohFileTransferService.class);
        OnMohFilesViewModelAssembler assembler = mock(OnMohFilesViewModelAssembler.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);

        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/billing/CA/ON/moveMOHFiles");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userrole", "admin");
        session.setAttribute("user", "999998");
        request.setSession(session);
        request.setParameter("folder", "inbox");
        request.setParameter("mohFile", new String[]{"fileA.txt", "  "});

        OnMohFilesViewModel expectedModel = new OnMohFilesViewModel(
                "INBOX", true, false, false, false, true, List.of(), List.of(), List.of(), "carlos", "");
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);
        when(assembler.assemble(eq(OnEdtFolder.INBOX), eq("inbox"), eq(false), eq(false),
                any(), eq(Locale.FRENCH), eq(session)))
                .thenReturn(expectedModel);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class);
             MockedStatic<LocaleUtils> localeMock = mockStatic(LocaleUtils.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);
            localeMock.when(() -> LocaleUtils.resolveBundleLocale(request)).thenReturn(Locale.FRENCH);

            OnMohFiles2Action action = new OnMohFiles2Action(security, transfer, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.SUCCESS);
            assertThat(request.getAttribute("mohModel")).isSameAs(expectedModel);
            assertThat(request.getAttribute("__roleName")).isEqualTo("admin,999998");
            verify(transfer).archiveFiles(OnEdtFolder.INBOX, List.of("fileA.txt"), Locale.FRENCH, session);
        }
    }

    @Test
    void shouldDelegateToDownloadService_whenGetHasDownloadParam() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        OnMohFileTransferService transfer = mock(OnMohFileTransferService.class);
        OnMohFilesViewModelAssembler assembler = mock(OnMohFilesViewModelAssembler.class);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/billing/CA/ON/moveMOHFiles");
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.setParameter("folder", "archive");
        request.setParameter("download", "P0001.txt");
        when(security.hasPrivilege(loggedInInfo, "_admin.billing", "w", null)).thenReturn(true);

        try (MockedStatic<ServletActionContext> servletMock = mockStatic(ServletActionContext.class);
             MockedStatic<LoggedInInfo> loginMock = mockStatic(LoggedInInfo.class)) {
            servletMock.when(ServletActionContext::getRequest).thenReturn(request);
            servletMock.when(ServletActionContext::getResponse).thenReturn(response);
            loginMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                    .thenReturn(loggedInInfo);

            OnMohFiles2Action action = new OnMohFiles2Action(security, transfer, assembler);
            assertThat(action.execute()).isEqualTo(ActionSupport.NONE);
            verify(transfer).streamDownload(loggedInInfo, "archive", "P0001.txt", response);
            verify(assembler, never()).assemble(any(), any(), anyBoolean(), anyBoolean(), any(), any(), any());
        }
    }
}
