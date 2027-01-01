/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.billings.ca.on.assembler.BillingInrReportViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.assembler.InrBillingUpdateViewModelAssembler;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingInrCreationService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBatchBillingService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillPersister;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillingRecordService.Change;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrBillingRecordService;
import io.github.carlos_emr.carlos.billings.ca.on.service.InrClaimPersister;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static io.github.carlos_emr.carlos.billings.ca.on.web.PressedButton.press;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Presses the two buttons of the window that changes a row of the INR report. */
@DisplayName("Window for a row of the INR report")
@Tag("integration")
@Tag("billing")
class InrRowPageJspIntegrationTest {

    private static final InrBillingRecordService records = mock(InrBillingRecordService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        DemographicDao patients = mock(DemographicDao.class);
        Demographic patient = new Demographic();
        patient.setHin("9876543225");
        patient.setYearOfBirth("1985");
        patient.setMonthOfBirth("06");
        patient.setDateOfBirth("15");
        when(patients.getDemographicById(41)).thenReturn(patient);
        InrBillingController controller = new InrBillingController(mock(BillingInrReportViewModelAssembler.class),
                new InrBillingUpdateViewModelAssembler(patients), mock(BillingInrCreationService.class),
                mock(InrBatchBillingService.class), mock(InrBillPersister.class), mock(InrClaimPersister.class), records);
        server = JspRenderServer.builder(directory).grantRole("doctor", "x", rights)
                .controller(InrBillingController.class, () -> controller)
                .jsp("/WEB-INF/jsp/billing/CA/ON/inr/updateINRbilling.jsp",
                        "/WEB-INF/jsp/billing/CA/ON/inr/dbUpdateINRbilling.jsp")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void setUp() {
        reset(records);
    }

    @Test
    @DisplayName("should show the health number and the birth date without a space behind them")
    void shouldShowThePatient_withoutTrailingSpace() throws Exception {
        Document window = window();

        assertThat(window.select("[name=demo_hin]").attr("value")).isEqualTo("9876543225");
        assertThat(window.select("[name=demo_dob]").attr("value")).isEqualTo("19850615");
    }

    @Test
    void shouldChangeTheRow_whenUpdateIsPressed() throws Exception {
        String answer = press(server, window().selectFirst("[value=update]"), request -> { }).assertOk().body();

        verify(records).update(7, new Change("9876543225", "19850615", "A007A", "250"));
        verifyNoMoreInteractions(records);
        assertThat(answer).contains("data-start=\"billing.inrUpdateResult.close\"", "update Bill number 7")
                .doesNotContain("<script>");
    }

    @Test
    void shouldDeleteTheRow_whenDeleteIsPressed() throws Exception {
        String answer = press(server, window().selectFirst("[value=delete]"), request -> { }).assertOk().body();

        verify(records).delete(7);
        verifyNoMoreInteractions(records);
        assertThat(answer).contains("data-start=\"billing.inrUpdateResult.close\"", "delete Bill number 7")
                .doesNotContain("<script>");
    }

    @Test
    @DisplayName("should keep the window open and say what is wrong")
    void shouldSayWhatIsWrong_whenTheRowIsNotChanged() throws Exception {
        when(records.delete(7)).thenReturn(List.of("FAKE <problem>."));

        String answer = press(server, window().selectFirst("[value=delete]"), request -> { }).assertOk().body();

        assertThat(answer).contains("FAKE &lt;problem&gt;.")
                .doesNotContain("data-start=\"billing.inrUpdateResult.close\"");
    }

    private static Document window() throws Exception {
        return server.open("/billing/CA/ON/InrUpdateINRbilling").parameter("demono", "41").parameter("demo_name", "FAKE, Jane")
                .parameter("billinginr_no", "7").parameter("servicecode", "A007A").parameter("dxcode", "250")
                .render(request -> { }).assertOk().document();
    }
}
