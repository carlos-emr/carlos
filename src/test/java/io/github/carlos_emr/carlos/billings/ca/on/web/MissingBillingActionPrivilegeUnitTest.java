/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCodeSearchViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingDiagCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipBillingHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnDisplayViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnEditPrivateCodeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnHistorySpecialistViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnHistoryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnMriViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnNewReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnThirdPartyInvoiceViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportControlViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportFragmentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaDescriptionViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GenerateRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.GstReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormBillTypeViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.ManageBillingFormViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaErrorViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaSummaryViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.OnRaViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;
import io.github.carlos_emr.DocumentBean;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaImportService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSettlementService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSummaryTotalsService;
import io.github.carlos_emr.carlos.billings.ca.on.service.RaHeaderTotalsPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.ServiceCodePersister;
import io.github.carlos_emr.carlos.commn.dao.Billing3rdPartyAddressDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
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
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.Callable;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit coverage for security-failure behavior when Ontario billing action privileges are missing. */
@DisplayName("Missing ON billing action privilege coverage")
@Tag("unit")
@Tag("billing")
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MissingBillingActionPrivilegeUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;

    private MockHttpServletRequest mockRequest;
    private MockHttpServletResponse mockResponse;
    private LoggedInInfo loggedInInfo;
    private SecurityInfoManager securityInfoManager;

    @BeforeEach
    void setUp() {
        mockRequest = new MockHttpServletRequest();
        mockRequest.setMethod("POST");
        mockResponse = new MockHttpServletResponse();
        loggedInInfo = mock(LoggedInInfo.class);
        securityInfoManager = mock(SecurityInfoManager.class);
        when(securityInfoManager.hasPrivilege(any(), any(), any(), any())).thenReturn(false);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(mockRequest);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(mockResponse);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        PageRequests.clear();
    }

    @AfterEach
    void tearDown() {
        PageRequests.clear();
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    Stream<Arguments> actionFactories() {
        return Stream.of(
                Arguments.of("OnMohLReportController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator validator =
                                    mock(io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator.class);
                            io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler assembler =
                                    mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.OnMohLReportViewModelAssembler.class);
                            return harness(() -> new OnMohLReportController(security, validator, assembler).execute(), validator, assembler);
                        }),
                Arguments.of("ViewBenefitScheduleUploadController", "_admin.billing",
                        (ActionHarnessFactory) security -> harness(
                                () -> new ViewBenefitScheduleUploadController(security).execute())),
                Arguments.of("BillingOB2ViewController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOhipBillingHistoryViewModelAssembler assembler =
                                    mock(BillingOhipBillingHistoryViewModelAssembler.class);
                            return harness(() -> new BillingOB2ViewController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("GstReportController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            GstReportViewModelAssembler assembler = mock(GstReportViewModelAssembler.class);
                            return harness(() -> new GstReportController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ManageBillingFormController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            ManageBillingFormViewModelAssembler assembler = mock(ManageBillingFormViewModelAssembler.class);
                            return harness(() -> new ManageBillingFormController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ManageBillingFormBillTypeController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            ManageBillingFormBillTypeViewModelAssembler assembler =
                                    mock(ManageBillingFormBillTypeViewModelAssembler.class);
                            return harness(() -> new ManageBillingFormBillTypeController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingCodeSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingCodeSearchViewModelAssembler assembler = mock(BillingCodeSearchViewModelAssembler.class);
                            return harness(() -> new ViewBillingCodeSearchController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingDiagSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingDiagCodeViewModelAssembler assembler = mock(BillingDiagCodeViewModelAssembler.class);
                            return harness(() -> new ViewBillingDiagSearchController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOhipSimulationController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOhipSimulationViewModelAssembler assembler =
                                    mock(BillingOhipSimulationViewModelAssembler.class);
                            return harness(() -> new ViewBillingOhipSimulationController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnDiagDescController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingDiagCodeViewModelAssembler assembler = mock(BillingDiagCodeViewModelAssembler.class);
                            return harness(() -> new ViewBillingOnDiagDescController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnDisplayController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnDisplayViewModelAssembler assembler = mock(BillingOnDisplayViewModelAssembler.class);
                            return harness(() -> new ViewBillingOnDisplayController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnEditPrivateCodeController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnEditPrivateCodeViewModelAssembler assembler =
                                    mock(BillingOnEditPrivateCodeViewModelAssembler.class);
                            ServiceCodePersister persister = mock(ServiceCodePersister.class);
                            return harness(() -> new ViewBillingOnEditPrivateCodeController(security, assembler, persister)
                                    .execute(), assembler, persister);
                        }),
                Arguments.of("ViewBillingOnHistoryController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnHistoryViewModelAssembler assembler = mock(BillingOnHistoryViewModelAssembler.class);
                            return harness(() -> new ViewBillingOnHistoryController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnHistorySpecialistController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnHistorySpecialistViewModelAssembler assembler =
                                    mock(BillingOnHistorySpecialistViewModelAssembler.class);
                            return harness(() -> new ViewBillingOnHistorySpecialistController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnMriController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnMriViewModelAssembler assembler = mock(BillingOnMriViewModelAssembler.class);
                            return harness(() -> new ViewBillingOnMriController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnNewReportController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnNewReportViewModelAssembler assembler = mock(BillingOnNewReportViewModelAssembler.class);
                            return harness(() -> new ViewBillingOnNewReportController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnThirdPartyInvoiceController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnThirdPartyInvoiceViewModelAssembler assembler =
                                    mock(BillingOnThirdPartyInvoiceViewModelAssembler.class);
                            return harness(() -> new ViewBillingOnThirdPartyInvoiceController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewBillingOnThirdPartyPaymentsController", "_billing",
                        (ActionHarnessFactory) security -> harness(
                                () -> new ViewBillingOnThirdPartyPaymentsController(security).execute())),
                Arguments.of("ViewBillingReportCenterController", "_report",
                        (ActionHarnessFactory) security -> {
                            ReportProviderDao dao = mock(ReportProviderDao.class);
                            return harness(() -> new ViewBillingReportCenterController(security, dao).execute(), dao);
                        }),
                Arguments.of("ViewBillingReportControlController", "_report",
                        (ActionHarnessFactory) security -> {
                            BillingReportFragmentViewModelAssembler fragmentAssembler =
                                    mock(BillingReportFragmentViewModelAssembler.class);
                            BillingReportControlViewModelAssembler controlAssembler =
                                    mock(BillingReportControlViewModelAssembler.class);
                            return harness(
                                    () -> new ViewBillingReportControlController(security, fragmentAssembler, controlAssembler)
                                            .execute(),
                                    fragmentAssembler, controlAssembler);
                        }),
                Arguments.of("ViewBillingResearchCodeSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingCodeSearchViewModelAssembler assembler = mock(BillingCodeSearchViewModelAssembler.class);
                            return harness(
                                    () -> new ViewBillingResearchCodeSearchController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewGenGroupReportController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OhipReportGenerationService service = mock(OhipReportGenerationService.class);
                            return harness(() -> new ViewGenGroupReportController(security, service).execute(), service);
                        }),
                Arguments.of("ViewGenRaDescController", "_billing",
                        (ActionHarnessFactory) security -> {
                            GenerateRaDescriptionViewModelAssembler assembler =
                                    mock(GenerateRaDescriptionViewModelAssembler.class);
                            RaHeaderTotalsPersister persister = mock(RaHeaderTotalsPersister.class);
                            return harness(() -> new ViewGenRaDescController(security, assembler, persister).execute(),
                                    assembler, persister);
                        }),
                Arguments.of("ViewGenRaSummaryController", "_billing",
                        (ActionHarnessFactory) security -> {
                            GenerateRaSummaryViewModelAssembler assembler = mock(GenerateRaSummaryViewModelAssembler.class);
                            RaHeaderTotalsPersister persister = mock(RaHeaderTotalsPersister.class);
                            return harness(() -> new ViewGenRaSummaryController(security, assembler, persister).execute(),
                                    assembler, persister);
                        }),
                Arguments.of("ViewGenRaSummaryDetailController", "_billing",
                        (ActionHarnessFactory) security -> {
                            GenerateRaSummaryViewModelAssembler assembler = mock(GenerateRaSummaryViewModelAssembler.class);
                            RaHeaderTotalsPersister persister = mock(RaHeaderTotalsPersister.class);
                            return harness(
                                    () -> new ViewGenRaSummaryDetailController(security, assembler, persister).execute(),
                                    assembler, persister);
                        }),
                Arguments.of("ViewInrReportController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingInrReportViewModelAssembler assembler = mock(BillingInrReportViewModelAssembler.class);
                            return harness(() -> new ViewInrReportController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewOnGenRaController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaViewModelAssembler assembler = mock(OnRaViewModelAssembler.class);
                            return harness(() -> new ViewOnGenRaController(security, assembler).execute(),
                                    assembler);
                        }),
                Arguments.of("ViewGenRaController upload", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaImportService service = mock(OnRaImportService.class);
                            CurrentRequest.getRequest().setAttribute("documentBean", new DocumentBean());
                            return harness(() -> new ViewGenRaController(security, service).execute(), service);
                        }),
                Arguments.of("ViewOnGenRaErrorController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaErrorViewModelAssembler assembler = mock(OnRaErrorViewModelAssembler.class);
                            return harness(() -> new ViewOnGenRaErrorController(security, assembler).execute(), assembler);
                        }),
                Arguments.of("ViewOnGenRaSettleController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaSettlementService service = mock(OnRaSettlementService.class);
                            return harness(() -> new ViewOnGenRaSettleController(security, service).execute(), service);
                        }),
                Arguments.of("ViewOnGenRaSettle35Controller", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaSettlementService service = mock(OnRaSettlementService.class);
                            return harness(() -> new ViewOnGenRaSettle35Controller(security, service).execute(), service);
                        }),
                Arguments.of("ViewOnGenRaSummaryController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaSummaryViewModelAssembler assembler = mock(OnRaSummaryViewModelAssembler.class);
                            OnRaSummaryTotalsService service = mock(OnRaSummaryTotalsService.class);
                            return harness(() -> new ViewOnGenRaSummaryController(security, assembler, service).execute(),
                                    assembler, service);
                        }),
                Arguments.of("ViewOnReportGenerationController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnDiskService service = mock(BillingOnDiskService.class);
                            return harness(() -> new ViewOnReportGenerationController(security, service).execute(), service);
                        }),
                Arguments.of("ViewOnReportRegenerationController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnDiskService service = mock(BillingOnDiskService.class);
                            return harness(() -> new ViewOnReportRegenerationController(security, service).execute(), service);
                        }),
                Arguments.of("ViewOnThirdPartyBillingAddressSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            Billing3rdPartyAddressDao dao = mock(Billing3rdPartyAddressDao.class);
                            return harness(() -> new ViewOnThirdPartyBillingAddressSearchController(security, dao).execute(), dao);
                        }),
                Arguments.of("ViewSearchRefDocController", "_billing",
                        (ActionHarnessFactory) security -> {
                            ProfessionalSpecialistDao dao = mock(ProfessionalSpecialistDao.class);
                            return harness(() -> new ViewSearchRefDocController(security, dao).execute(), dao);
                        })
        );
    }

    @org.junit.jupiter.api.Test
    void shouldIncludeBenefitScheduleViewAction_inPrivilegeCoverage() {
        assertThat(actionFactories().map(arguments -> (String) arguments.get()[0]))
                .contains("ViewBenefitScheduleUploadController", "ViewGenRaController upload");
    }

    @ParameterizedTest(name = "{0} rejects denied {1} privilege")
    @MethodSource("actionFactories")
    void shouldThrowSecurityException_whenPrivilegeMissing(
            String label, String privilegeObject, ActionHarnessFactory factory) {
        ActionHarness harness = factory.create(securityInfoManager);

        assertThatThrownBy(harness.invocation()::call)
                .as("%s must reject denied %s privilege", label, privilegeObject)
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining(privilegeObject);
    }

    @ParameterizedTest(name = "{0} does not reach collaborators when privilege is missing")
    @MethodSource("actionFactories")
    void shouldNotCallBusinessCollaborators_whenPrivilegeMissing(
            String label, String privilegeObject, ActionHarnessFactory factory) {
        ActionHarness harness = factory.create(securityInfoManager);

        assertThatThrownBy(harness.invocation()::call)
                .as("%s must reject denied %s privilege", label, privilegeObject)
                .isInstanceOf(SecurityException.class);
        if (harness.collaborators().length > 0) {
            verifyNoInteractions(harness.collaborators());
        }
    }

    private static ActionHarness harness(Callable<String> invocation, Object... collaborators) {
        return new ActionHarness(invocation, collaborators);
    }

    @FunctionalInterface
    private interface ActionHarnessFactory {
        ActionHarness create(SecurityInfoManager securityInfoManager);
    }

    private record ActionHarness(Callable<String> invocation, Object[] collaborators) {
    }
}
