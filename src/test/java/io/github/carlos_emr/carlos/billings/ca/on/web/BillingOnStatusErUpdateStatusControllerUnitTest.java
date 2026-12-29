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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnErrorReportService;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BillingOnStatusErUpdateStatusController} — the AJAX
 * status-toggle endpoint that replaced
 * {@code billingONStatusERUpdateStatus.jsp}.
 *
 * <p>Covers the gate contract (null-session, missing-privilege, 405 on
 * non-POST), the {@code id}/{@code val} required-param contract, and the
 * plain-text {@code checked}/{@code uncheck} response body that legacy
 * callers parse.</p>
 *
 * @since 2026-04-26
 */
@DisplayName("BillingOnStatusErUpdateStatusController")
@Tag("unit")
@Tag("billing")
class BillingOnStatusErUpdateStatusControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    @Mock
    private BillingOnErrorReportService mockErrorReportService;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);

        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("POST");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);

        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    private BillingOnStatusErUpdateStatusController newAction() {
        return new BillingOnStatusErUpdateStatusController(
                mockSecurityInfoManager, mockErrorReportService);
    }

    @Test
    void shouldWriteChecked_whenValIsY() throws Exception {
        mockRequest.setParameter("id", "42");
        mockRequest.setParameter("val", "Y");
        // The action takes a `!updated` 404 branch when the service returns
        // false; without this stub Mockito's default-false hides the body
        // assertion behind a 404.
        when(mockErrorReportService.updateErrorReportStatus("42", "Y")).thenReturn(true);

        String result = newAction().execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).isEqualTo("checked");
        assertThat(mockResponse.getContentType()).contains("text/plain");
        verify(mockErrorReportService).updateErrorReportStatus("42", "Y");
    }

    @Test
    void shouldWriteUncheck_whenValIsNotY() throws Exception {
        mockRequest.setParameter("id", "42");
        mockRequest.setParameter("val", "N");
        when(mockErrorReportService.updateErrorReportStatus("42", "N")).thenReturn(true);

        String result = newAction().execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getContentAsString()).isEqualTo("uncheck");
        verify(mockErrorReportService).updateErrorReportStatus("42", "N");
    }

    @Test
    void shouldThrowSecurityException_whenSessionMissing() {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing session");

        verify(mockErrorReportService, never()).updateErrorReportStatus(any(), any());
    }

    @Test
    void shouldThrowSecurityException_whenLackingBillingWritePrivilege() {
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("w"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");

        verify(mockErrorReportService, never()).updateErrorReportStatus(any(), any());
    }

    @Test
    void shouldReturn405_whenNotPost() {
        mockRequest.setMethod("GET");

        String result = newAction().execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(mockResponse.getHeader("Allow")).isEqualTo("POST");
        verify(mockErrorReportService, never()).updateErrorReportStatus(any(), any());
    }

    @Test
    void shouldReturn400_whenIdMissing() {
        mockRequest.setParameter("val", "Y");

        String result = newAction().execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockErrorReportService, never()).updateErrorReportStatus(any(), any());
    }

    @Test
    void shouldReturn400_whenValMissing() {
        mockRequest.setParameter("id", "42");

        String result = newAction().execute();

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(mockResponse.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verify(mockErrorReportService, never()).updateErrorReportStatus(any(), any());
    }
}
