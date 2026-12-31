/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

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

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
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
                            return harness(() -> PageRequests.answer(new OnMohLReportController(validator, assembler), "execute", security, mockRequest, mockResponse), validator, assembler);
                        }),
                Arguments.of("ViewBenefitScheduleUploadController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            mockRequest.setMethod("GET");
                            return harness(() -> PageRequests.answer(new ViewBenefitScheduleUploadController(), "execute", security, mockRequest, mockResponse));
                        }),
                Arguments.of("BillingOB2ViewController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOhipBillingHistoryViewModelAssembler assembler =
                                    mock(BillingOhipBillingHistoryViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new BillingOB2ViewController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("GstReportController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            GstReportViewModelAssembler assembler = mock(GstReportViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new GstReportController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ManageBillingFormController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            ManageBillingFormViewModelAssembler assembler = mock(ManageBillingFormViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ManageBillingFormController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ManageBillingFormBillTypeController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            ManageBillingFormBillTypeViewModelAssembler assembler =
                                    mock(ManageBillingFormBillTypeViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ManageBillingFormBillTypeController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingCodeSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingCodeSearchViewModelAssembler assembler = mock(BillingCodeSearchViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingCodeSearchController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingDiagSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingDiagCodeViewModelAssembler assembler = mock(BillingDiagCodeViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingDiagSearchController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOhipSimulationController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOhipSimulationViewModelAssembler assembler =
                                    mock(BillingOhipSimulationViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOhipSimulationController(security, assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnDiagDescController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingDiagCodeViewModelAssembler assembler = mock(BillingDiagCodeViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnDiagDescController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnDisplayController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnDisplayViewModelAssembler assembler = mock(BillingOnDisplayViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnDisplayController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnEditPrivateCodeController", "_admin.billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnEditPrivateCodeViewModelAssembler assembler =
                                    mock(BillingOnEditPrivateCodeViewModelAssembler.class);
                            ServiceCodePersister persister = mock(ServiceCodePersister.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnEditPrivateCodeController(assembler, persister), "execute", security, mockRequest, mockResponse), assembler, persister);
                        }),
                Arguments.of("ViewBillingOnHistoryController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnHistoryViewModelAssembler assembler = mock(BillingOnHistoryViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnHistoryController(security, assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnHistorySpecialistController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnHistorySpecialistViewModelAssembler assembler =
                                    mock(BillingOnHistorySpecialistViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnHistorySpecialistController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnMriController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnMriViewModelAssembler assembler = mock(BillingOnMriViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnMriController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnNewReportController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnNewReportViewModelAssembler assembler = mock(BillingOnNewReportViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnNewReportController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnThirdPartyInvoiceController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnThirdPartyInvoiceViewModelAssembler assembler =
                                    mock(BillingOnThirdPartyInvoiceViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewBillingOnThirdPartyInvoiceController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewBillingOnThirdPartyPaymentsController", "_billing",
                        (ActionHarnessFactory) security -> harness(
                                () -> PageRequests.answer(new ViewBillingOnThirdPartyPaymentsController(), "execute", security, mockRequest, mockResponse))),
                Arguments.of("ViewBillingReportCenterController", "_report",
                        (ActionHarnessFactory) security -> {
                            ReportProviderDao dao = mock(ReportProviderDao.class);
                            return harness(() -> PageRequests.answer(new ViewBillingReportCenterController(security, dao), "execute", security, mockRequest, mockResponse), dao);
                        }),
                Arguments.of("ViewBillingReportControlController", "_report",
                        (ActionHarnessFactory) security -> {
                            BillingReportFragmentViewModelAssembler fragmentAssembler =
                                    mock(BillingReportFragmentViewModelAssembler.class);
                            BillingReportControlViewModelAssembler controlAssembler =
                                    mock(BillingReportControlViewModelAssembler.class);
                            return harness(
                                    () -> PageRequests.answer(new ViewBillingReportControlController(fragmentAssembler, controlAssembler), "execute", security, mockRequest, mockResponse),
                                    fragmentAssembler, controlAssembler);
                        }),
                Arguments.of("ViewBillingResearchCodeSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingCodeSearchViewModelAssembler assembler = mock(BillingCodeSearchViewModelAssembler.class);
                            return harness(
                                    () -> PageRequests.answer(new ViewBillingResearchCodeSearchController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewGenGroupReportController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OhipReportGenerationService service = mock(OhipReportGenerationService.class);
                            return harness(() -> PageRequests.answer(new ViewGenGroupReportController(service), "execute", security, mockRequest, mockResponse), service);
                        }),
                Arguments.of("ViewGenRaDescController", "_billing",
                        (ActionHarnessFactory) security -> {
                            GenerateRaDescriptionViewModelAssembler assembler =
                                    mock(GenerateRaDescriptionViewModelAssembler.class);
                            RaHeaderTotalsPersister persister = mock(RaHeaderTotalsPersister.class);
                            return harness(() -> PageRequests.answer(new ViewGenRaDescController(assembler, persister), "execute", security, mockRequest, mockResponse),
                                    assembler, persister);
                        }),
                Arguments.of("ViewGenRaSummaryController", "_billing",
                        (ActionHarnessFactory) security -> {
                            GenerateRaSummaryViewModelAssembler assembler = mock(GenerateRaSummaryViewModelAssembler.class);
                            RaHeaderTotalsPersister persister = mock(RaHeaderTotalsPersister.class);
                            return harness(() -> PageRequests.answer(new ViewGenRaSummaryController(assembler, persister), "execute", security, mockRequest, mockResponse),
                                    assembler, persister);
                        }),
                Arguments.of("ViewGenRaSummaryDetailController", "_billing",
                        (ActionHarnessFactory) security -> {
                            GenerateRaSummaryViewModelAssembler assembler = mock(GenerateRaSummaryViewModelAssembler.class);
                            RaHeaderTotalsPersister persister = mock(RaHeaderTotalsPersister.class);
                            return harness(
                                    () -> PageRequests.answer(new ViewGenRaSummaryDetailController(assembler, persister), "execute", security, mockRequest, mockResponse),
                                    assembler, persister);
                        }),
                Arguments.of("ViewInrReportController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingInrReportViewModelAssembler assembler = mock(BillingInrReportViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewInrReportController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewOnGenRaController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaViewModelAssembler assembler = mock(OnRaViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewOnGenRaController(assembler), "execute", security, mockRequest, mockResponse),
                                    assembler);
                        }),
                Arguments.of("ViewGenRaController upload", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaImportService service = mock(OnRaImportService.class);
                            mockRequest.setAttribute("documentBean", new DocumentBean());
                            return harness(() -> PageRequests.answer(new ViewGenRaController(security, service), "execute", security, mockRequest, mockResponse), service);
                        }),
                Arguments.of("ViewOnGenRaErrorController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaErrorViewModelAssembler assembler = mock(OnRaErrorViewModelAssembler.class);
                            return harness(() -> PageRequests.answer(new ViewOnGenRaErrorController(assembler), "execute", security, mockRequest, mockResponse), assembler);
                        }),
                Arguments.of("ViewOnGenRaSettleController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaSettlementService service = mock(OnRaSettlementService.class);
                            return harness(() -> PageRequests.answer(new ViewOnGenRaSettleController(service), "execute", security, mockRequest, mockResponse), service);
                        }),
                Arguments.of("ViewOnGenRaSettle35Controller", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaSettlementService service = mock(OnRaSettlementService.class);
                            return harness(() -> PageRequests.answer(new ViewOnGenRaSettle35Controller(service), "execute", security, mockRequest, mockResponse), service);
                        }),
                Arguments.of("ViewOnGenRaSummaryController", "_billing",
                        (ActionHarnessFactory) security -> {
                            OnRaSummaryViewModelAssembler assembler = mock(OnRaSummaryViewModelAssembler.class);
                            OnRaSummaryTotalsService service = mock(OnRaSummaryTotalsService.class);
                            return harness(() -> PageRequests.answer(new ViewOnGenRaSummaryController(assembler, service), "execute", security, mockRequest, mockResponse),
                                    assembler, service);
                        }),
                Arguments.of("ViewOnReportGenerationController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnDiskService service = mock(BillingOnDiskService.class);
                            return harness(() -> PageRequests.answer(new ViewOnReportGenerationController(service), "execute", security, mockRequest, mockResponse), service);
                        }),
                Arguments.of("ViewOnReportRegenerationController", "_billing",
                        (ActionHarnessFactory) security -> {
                            BillingOnDiskService service = mock(BillingOnDiskService.class);
                            return harness(() -> PageRequests.answer(new ViewOnReportRegenerationController(service), "execute", security, mockRequest, mockResponse), service);
                        }),
                Arguments.of("ViewOnThirdPartyBillingAddressSearchController", "_billing",
                        (ActionHarnessFactory) security -> {
                            Billing3rdPartyAddressDao dao = mock(Billing3rdPartyAddressDao.class);
                            return harness(() -> PageRequests.answer(new ViewOnThirdPartyBillingAddressSearchController(dao), "execute", security, mockRequest, mockResponse), dao);
                        }),
                Arguments.of("ViewSearchRefDocController", "_billing",
                        (ActionHarnessFactory) security -> {
                            ProfessionalSpecialistDao dao = mock(ProfessionalSpecialistDao.class);
                            return harness(() -> PageRequests.answer(new ViewSearchRefDocController(dao), "execute", security, mockRequest, mockResponse), dao);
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
