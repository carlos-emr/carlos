/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.service.GstSettingsService;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.entities.Billingmaster;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.Date;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Renders BC Adjust Bill, whose header shows the health number the claim is sent with. */
@Tag("integration")
@Tag("billing")
class AdjustBillJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/adjustBill.jsp";

    @TempDir
    static Path directory;
    private static final DemographicDao PATIENTS = mock(DemographicDao.class);
    private static final Billingmaster CLAIM = new Billingmaster();
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        CLAIM.setBillingmasterNo(41);
        CLAIM.setBillingNo(7);
        CLAIM.setBillingstatus("O");
        CLAIM.setBillAmount("50.00");
        CLAIM.setBillingUnit("1");
        CLAIM.setServiceDate("20260301");
        Billing bill = new Billing();
        bill.setDemographicNo(101);
        bill.setBillingtype("MSP");
        bill.setCreator("999998");
        bill.setProviderNo("999998");
        bill.setBillingDate(new Date());
        BillingmasterDAO claims = mock(BillingmasterDAO.class);
        when(claims.getBillingmaster(anyString())).thenReturn(CLAIM);
        when(claims.getBillingmaster(anyInt())).thenReturn(CLAIM);
        when(claims.getBillingMasterByBillingMasterNo("41")).thenReturn(CLAIM);
        when(claims.getBilling(7)).thenReturn(bill);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "w")
                .file("/WEB-INF/jsp/billing/CA/BC/billTransactions.jsp", "")
                .bean(BillingmasterDAO.class, claims)
                .bean(DemographicDao.class, PATIENTS)
                .bean(ProviderDao.class, mock(ProviderDao.class))
                .bean(BillingDao.class, mock(BillingDao.class))
                .bean(BillingBCDao.class, mock(BillingBCDao.class))
                .bean(BillingServiceDao.class, mock(BillingServiceDao.class))
                .bean(BillRecipientsDao.class, mock(BillRecipientsDao.class))
                .bean(BillingHistoryDao.class, mock(BillingHistoryDao.class))
                .bean(BillingNoteDao.class, mock(BillingNoteDao.class))
                .bean(BillingStatusTypesDao.class, mock(BillingStatusTypesDao.class))
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .bean(GstSettingsService.class, mock(GstSettingsService.class))
                .bean(TeleplanC12Dao.class, mock(TeleplanC12Dao.class))
                .bean(TeleplanS00Dao.class, mock(TeleplanS00Dao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest(name = "card type [{0}], number [{1}], billed as [{2}] with [{3}] or [{4}]")
    @CsvSource(value = {"NULL,9411800006,'',9411800006,'',9411800006 Type", "'',9411800006,'',9411800006,'',9411800006 Type",
            "BC,9411800006,'',9411800006,'',9411800006 Type BC", "AB,123456789,AB,000000000,123456789,123456789 Type AB",
            "'',123456789,AB,000000000,123456789,123456789 Type AB", "NULL,NULL,AB,000000000,123456789,123456789 Type AB"},
            nullValues = "NULL")
    void shouldShowTheNumberTheClaimIsSentWith_forEveryCardType(String cardType, String chartNumber, String insurer,
            String phn, String registration, String expected) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setHcType(cardType);
        patient.setHin(chartNumber);
        when(PATIENTS.getDemographic("101")).thenReturn(patient);
        CLAIM.setPhn(phn);
        CLAIM.setOinInsurerCode(insurer);
        CLAIM.setOinRegistrationNo(registration);

        String shown = server.request(PAGE).parameter("billingmaster_no", "41").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document().select("td.bCellData:containsOwn(Health#)").text();

        assertThat(shown).isEqualTo("Health# : " + expected);
    }
}
