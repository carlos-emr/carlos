/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.SearchRefDocViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionRecordService.UnbillOutcome;
import io.github.carlos_emr.carlos.billings.ca.on.service.ClaimUnbillService;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReferralDoctorSuggestionLoader;
import io.github.carlos_emr.carlos.billings.ca.on.service.ReplacedBillRemovalService;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingOnHistoryViewModel;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.model.ProfessionalSpecialist;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("billing")
@DisplayName("The small windows of the Ontario billing pages")
class ClaimUnbillPagesJspIntegrationTest {

    private static final String PAGES = "/WEB-INF/jsp/billing/CA/ON/";

    @TempDir
    static Path directory;
    private static final ClaimUnbillService bills = mock(ClaimUnbillService.class);
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        ProfessionalSpecialist doctor = new ProfessionalSpecialist();
        doctor.setReferralNo("123456");
        doctor.setLastName("FAKE-<O'Neil>");
        doctor.setFirstName("FAKE-Ann");
        ProfessionalSpecialistDao doctors = mock(ProfessionalSpecialistDao.class);
        when(doctors.findByLastName("FAKE")).thenReturn(List.of(doctor));
        var unbill = new ClaimUnbillController(bills, mock(ReplacedBillRemovalService.class));
        var search = new ReferralDoctorSearchController(new SearchRefDocViewModelAssembler(doctors),
                mock(ReferralDoctorSuggestionLoader.class));
        server = JspRenderServer.builder(directory).grantRole("doctor", "x", rights)
                .controller(ClaimUnbillController.class, () -> unbill)
                .controller(ReferralDoctorSearchController.class, () -> search)
                .jsp(PAGES + "billingDeleteNoAppt.jsp", PAGES + "billingDeleteWithoutNo.jsp",
                        PAGES + "billingCannotDelete.jsp", PAGES + "searchRefDoc.jsp", PAGES + "billingONHistory.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource({"DELETED, Successful deletion of a billing record.",
            "REFUSED_BILLED_OR_SETTLED, 'Sorry, cannot delete billed items.'",
            "NOT_FOUND, Unable to delete billing record."})
    void shouldSayWhatBecameOfTheBill_afterUnbill(UnbillOutcome outcome, String text) throws Exception {
        when(bills.unbill(anyInt(), anyInt(), any())).thenReturn(outcome);

        assertThat(server.open("/billing/CA/ON/BillingDeleteNoAppt").post().parameter("billing_no", "42")
                .parameter("demographic_no", "985562")
                .render(request -> { }).assertOk().document().select("h1").text()).isEqualTo(text);
    }

    @ParameterizedTest
    @CsvSource({"DELETED, Successfully removed billing record.",
            "REFUSED_BILLED_OR_SETTLED, 'Sorry, cannot delete billed items.'",
            "NOT_FOUND, Unable to delete billing record."})
    void shouldSayWhatBecameOfTheAppointment_afterUnbill(UnbillOutcome outcome, String text) throws Exception {
        when(bills.unbillAppointment(anyInt(), any(), any())).thenReturn(outcome);

        assertThat(server.open("/billing/CA/ON/BillingDeleteWithoutNo").post().parameter("appointment_no", "456")
                .render(request -> { }).assertOk().document().select("h1").text()).isEqualTo(text);
    }

    @Test
    void shouldSendTheClaimAndThePatientOfThePage_forUnbillInTheHistory() throws Exception {
        var claim = new BillingOnHistoryViewModel.HistoryRow("42", "FAKE, Doctor", "2026-04-09", "HCP", "A007A", "250", "",
                false, "33.70", "O", true, true);
        var history = BillingOnHistoryViewModel.builder().demographicNo("985562").patientDisplayName("FAKE, Patient")
                .rows(List.of(claim)).build();

        var page = server.render(PAGES + "billingONHistory.jsp", request -> request.setAttribute("historyModel", history))
                .assertOk().document();

        assertThat(page.select("#billingHistoryTable button:containsOwn(Unbill)").attr("data-on-click"))
                .isEqualTo("billing.history.unbill");
        assertThat(page.select("#billingHistoryTable button:containsOwn(Unbill)").attr("data-billing-no"))
                .isEqualTo("42");
        var container = page.selectFirst("[data-start=billing.history]");
        assertThat(container).isNotNull();
        assertThat(container.attr("data-unbill-address"))
                .isEqualTo("/carlos/billing/CA/ON/BillingDeleteNoAppt");
        assertThat(container.attr("data-demographic-no")).isEqualTo("985562");
    }

    @Test
    void shouldListTheDoctorsAndFillTheCallingPage_inTheSearchWindow() throws Exception {
        var page = server.open("/billing/CA/ON/ViewSearchRefDoc").parameter("keyword", "FAKE")
                .parameter("param", "document.forms[0].elements['rdohip'].value")
                .parameter("param2", "document.forms[0].elements['rd'].value").render(request -> { }).assertOk().document();

        assertThat(page.select("#tblDocs tbody tr")).singleElement().satisfies(row -> {
            assertThat(row.select("td").eachText()).startsWith("123456", "FAKE-<O'Neil>", "FAKE-Ann");
            assertThat(row.attr("onclick")).isEmpty();
            assertThat(row.attr("data-on-click")).isEqualTo("billing.searchRefDoc.pick");
            assertThat(row.attr("data-referral-no")).isEqualTo("123456");
            assertThat(row.attr("data-two-field-name")).isEqualTo("FAKE-<O'Neil>,FAKE-Ann");
        });
        assertThat(page.expectFirst("[data-start=billing.searchRefDoc]").attr("data-settings"))
                .contains("\"showTypeInData2\":true")
                .contains("\"fieldId\":\"rdohip\"")
                .contains("\"fieldId\":\"rd\"");
    }
}
