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

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.ui.Model;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnMriViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnProviderScope;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService.FailedProvider;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService.Mode;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.ClaimFileValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidBillingGroupException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.InvalidOhipProviderFieldsException;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipSimulationViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnMriViewModel;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("billing")
@DisplayName("The files of claims for OHIP")
class OhipClaimFileControllerUnitTest extends CarlosUnitTestBase {

    private static final String LIST = "forward:/billing/CA/ON/ViewBillingONMRI";
    private static final String REPORT = "forward:/billing/CA/ON/ViewBillingONMRI";
    private static final FailedProvider ALONE = new FailedProvider("803601", "123456", "BillingFileWriteException", "Full");
    private static final FailedProvider IN_A_GROUP =
            new FailedProvider("803602", "654321", "BillingFileWriteException", "Not written");

    private final BillingOnMriViewModelAssembler claimFiles = mock(BillingOnMriViewModelAssembler.class);
    private final BillingOnDiskService disks = mock(BillingOnDiskService.class);
    private final OhipReportGenerationService reports = mock(OhipReportGenerationService.class);
    private final BillingOhipSimulationViewModelAssembler simulations = mock(BillingOhipSimulationViewModelAssembler.class);
    private final SecurityInfoManager security = mock(SecurityInfoManager.class);
    private final OhipClaimFileController controller =
            new OhipClaimFileController(claimFiles, disks, reports, simulations, security);
    private final LoggedInInfo user = new LoggedInInfo();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final Model model = new ExtendedModelMap();

    private void verifyAudit(String what) {
        logActionMock.verify(() -> LogAction.addLog(user, "generate", "ohip file", null, null, what));
    }

    @ParameterizedTest
    @CsvSource({"show,r", "create,w", "createAgain,w", "createReport,w", "createForGroup,w",
            "showSimulation,r", "simulate,r"})
    void shouldNeedTheRightForBills_forEveryPage(String handler, String level) {
        DeclaredRights.assertNeeds(controller, handler, level, "_billing");
    }

    @Nested
    @DisplayName("The list")
    class TheList {

        @Test
        void shouldShowTheFiles_andLetThemBeDownloaded() {
            BillingOnMriViewModel files = BillingOnMriViewModel.builder().selectedYear("2026").build();
            when(claimFiles.assemble(request, user)).thenReturn(files);
            Object directory = CarlosProperties.getInstance().setProperty("HOME_DIR", "/claim-files");
            try {
                assertThat(controller.show(request, user, model)).isEqualTo("billing/CA/ON/billingONMRI");
            } finally {
                if (directory == null) {
                    CarlosProperties.getInstance().remove("HOME_DIR");
                } else {
                    CarlosProperties.getInstance().put("HOME_DIR", directory);
                }
            }

            assertThat(model.getAttribute("mriModel")).isSameAs(files);
            // The servlet that sends a file looks for its directory under this name.
            assertThat(request.getSession().getAttribute("ohipdownload")).isEqualTo("/claim-files");
        }

        @Test
        void shouldSayWhichDataAreMissing_whenTheFilesCannotBeRead() {
            RuntimeException cause = new IllegalStateException("no bill centre");
            when(claimFiles.assemble(request, user)).thenThrow(cause);

            assertThatThrownBy(() -> controller.show(request, user, model))
                    .isInstanceOf(BillingDataLoadException.class).hasCause(cause);
        }

        @ParameterizedTest
        @MethodSource("io.github.carlos_emr.carlos.billings.ca.on.web.OhipClaimFileControllerUnitTest#failuresWithAnAnswer")
        void shouldKeepAFailure_thatHasItsOwnAnswer(RuntimeException failure) {
            when(claimFiles.assemble(request, user)).thenThrow(failure);

            assertThatThrownBy(() -> controller.show(request, user, model)).isSameAs(failure);
        }
    }

    static Stream<RuntimeException> failuresWithAnAnswer() {
        return Stream.of(new BillingDataLoadException("The directory of the files cannot be read"),
                new SecurityException("missing required sec object (_billing)"));
    }

    @Nested
    @DisplayName("Creating the files")
    class Creating {

        @BeforeEach
        void setUp() {
            request.setParameter("providers", "all");
            request.setParameter("billcenter", "4");
            request.setParameter("xml_vdate", "2026-04-01");
            request.setParameter("xml_appointment_date", "2026-04-30");
        }

        @Test
        void shouldAuditTheRun_whenTheFilesAreWritten() {
            assertThat(controller.create(request, user, model)).isEqualTo(LIST);

            verify(disks).generateNewDisk(request);
            verifyAudit("provider_no=all; billCenter=4; dateBegin=2026-04-01; dateEnd=2026-04-30");
        }

        @Test
        void shouldNameTheProviders_whenTheirGroupNumberIsInvalid() {
            List<String> providers = List.of("999998", "999997");
            doThrow(new InvalidBillingGroupException(providers)).when(disks).generateNewDisk(request);

            assertThat(controller.create(request, user, model)).isEqualTo(LIST);

            assertThat(model.asMap()).containsOnly(entry("ohipInvalidGroupProviders", providers));
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldNameTheFields_whenThoseOfAProviderAreInvalid() {
            List<String> problems = List.of("Provider 999998: the specialty code must be exactly 2 digits.");
            doThrow(new InvalidOhipProviderFieldsException(problems)).when(disks).generateNewDisk(request);

            assertThat(controller.create(request, user, model)).isEqualTo(LIST);

            assertThat(model.asMap()).containsOnly(entry("ohipInvalidProviderFields", problems));
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldAuditTheRunAsStopped_whenAClaimIsInvalid() {
            doThrow(new ClaimFileValidationException("999997", "Header1: Date of birth missing or invalid! - 77"))
                    .when(disks).generateNewDisk(request);

            assertThat(controller.create(request, user, model)).isEqualTo(LIST);

            assertThat(model.getAttribute("ohipGenerationError")).asString().contains("Provider 999997");
            verifyAudit("provider_no=all; billCenter=4; dateBegin=2026-04-01; dateEnd=2026-04-30"
                    + "; outcome=stopped: ClaimFileValidationException");
        }
    }

    @Nested
    @DisplayName("Creating a file again")
    class CreatingAgain {

        @Test
        void shouldAuditIt_whenTheFileIsWritten() {
            request.setParameter("billcenter", "4");

            assertThat(controller.createAgain(20, request, user, model)).isEqualTo(LIST);

            verify(disks).regenerateDisk(request);
            verifyAudit("regenerate diskId=20; billCenter=4");
        }

        @Test
        void shouldSayWhy_whenItIsRefused() {
            doThrow(new BillingValidationException("No billable provider remains on disk 20"))
                    .when(disks).regenerateDisk(request);

            assertThat(controller.createAgain(20, request, user, model)).isEqualTo(LIST);

            assertThat(model.getAttribute("ohipGenerationError")).isEqualTo("No billable provider remains on disk 20");
            logActionMock.verifyNoInteractions();
        }

        @ParameterizedTest
        @NullAndEmptySource
        @ValueSource(strings = {"abc", "99999999999"})
        void shouldAnswerBadRequest_whenNoFileCanHaveTheNumber(String diskId) throws Exception {
            SecurityInfoManager rights = mock(SecurityInfoManager.class);
            when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
            try (PageServletFixture pages = PageServletFixture.with(rights, OhipClaimFileController.class, () -> controller)) {
                MockHttpServletRequest sent = pages.signedIn("POST", "/billing/CA/ON/ViewOnregenreport");
                Optional.ofNullable(diskId).ifPresent(number -> sent.setParameter("diskId", number));

                assertThat(pages.send(sent).getStatus()).isEqualTo(400);
            }
            verifyNoInteractions(disks);
        }
    }

    @Nested
    @DisplayName("Reports of providers and of groups")
    class Reports {

        @ParameterizedTest
        @CsvSource({"false,forward:/billing/CA/ON/ViewBillingONMRI", "true,forward:/billing/CA/ON/ViewGenGroupReport"})
        void shouldGoOnWithTheGroups_whereSomeProvidersBillAsOne(boolean both, String next) {
            when(reports.isHybridBilling()).thenReturn(both);
            when(reports.generateReport(user, request, Mode.SOLO_REPORT)).thenReturn(List.of(ALONE));

            assertThat(controller.createReport(request, user, model)).isEqualTo(next);

            assertThat(model.getAttribute("skippedProviders")).isEqualTo(List.of(ALONE));
        }

        @Test
        void shouldNameEverySkippedProvider_afterBothSteps() throws Exception {
            request.setAttribute("skippedProviders", List.of(ALONE));
            when(reports.generateReport(user, request, Mode.GROUP_REPORT)).thenReturn(List.of(IN_A_GROUP));

            assertThat(controller.createForGroup("A", "all", request, response, user, model)).isEqualTo(REPORT);

            assertThat(model.getAttribute("skippedProviders")).isEqualTo(List.of(ALONE, IN_A_GROUP));
        }

        @ParameterizedTest
        @CsvSource({"all", "' all '", "123456"})
        void shouldCreateTheReport_forAllGroupsOrOne(String providers) throws Exception {
            assertThat(controller.createForGroup("APR2026", providers, request, response, user, model)).isEqualTo(REPORT);

            verify(reports).generateReport(user, request, Mode.GROUP_REPORT);
        }

        @ParameterizedTest
        @CsvSource({",all,Invalid monthCode parameter", "../A,all,Invalid monthCode parameter",
                "A,,Missing providers parameter", "A,' ',Missing providers parameter",
                "A,12345,Invalid providers parameter"})
        void shouldWriteNothing_whenTheMonthOrTheGroupIsInvalid(String month, String providers, String problem)
                throws Exception {
            assertThat(controller.createForGroup(month, providers, request, response, user, model)).isNull();

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertThat(response.getErrorMessage()).isEqualTo(problem);
            verifyNoInteractions(reports);
        }
    }

    @Nested
    class Simulation {

        private static final String PAGE = "billing/CA/ON/billingOHIPsimulation";
        /** The user may only choose the providers of the own team. */
        private static final BillingOnProviderScope OWN_TEAM = new BillingOnProviderScope(true, false, false);

        private final BillingOhipSimulationViewModel page = BillingOhipSimulationViewModel.builder().build();

        @BeforeEach
        void limitTheUserToTheTeam() {
            when(security.hasPrivilege(user, "_team_billing_only", "r", null)).thenReturn(true);
        }

        @Test
        void shouldShowTheForm_withoutAnEntryInTheAuditLog() {
            when(simulations.assemble(user, OWN_TEAM)).thenReturn(page);

            assertThat(controller.showSimulation(user, model)).isEqualTo(PAGE);

            assertThat(model.getAttribute("simulationModel")).isSameAs(page);
            logActionMock.verifyNoInteractions();
        }

        @Test
        void shouldAuditTheReport_andCreateNoFile() {
            var form = new OhipSimulationForm("999998", "2026-04-01", "2026-04-30", "2026-05-02", "on");
            request.setContextPath("/carlos");
            when(simulations.simulate(form, user, OWN_TEAM, "/carlos")).thenReturn(page);

            assertThat(controller.simulate(form, request, user, model)).isEqualTo(PAGE);

            assertThat(model.getAttribute("simulationModel")).isSameAs(page);
            logActionMock.verify(() -> LogAction.addLog(user, "simulate", "ohip file", null, null,
                    "provider_no=999998; dateBegin=2026-04-01; dateEnd=2026-04-30"));
            verifyNoInteractions(disks, reports);
        }
    }
}
