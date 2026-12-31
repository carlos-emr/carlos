/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicLocationDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import jakarta.servlet.http.HttpSession;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Renders BC Billing Correction, whose submit stores the health number the page filled in. */
@Tag("integration")
@Tag("billing")
class BcBillingCorrectionJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/billingCorrection.jsp";
    private static final String CHECK = "/WEB-INF/jsp/billing/CA/BC/billingCorrectionValid.jsp";

    @TempDir
    static Path directory;
    private static final DemographicDao PATIENTS = mock(DemographicDao.class);
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Billing bill = new Billing();
        bill.setDemographicNo(101);
        BillingDao bills = mock(BillingDao.class);
        when(bills.find((Object) 40)).thenReturn(bill);
        server = JspRenderServer.builder(directory).jsp(PAGE, CHECK).grantRole("doctor", "w")
                .bean(BillingDao.class, bills)
                .bean(BillingServiceDao.class, FeeRows.schedule())
                .bean(DemographicDao.class, PATIENTS)
                .bean(BillingDetailDao.class, mock(BillingDetailDao.class))
                .bean(ClinicLocationDao.class, mock(ClinicLocationDao.class))
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @CsvSource(value = {"BC,9000000001,NULL,9000000001", "BC,9000000001,66,9000000001",
            "ON,9000000001,AB,9000000001AB", "NULL,NULL,NULL,''"}, nullValues = "NULL")
    void shouldIncludeVersionOnlyForOtherInsurer_whenRenderingCard(String province, String hin, String version, String shown)
            throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setHcType(province);
        patient.setHin(hin);
        patient.setVer(version);
        when(PATIENTS.getDemographic("101")).thenReturn(patient);

        Document page = server.request(PAGE).parameter("billing_no", "40").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute(ViewBillingCorrection2Action.INVOICE_NUMBER_ATTRIBUTE, 40);
        }).assertOk().document();

        assertThat(page.select("input[name=hin], input[name=xml_hin]").eachAttr("value"))
                .containsExactly(shown, shown);
    }

    @ParameterizedTest(name = "private: {0}, day {1}")
    @CsvSource({"false,2026-05-31,1000", "false,2026-12-01,1200", "true,2026-02-28,2000", "true,2026-12-01,2500"})
    void shouldChargeTheFeeOfTheDay_forALineWithoutAnAmount(boolean privateBill, String day, String cents) throws Exception {
        List<HttpSession> session = new ArrayList<>();
        var answer = server.request(CHECK).parameter("xml_billing_no", "40").parameter("xml_appointment_date", day)
                .parameter("servicecode0", "00100").parameter("billingunit0", "1").parameter("billingamount0", "")
                .render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute(ViewBillingCorrectionValid2Action.ROW_STATE_ATTRIBUTE, "fake-state");
            request.setAttribute("privateBill", privateBill);
            session.add(request.getSession());
        });

        assertThat(answer.header("Location").orElseThrow()).contains("/billing/CA/BC/ViewBillingCorrectionReview?");
        var staged = (Map<?, ?>) session.getFirst().getAttribute(BcCorrectionStaging.class.getName() + ".corrections");
        assertThat(staged.values()).singleElement()
                .extracting(correction -> ((BcCorrectionStaging.StagedCorrection) correction).data().getTotal())
                .isEqualTo(cents);
    }
}
