/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingCalendarPopupViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOhipSimulationViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnMriViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnNewReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingOnPaymentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportControlViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingReportFragmentViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingOnDiskService;
import io.github.carlos_emr.carlos.billings.ca.on.service.OhipReportGenerationService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOhipSimulationViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnNewReportViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportControlViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportFragmentViewModel;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static io.github.carlos_emr.carlos.billings.ca.on.web.PressedButton.press;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The forms of the billing reports, the simulation and the calendar lead to addresses that exist and take their fields. */
@DisplayName("Pages of the Ontario billing reports")
@Tag("integration")
@Tag("billing")
class BillingReportPagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/billing/CA/ON/";
    private static final String SIMULATION = "/billing/CA/ON/ViewBillingOHIPsimulation";

    private static final BillingOhipSimulationViewModelAssembler simulations = mock(BillingOhipSimulationViewModelAssembler.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        ReportProviderDao providers = mock(ReportProviderDao.class);
        when(providers.search_reportprovider("billingreport"))
                .thenReturn(List.of(new ReporterRow("999998", "FAKE-First", "FAKE-Last", "A")));
        var newReports = mock(BillingOnNewReportViewModelAssembler.class);
        when(newReports.assemble(any(), any())).thenAnswer(call -> newReport(call.getArgument(0)));
        var choices = mock(BillingReportControlViewModelAssembler.class);
        when(choices.assemble(any(), any())).thenAnswer(call -> {
            HttpServletRequest request = call.getArgument(0);
            return BillingReportControlViewModel.builder().reportAction(request.getParameter("reportAction"))
                    .xmlVdate(request.getParameter("xml_vdate")).curYear(2026).curMonth(4).build();
        });
        var fragments = mock(BillingReportFragmentViewModelAssembler.class);
        when(fragments.assemble(any(), any(), any())).thenReturn(BillingReportFragmentViewModel.builder().build());
        when(simulations.assemble(any(), any())).thenReturn(simulation().build());
        when(simulations.simulate(any(), any(), any(), any())).thenReturn(simulation().summaryView(true).build());

        var reports = new BillingReportController(rights, providers, newReports, choices, fragments,
                mock(BillingOnPaymentViewModelAssembler.class));
        var calendar = new BillingCalendarController(new BillingCalendarPopupViewModelAssembler());
        var claimFiles = new OhipClaimFileController(mock(BillingOnMriViewModelAssembler.class),
                mock(BillingOnDiskService.class), mock(OhipReportGenerationService.class), simulations, rights);
        server = JspRenderServer.builder(directory).grantRole("receptionist", "x", rights) // A doctor is sent on to the new report.
                .controller(BillingReportController.class, () -> reports)
                .controller(BillingCalendarController.class, () -> calendar)
                .controller(OhipClaimFileController.class, () -> claimFiles)
                .jsp(PAGES + "billingReportCenter.jsp", PAGES + "billingReportControl.jsp", PAGES + "billingONNewReport.jsp",
                        PAGES + "billingCalendarPopup.jsp", PAGES + "billingOHIPsimulation.jsp")
                .start();
    }

    private static BillingOnNewReportViewModel newReport(HttpServletRequest request) {
        String kind = request.getParameter("reportAction");
        var report = BillingOnNewReportViewModel.builder().reportAction(kind == null ? "unbilled" : kind)
                .xmlVdate("2026-04-01").xmlAppointmentDate("2026-04-30")
                .providerOptions(List.of(new BillingOnNewReportViewModel.ProviderOption("999998", "FAKE-Last", "FAKE-First")))
                .columnHeaders(List.of("PATIENT"));
        return kind == null ? report.build()
                : report.rows(List.of(new BillingOnNewReportViewModel.ReportRow(Map.of("PATIENT",
                        BillingOnNewReportViewModel.ReportCell.text("FAKE-<Jones>"))))).build();
    }

    private static BillingOhipSimulationViewModel.Builder simulation() {
        return BillingOhipSimulationViewModel.builder().billCenter("G").nowDate("2026-05-02").startDate("2026-04-01")
                .endDate("2026-04-30")
                .providers(List.of(new BillingOhipSimulationViewModel.ProviderOption("999998", "FAKE-Last", "FAKE-First")));
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldLeadToTheChosenReport_fromTheReportCenter() throws Exception {
        Document center = server.open("/billing/CA/ON/ViewBillingReportCenter").render(request -> { }).assertOk().document();
        assertThat(center.select("select[name=providerview] option").eachText()).containsExactly("FAKE-Last, FAKE-First");

        Document report = press(server, center.selectFirst("input[value=Create Report]"), request -> { }).assertOk().document();

        assertThat(report.selectFirst("input[name=reportAction][checked]").val()).isEqualTo("unbilled");
        assertThat(report.html()).contains("/billing/CA/ON/ViewBillingCalendarPopup?type=admission");
    }

    @Test
    void shouldShowTheRows_afterCreateReport() throws Exception {
        Document empty = server.open("/billing/CA/ON/ViewBillingONNewReport").render(request -> { }).assertOk().document();
        assertThat(empty.select("#reportTbl tbody tr")).isEmpty();

        Document report = press(server, empty.selectFirst("input[value=Create Report]"), request -> { }).assertOk().document();

        assertThat(report.select("#reportTbl tbody td").eachText()).containsExactly("FAKE-<Jones>");
    }

    @Test
    void shouldSendTheFormOfTheSimulation_toTheAddressOfItsReport() throws Exception {
        Document empty = server.open(SIMULATION).render(request -> { }).assertOk().document();
        Element form = empty.getElementById("serviceform");
        assertThat(form.attr("action")).endsWith(SIMULATION + "Report");
        assertThat(form.select("[name=submit]")).isEmpty();
        assertThat(form.selectFirst("button[type=submit]").hasAttr("disabled")).isFalse();

        var sent = server.open(form.attr("action").substring(JspRenderServer.CONTEXT_PATH.length()));
        form.select("input[name]").stream().filter(field -> !"checkbox".equals(field.attr("type")))
                .forEach(field -> sent.parameter(field.attr("name"), field.val()));
        Document report = sent.parameter("providers", form.selectFirst("option[selected]").val()).parameter("summaryView", "on")
                .render(request -> { }).assertOk().document();

        ArgumentCaptor<OhipSimulationForm> read = ArgumentCaptor.forClass(OhipSimulationForm.class);
        verify(simulations).simulate(read.capture(), any(), any(), eq(JspRenderServer.CONTEXT_PATH));
        assertThat(read.getValue())
                .isEqualTo(new OhipSimulationForm("999998", "2026-04-01", "2026-04-30", "2026-05-02", "on"));
        assertThat(report.getElementById("summaryView").hasAttr("checked")).isTrue();
    }

    @Test
    void shouldRefuseTheOldWayToAskForTheReport_atTheAddressOfTheForm() throws Exception {
        assertThat(server.open(SIMULATION).parameter("submit", "Create Report").render(request -> { }).status()).isEqualTo(400);
    }

    @Test
    void shouldLeadToTheNextMonth_fromTheCalendar() throws Exception {
        String calendar = "/billing/CA/ON/ViewBillingCalendarPopup";
        Document december = server.open(calendar).parameter("year", "2026").parameter("month", "12").parameter("delta", "0")
                .parameter("type", "end").render(request -> { }).assertOk().document();

        assertThat(december.selectFirst("span.title").text()).isEqualTo("2026-12");
        assertThat(december.select("a[data-on-click=billing.calendarPopup.pick][data-year=2026][data-month=12]")).hasSize(31);
        assertThat(december.select("a[href]").eachAttr("href"))
                .contains(JspRenderServer.CONTEXT_PATH + calendar + "?year=2026&month=12&delta=1&type=end");
    }
}
