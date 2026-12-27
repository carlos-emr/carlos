/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPayeeAndClinicDisplayResolver;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.BillingService;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the review of a BC bill before it is saved and the receipt of a private bill. GST is added to the amount of
 * a taxable service and is not stored apart from it, so both pages have to say that it is included.
 */
@DisplayName("BC bills say that GST is in their amounts")
@Tag("integration")
@Tag("billing")
class BcPrivateBillGstNoteJspIntegrationTest {

    private static final String REVIEW = "/WEB-INF/jsp/billing/CA/BC/billingCreated.jsp";
    private static final String RECEIPT = "/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("FAKE-Lastname");
        patient.setFirstName("FAKE-First");
        DemographicManager patients = mock(DemographicManager.class);
        when(patients.getDemographic(any(), anyString())).thenReturn(patient);
        when(patients.getDemographic(any(), anyInt())).thenReturn(patient);
        BillingService taxable = new BillingService();
        taxable.setServiceCode("AFAKE1");
        taxable.setDescription("FAKE taxable service");
        taxable.setValue("80.00");
        taxable.setGstFlag(true);
        BillingServiceDao services = mock(BillingServiceDao.class);
        when(services.findByServiceCodes(any())).thenReturn(List.of(taxable));
        when(services.findByServiceCode("AFAKE1")).thenReturn(List.of(taxable));
        GstSettingsService gst = mock(GstSettingsService.class);
        when(gst.getCurrentPercent()).thenReturn(new BigDecimal("5"));
        ClinicDAO clinics = mock(ClinicDAO.class);
        Clinic clinic = new Clinic();
        clinic.setId(1);
        when(clinics.getClinic()).thenReturn(clinic);
        // The saved bill: GST is in its amount, and nothing on it says so.
        Billing bill = new Billing();
        bill.setBillingtype("Pri");
        BillingDao bills = mock(BillingDao.class);
        when(bills.find(Integer.valueOf(40))).thenReturn(bill);
        Billingmaster line = new Billingmaster();
        line.setBillingmasterNo(9040);
        line.setBillingNo(40);
        line.setBillingCode("AFAKE1");
        line.setBillingUnit("1");
        line.setBillAmount("84.00");
        BillingmasterDAO lines = mock(BillingmasterDAO.class);
        when(lines.getBillingmasterByBillingNo(40)).thenReturn(List.of(line));
        server = JspRenderServer.builder(directory).jsp(REVIEW, RECEIPT).grantRole("doctor", "w")
                .bean(BillingDao.class, bills)
                .bean(BillingmasterDAO.class, lines)
                .bean(DemographicManager.class, patients)
                .bean(DemographicCustDao.class, mock(DemographicCustDao.class))
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .bean(BillingreferralDao.class, mock(BillingreferralDao.class))
                .bean(BillingHistoryDao.class, mock(BillingHistoryDao.class))
                .bean(BillingPaymentTypeDao.class, mock(BillingPaymentTypeDao.class))
                .bean(BillingServiceDao.class, services)
                .bean(GstSettingsService.class, gst)
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(ClinicDAO.class, clinics)
                .bean(BcPayeeAndClinicDisplayResolver.class, mock(BcPayeeAndClinicDisplayResolver.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldSayThatTotalsIncludeGst_whenAPrivateBillIsReviewed() throws Exception {
        Document page = review("Pri");

        assertThat(page.select("tr:has(> th:containsOwn(Total:))").text()).isEqualTo("Total: 84.00");
        assertThat(page.body().text()).contains("Totals include GST where applicable.");
    }

    @Test
    void shouldNotMentionGst_whenAnInsurerPays() throws Exception {
        assertThat(review("MSP").body().text()).doesNotContain("GST");
    }

    @Test
    void shouldSayThatAmountsIncludeGst_onThePrivateReceipt() throws Exception {
        Document page = server.request(RECEIPT).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            BillingViewBean bill = new BillingViewBean();
            bill.setPatientNo("101");
            bill.setBillingNo("40");
            bill.setBillItem(new BillingBillingManager().getBillView("40"));
            request.setAttribute("billingViewBean", bill);
        }).assertOk().document();

        assertThat(page.select("tr:has(> td:containsOwn(Total:))").text()).endsWith("84.00");
        assertThat(page.body().text()).contains("Amounts include GST where applicable.");
    }

    private static Document review(String billingType) throws Exception {
        return server.request(REVIEW).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            BillingSessionBean bill = new BillingSessionBean();
            bill.setPatientNo("101");
            bill.setBillingType(billingType);
            ArrayList<BillingBillingManager.BillingItem> lines = taxableLine(billingType);
            bill.setBillItem(lines);
            bill.setGrandtotal(new BillingBillingManager().getGrandTotal(lines));
            BcBillStaging.open(request, bill);
            request.setAttribute("billingSessionBean", bill);
        }).assertOk().document();
    }

    private static ArrayList<BillingBillingManager.BillingItem> taxableLine(String billingType) {
        BillingBillingManager manager = new BillingBillingManager();
        manager.setBillTtype(billingType);
        ArrayList<BillingBillingManager.BillingItem> lines =
                manager.getDups2(new String[0], "AFAKE1", "", "", "1", "", "");
        manager.getGrandTotal(lines);
        return lines;
    }
}
