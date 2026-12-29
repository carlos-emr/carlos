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

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.billing.CA.ON.dao.BillingPercLimitDao;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingEditWithApptNoViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipBillingHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnPaymentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.EditBillingPaymentTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GstReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.InrBillingUpdateViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionSubmissionService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFormConfigurationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingThirdPartyService;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingTypeDao;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Privilege parity tests for ON billing 2Actions that previously had no test
 * coverage. Each action is invoked with {@code loggedInInfo == null}; every
 * action must throw {@link SecurityException} from its own gate (or, where
 * applicable, from the {@code SecurityInfoManagerImpl.hasPrivilege(null,...)}
 * downstream call). Both shapes satisfy the contract — the test guards
 * against a regression that lets a null-session request reach business logic.
 *
 * <p>Coverage scope (per the PR-review-toolkit's pr-test-analyzer findings):
 * 11 actions that called {@code hasPrivilege} but had no unit test.
 *
 * @since 2026-04-30
 */
@DisplayName("Untested ON billing action privilege parity")
@Tag("unit")
@Tag("billing")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class UntestedBillingActionPrivilegeUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private SecurityInfoManager mockSecurity;

    @BeforeEach
    void setUp() {
        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();
        mockSecurity = mock(SecurityInfoManager.class);
        // Default: no privilege. Each action's gate should throw before
        // touching business logic.
        when(mockSecurity.hasPrivilege(any(), any(), any(), any())).thenReturn(false);

        registerMock(SecurityInfoManager.class, mockSecurity);
        // Admin Manage* actions use SpringUtils field-injection; register
        // their collaborators so field-init doesn't NPE before the gate
        // throws SecurityException.
        registerMock(BillingFormConfigurationService.class, mock(BillingFormConfigurationService.class));
        registerMock(CtlBillingServiceDao.class, mock(CtlBillingServiceDao.class));
        registerMock(CtlBillingTypeDao.class, mock(CtlBillingTypeDao.class));

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        // Always return null — the strongest gate-test shape.
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(null);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
    }

    /**
     * Each row supplies (label, factory). The factory returns a Callable that
     * invokes the action's execute() method; we assert SecurityException
     * propagates from the privilege gate.
     */
    Stream<org.junit.jupiter.params.provider.Arguments> actionFactories() {
        return Stream.of(
                org.junit.jupiter.params.provider.Arguments.of(
                        "BillingCorrectionSubmitController",
                        (Callable<String>) () -> new BillingCorrectionSubmitController(
                                mockSecurity, mock(BillingCorrectionSubmissionService.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "BillingCorrectionReviewController",
                        (Callable<String>) () -> new BillingCorrectionReviewController(mockSecurity).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "BillingEditWithApptNoController",
                        (Callable<String>) () -> new BillingEditWithApptNoController(
                                mockSecurity, mock(BillingEditWithApptNoViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "InrBillingUpdateController",
                        (Callable<String>) () -> new InrBillingUpdateController(
                                mockSecurity, mock(InrBillingUpdateViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "OnThirdPartyAddressEditController",
                        (Callable<String>) () -> new OnThirdPartyAddressEditController(
                                mockSecurity, mock(BillingThirdPartyService.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "GstReportController",
                        (Callable<String>) () -> new GstReportController(
                                mockSecurity, mock(GstReportViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "EditBillingPaymentTypeController",
                        (Callable<String>) () -> new EditBillingPaymentTypeController(
                                mockSecurity, mock(EditBillingPaymentTypeViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "OnMohLReportController",
                        (Callable<String>) () -> new OnMohLReportController(
                                mockSecurity,
                                mock(io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator.class),
                                mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingLocationController",
                        (Callable<String>) () -> new ManageBillingLocationController(
                                mockSecurity, mock(ClinicLocationDao.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "BillingOB2ViewController",
                        (Callable<String>) () -> new BillingOB2ViewController(
                                mockSecurity, mock(BillingOhipBillingHistoryViewModelAssembler.class)).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "BillingOnPaymentController",
                        (Callable<String>) () -> new BillingOnPaymentController(
                                mockSecurity, mock(BillingOnPaymentViewModelAssembler.class)).execute()),
                // Admin Manage* actions — all _admin.billing/w gated, all
                // SpringUtils field-injected. The collaborators are registered
                // in setUp() so field-init won't NPE before the gate fires.
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingFormDeleteController",
                        (Callable<String>) () -> newController(ManageBillingFormDeleteController.class).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingFormPremiumDeleteController",
                        (Callable<String>) () -> newController(ManageBillingFormPremiumDeleteController.class).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingFormPremiumController",
                        (Callable<String>) () -> newController(ManageBillingFormPremiumController.class).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingLocationSaveController",
                        (Callable<String>) () -> newController(ManageBillingLocationSaveController.class).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingFormAddController",
                        (Callable<String>) () -> newController(ManageBillingFormAddController.class).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingFormBillTypeSaveController",
                        (Callable<String>) () -> newController(ManageBillingFormBillTypeSaveController.class).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingFormDiagController",
                        (Callable<String>) () -> newController(ManageBillingFormDiagController.class).execute()),
                org.junit.jupiter.params.provider.Arguments.of(
                        "ManageBillingFormServiceController",
                        (Callable<String>) () -> newController(ManageBillingFormServiceController.class).execute())
        );
    }

    @ParameterizedTest(name = "{0} throws SecurityException when session is missing")
    @MethodSource("actionFactories")
    void shouldRejectMissingSession_forInvalidInput(String label, Callable<String> action) {
        // null session — every action must throw before reaching business logic.
        assertThatThrownBy(action::call)
                .as("Action [%s] must enforce session gate", label)
                .isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest(name = "{0} throws SecurityException when privilege missing")
    @MethodSource("actionFactories")
    void shouldRejectMissingPrivilege_forInvalidInput(String label, Callable<String> action) {
        // Drive the privilege-false branch independently of the null-session
        // gate. Pre-fix the parameterized test only ran with null session, so
        // a regression that flipped the privilege check (e.g., wrong privilege
        // string) wouldn't have failed any test.
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(mock(LoggedInInfo.class));
        when(mockSecurity.hasPrivilege(any(), any(), any(), any())).thenReturn(false);

        assertThatThrownBy(action::call)
                .as("Action [%s] must enforce privilege gate when session is present", label)
                .isInstanceOf(SecurityException.class);
    }

}
