/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportControlViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportFragmentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSettlementService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/** Unit coverage for session guards on Ontario billing report actions. */
@DisplayName("ON report/action session guards")
@Tag("unit")
@Tag("billing")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ReportActionSessionGuardUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private AutoCloseable mockitoCloseable;

    @Mock
    private SecurityInfoManager securityInfoManager;

    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
        if (mockitoCloseable != null) mockitoCloseable.close();
    }

    Stream<Arguments> guardedActions() {
        return Stream.of(
                Arguments.of("ViewGenReportController",
                        (Callable<String>) () -> new ViewGenReportController(
                                securityInfoManager,
                                mock(OhipReportGenerationService.class)).execute()),
                Arguments.of("ViewGenGroupReportController",
                        (Callable<String>) () -> new ViewGenGroupReportController(
                                securityInfoManager,
                                mock(OhipReportGenerationService.class)).execute()),
                Arguments.of("ViewOnReportGenerationController",
                        (Callable<String>) () -> new ViewOnReportGenerationController(
                                securityInfoManager,
                                mock(BillingOnDiskService.class)).execute()),
                Arguments.of("ViewOnReportRegenerationController",
                        (Callable<String>) () -> new ViewOnReportRegenerationController(
                                securityInfoManager,
                                mock(BillingOnDiskService.class)).execute()),
                Arguments.of("ViewOnGenRaSettleController",
                        (Callable<String>) () -> new ViewOnGenRaSettleController(
                                securityInfoManager,
                                mock(OnRaSettlementService.class)).execute()),
                Arguments.of("ViewOnGenRaSettle35Controller",
                        (Callable<String>) () -> new ViewOnGenRaSettle35Controller(
                                securityInfoManager,
                                mock(OnRaSettlementService.class)).execute()),
                Arguments.of("ViewBillingReportCenterController",
                        (Callable<String>) () -> new ViewBillingReportCenterController(
                                securityInfoManager,
                                mock(ReportProviderDao.class)).execute()),
                Arguments.of("ViewBillingReportControlController",
                        (Callable<String>) () -> new ViewBillingReportControlController(
                                securityInfoManager,
                                mock(BillingReportFragmentViewModelAssembler.class),
                                mock(BillingReportControlViewModelAssembler.class)).execute()));
    }

    @ParameterizedTest(name = "{0} rejects missing session before privilege check")
    @MethodSource("guardedActions")
    void shouldRejectMissingSession_beforeCallingSecurityManager(String name, Callable<String> execute) {
        assertThatThrownBy(execute::call)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("session");

        verify(securityInfoManager, never()).hasPrivilege(any(), anyString(), anyString(), isNull());
    }
}
