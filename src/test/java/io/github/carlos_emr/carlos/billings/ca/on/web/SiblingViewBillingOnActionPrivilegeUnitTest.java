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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Privilege-parity tests for the five sibling Ontario billing view actions
 * whose access privilege flipped from {@code _team_billing_only} to
 * {@code _billing} (and which gained a {@code loggedInInfo == null} guard)
 * during the *2Action migration. Without these tests, a regression flipping the privilege
 * string back — or removing the null guard — would not fail any existing
 * test.
 *
 * <p>Parameterised across the five actions; each test asserts:
 * <ul>
 *   <li>null session → explicit missing-session rejection before privilege checks</li>
 *   <li>missing {@code _billing r} → {@code SecurityException}</li>
 *   <li>authorised → {@code SUCCESS}</li>
 * </ul>
 *
 * @since 2026-04-25
 */
@DisplayName("Sibling ON billing view-action privilege parity")
@Tag("unit")
@Tag("billing")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)  // Allows non-static @MethodSource that closes over @Mock fields
class SiblingViewBillingOnActionPrivilegeUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager mockSecurityInfoManager;

    @Mock
    private LoggedInInfo mockLoggedInInfo;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        mockRequest = new MockHttpServletRequest();
        mockResponse = new MockHttpServletResponse();
        mockRequest.setMethod("GET");

        registerMock(SecurityInfoManager.class, mockSecurityInfoManager);
        registerMock(io.github.carlos_emr.carlos.billings.ca.on.service.BillingReviewLoader.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.service.BillingReviewLoader.class));
        registerMock(io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnLookupService.class));
        registerMock(io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnRaService.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnRaService.class));
        registerMock(io.github.carlos_emr.carlos.billings.ca.on.service.OhipClaimFileService.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.service.OhipClaimFileService.class));
        registerMock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.ReportProviderDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ReportProviderDao.class));
        registerMock(io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billing.CA.dao.BillActivityDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.SiteDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.SiteDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProviderDataDao.class));
        registerMock(io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao.class,
                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.commn.dao.ProviderBillCenterDao.class));

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    Stream<org.junit.jupiter.params.provider.Arguments> actions() {
        return Stream.of(
                org.junit.jupiter.params.provider.Arguments.of(
                        "ViewBillingOnMriController",
                        (Callable<String>) () -> new ViewBillingOnMriController(mockSecurityInfoManager,
                                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnMriViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ViewBillingOnNewReportController",
                        (Callable<String>) () -> new ViewBillingOnNewReportController(mockSecurityInfoManager,
                                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnNewReportViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ViewBillingOnThirdPartyPaymentsController",
                        (Callable<String>) () -> new ViewBillingOnThirdPartyPaymentsController(mockSecurityInfoManager).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ViewBillingOhipSimulationController",
                        (Callable<String>) () -> new ViewBillingOhipSimulationController(mockSecurityInfoManager,
                                org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ViewOnGenRaController",
                        (Callable<String>) () -> {
                            return new ViewOnGenRaController(mockSecurityInfoManager,
                                    org.mockito.Mockito.mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler.class)).execute();
                        }));
    }

    @ParameterizedTest(name = "{0} — sessionless throws SecurityException")
    @MethodSource("actions")
    void shouldThrowSecurityException_whenSessionMissing(String name, Callable<String> exec) throws Exception {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);

        if ("ViewBillingOnMriController".equals(name)) {
            assertThat(exec.call()).isEqualTo(PageSupport.NONE);
            assertThat(mockResponse.getRedirectedUrl()).isEqualTo("/logoutPage");
            return;
        }

        assertThatThrownBy(exec::call)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("missing session");
    }

    @ParameterizedTest(name = "{0} — lacking _billing r throws SecurityException")
    @MethodSource("actions")
    void shouldThrowSecurityException_whenLackingBillingReadPrivilege(String name, Callable<String> exec) {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull()))
                .thenReturn(false);

        assertThatThrownBy(exec::call)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("_billing");
    }

    @ParameterizedTest(name = "{0} — authorised returns SUCCESS")
    @MethodSource("actions")
    void shouldReturnSuccess_whenAuthorisedWithBillingReadPrivilege(String name, Callable<String> exec) throws Exception {
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mockLoggedInInfo);
        when(mockSecurityInfoManager.hasPrivilege(any(LoggedInInfo.class), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);

        assertThat(exec.call()).isEqualTo(PageSupport.SUCCESS);
    }
}
