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
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnRaSettlementService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Unit coverage for required Spring dependency injection on Ontario billing report actions. */
@DisplayName("ON report actions use injected services")
@Tag("unit")
@Tag("billing")
class ReportActionDependencyInjectionUnitTest {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private MockedStatic<io.github.carlos_emr.carlos.log.LogAction> logActionMock;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private SecurityInfoManager securityInfoManager;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");
        securityInfoManager = mock(SecurityInfoManager.class);
        loggedInInfo = mock(LoggedInInfo.class);

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);
        logActionMock = mockStatic(io.github.carlos_emr.carlos.log.LogAction.class);
    }

    @AfterEach
    void tearDown() {
        if (logActionMock != null) logActionMock.close();
        if (loggedInInfoMock != null) loggedInInfoMock.close();
        if (servletActionContextMock != null) servletActionContextMock.close();
    }

    @Test
    void shouldGenerateNewDisk_throughInjectedService() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);

        request.setParameter("providers", "999998");
        request.setParameter("billcenter", "4");
        request.setParameter("xml_vdate", "2026-04-01");
        request.setParameter("xml_appointment_date", "2026-04-30");

        assertThat(new ViewOnReportGenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.SUCCESS);

        verify(service).generateNewDisk(request);
        // OSCAR 19 contract: a generated OHIP file leaves an audit row (generate / ohip file).
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                eq(loggedInInfo), eq(io.github.carlos_emr.carlos.log.LogConst.GENERATE),
                eq(io.github.carlos_emr.carlos.log.LogConst.CON_OHIP), isNull(), isNull(),
                eq("provider_no=999998; billCenter=4; dateBegin=2026-04-01; dateEnd=2026-04-30")));
    }

    @Test
    void shouldNotAuditGeneration_whenBillingGroupIsInvalid() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);
        org.mockito.Mockito.doThrow(new io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException(
                java.util.List.of("999998"))).when(service).generateNewDisk(request);

        new ViewOnReportGenerationController(securityInfoManager, service).execute();

        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAuditSimulation_asOhipFileSimulate() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);
        var assembler = mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler.class);
        request.setParameter("submit", "Create Report");
        request.setParameter("providers", "999998");
        request.setParameter("xml_vdate", "2026-04-01");
        request.setParameter("xml_appointment_date", "2026-04-30");

        assertThat(new ViewBillingOhipSimulationController(securityInfoManager, assembler).execute())
                .isEqualTo(PageSupport.SUCCESS);

        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                eq(loggedInInfo), eq(io.github.carlos_emr.carlos.log.LogConst.SIMULATE),
                eq(io.github.carlos_emr.carlos.log.LogConst.CON_OHIP), isNull(), isNull(),
                eq("provider_no=999998; dateBegin=2026-04-01; dateEnd=2026-04-30")));
    }

    @Test
    void shouldReturnProviderConfigurationGuidance_whenBillingGroupIsInvalid() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);
        var providers = java.util.List.of("999998", "999997");
        org.mockito.Mockito.doThrow(
                new io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException(providers))
                .when(service).generateNewDisk(request);

        assertThat(new ViewOnReportGenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.INPUT);
        assertThat(request.getAttribute("ohipInvalidGroupProviders")).isEqualTo(providers);
    }

    @Test
    void shouldReturnProviderFieldGuidanceWithoutAudit_whenProviderFieldsAreMalformed() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);
        var problems = java.util.List.of("Provider 999998: the specialty code must be exactly 2 digits.");
        org.mockito.Mockito.doThrow(
                new io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException(problems))
                .when(service).generateNewDisk(request);

        assertThat(new ViewOnReportGenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.INPUT);
        assertThat(request.getAttribute("ohipInvalidProviderFields")).isEqualTo(problems);
        assertThat(request.getAttribute("ohipGenerationError")).isNull();
        // Refused before anything was written, like an invalid group number: nothing to audit.
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldReturnGenerationGuidance_whenSelectedProviderIsNotBillable() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);
        org.mockito.Mockito.doThrow(new io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException(
                "Selected provider is not available for group billing."))
                .when(service).generateNewDisk(request);

        assertThat(new ViewOnReportGenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.INPUT);
        assertThat(request.getAttribute("ohipGenerationError"))
                .isEqualTo("Selected provider is not available for group billing.");
        assertThat(request.getAttribute("ohipInvalidGroupProviders")).isNull();
    }

    @Test
    void shouldRegenerateDisk_throughInjectedService() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);

        assertThat(new ViewOnReportRegenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.SUCCESS);

        verify(service).regenerateDisk(request);
    }

    @Test
    void shouldGenerateSimulation_throughInjectedService() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);
        OhipReportGenerationService service = mock(OhipReportGenerationService.class);
        when(service.generateSimulation(request))
                .thenReturn(new OhipReportGenerationService.SimulationResult("preview", "", "2026-04-01", "2026-04-28"));

        assertThat(new ViewGenSimulationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.SUCCESS);

        verify(service).generateSimulation(request);
        assertThat(request.getAttribute("html")).isEqualTo("preview");
    }

    @Test
    void shouldGenerateGroupReport_throughInjectedService() throws Exception {
        request.setParameter("monthCode", "APR2026");
        request.setParameter("providers", "all");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        OhipReportGenerationService service = mock(OhipReportGenerationService.class);

        assertThat(new ViewGenGroupReportController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.SUCCESS);

        verify(service).generateReport(loggedInInfo, request, OhipReportGenerationService.Mode.GROUP_REPORT);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldRetainSoloFailures_whenHybridGenerationContinuesThroughItsGroupPass(boolean groupAlsoFailed) throws Exception {
        request.setParameter("monthCode", "A");
        request.setParameter("providers", "all");
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_billing", "w", null)).thenReturn(true);
        var service = mock(OhipReportGenerationService.class);
        var soloFailure = new OhipReportGenerationService.FailedProvider("803601", "123456", "BillingFileWriteException",
                BillingFileWriteException.Reason.FILENAME_SEQUENCE_EXHAUSTED.publicMessage());
        var groupFailure = new OhipReportGenerationService.FailedProvider("803602", "654321", "BillingFileWriteException",
                "The billing file could not be written.");
        when(service.isHybridBilling()).thenReturn(true);
        when(service.generateReport(loggedInInfo, request, OhipReportGenerationService.Mode.SOLO_REPORT)).thenReturn(List.of(soloFailure));
        when(service.generateReport(loggedInInfo, request, OhipReportGenerationService.Mode.GROUP_REPORT))
                .thenReturn(groupAlsoFailed ? List.of(groupFailure) : List.of());

        assertThat(new ViewGenReportController(securityInfoManager, service).execute()).isEqualTo("groupReport");
        assertThat(new ViewGenGroupReportController(securityInfoManager, service).execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("skippedProviders")).isEqualTo(groupAlsoFailed
                ? List.of(soloFailure, groupFailure) : List.of(soloFailure));
    }

    @Test
    void shouldSettleStandardRA_throughInjectedService() throws Exception {
        request.setParameter("rano", "123");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        OnRaSettlementService service = mock(OnRaSettlementService.class);

        assertThat(new ViewOnGenRaSettleController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.SUCCESS);

        verify(service).settle("123", OnRaSettlementService.Mode.STANDARD);
    }

    @Test
    void shouldSettleI235RA_throughInjectedService() throws Exception {
        request.setParameter("rano", "123");
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        OnRaSettlementService service = mock(OnRaSettlementService.class);

        assertThat(new ViewOnGenRaSettle35Controller(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.SUCCESS);

        verify(service).settle("123", OnRaSettlementService.Mode.I2_35_WITH_QCODES);
    }

    @Test
    void shouldNotAuditSimulation_whenOnlyDisplayingTheForm() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("r"), isNull()))
                .thenReturn(true);
        var assembler = mock(io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler.class);

        assertThat(new ViewBillingOhipSimulationController(securityInfoManager, assembler).execute())
                .isEqualTo(PageSupport.SUCCESS);

        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAuditStoppedGeneration_whenValidationFailsMidRun() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);
        request.setParameter("providers", "all");
        request.setParameter("billcenter", "4");
        request.setParameter("xml_vdate", "2026-04-01");
        request.setParameter("xml_appointment_date", "2026-04-30");
        org.mockito.Mockito.doThrow(new io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException(
                "999997", "Header1: Date of birth missing or invalid! - 77")).when(service).generateNewDisk(request);

        assertThat(new ViewOnReportGenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.INPUT);

        assertThat(request.getAttribute("ohipGenerationError")).asString().contains("Provider 999997");
        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                eq(loggedInInfo), eq(io.github.carlos_emr.carlos.log.LogConst.GENERATE),
                eq(io.github.carlos_emr.carlos.log.LogConst.CON_OHIP), isNull(), isNull(),
                eq("provider_no=all; billCenter=4; dateBegin=2026-04-01; dateEnd=2026-04-30; outcome=stopped: ClaimFileValidationException")));
    }

    @Test
    void shouldReturnRegenerationGuidance_whenRegenerationIsRejected() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);
        org.mockito.Mockito.doThrow(new io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException(
                "No billable provider remains on disk 20")).when(service).regenerateDisk(request);

        assertThat(new ViewOnReportRegenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.INPUT);

        assertThat(request.getAttribute("ohipGenerationError")).isEqualTo("No billable provider remains on disk 20");
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldAuditRegeneration_asOhipFileGenerate() throws Exception {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_billing"), eq("w"), isNull()))
                .thenReturn(true);
        BillingOnDiskService service = mock(BillingOnDiskService.class);
        request.setParameter("diskId", "20");
        request.setParameter("billcenter", "4");

        assertThat(new ViewOnReportRegenerationController(securityInfoManager, service).execute())
                .isEqualTo(PageSupport.SUCCESS);

        logActionMock.verify(() -> io.github.carlos_emr.carlos.log.LogAction.addLog(
                eq(loggedInInfo), eq(io.github.carlos_emr.carlos.log.LogConst.GENERATE),
                eq(io.github.carlos_emr.carlos.log.LogConst.CON_OHIP), isNull(), isNull(),
                eq("regenerate diskId=20; billCenter=4")));
    }
}
