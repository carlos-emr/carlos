/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows.fee;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillPageViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillViewModel;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingNoteDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingStatusTypesDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingStatusTypes;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTransactionsViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillTypeFragmentViewModel;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.FeeRows;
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
import java.util.List;
import java.util.stream.Collectors;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
    private static final BillingStatusTypesDao STATUSES = mock(BillingStatusTypesDao.class);
    private static final ProviderDao PROVIDERS = mock(ProviderDao.class);
    private static final GstSettingsService GST = mock(GstSettingsService.class);
    private static final Billingmaster CLAIM = new Billingmaster();
    private static final Billing BILL = new Billing();
    private static final String[] STATUS_CODES = {"W", "O", "P", "N", "X", "T", "D"};
    private static AdjustBillLoader loader;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        CLAIM.setBillingmasterNo(41);
        CLAIM.setBillingNo(7);
        CLAIM.setBillingstatus("O");
        CLAIM.setBillAmount("50.00");
        CLAIM.setBillingUnit("1");
        CLAIM.setServiceDate("20260301");
        BILL.setDemographicNo(101);
        BILL.setCreator("999998");
        BILL.setProviderNo("999998");
        BILL.setBillingDate(new Date());
        BillingmasterDAO claims = mock(BillingmasterDAO.class);
        when(claims.getBillingmaster(anyString())).thenReturn(CLAIM);
        when(claims.getBillingmaster(anyInt())).thenReturn(CLAIM);
        when(claims.getBillingMasterByBillingMasterNo("41")).thenReturn(CLAIM);
        when(claims.getBilling(7)).thenReturn(BILL);
        when(STATUSES.findAll()).thenReturn(List.of(status('O', "Bill MSP - Not Submitted"), status('R', "Rejected")));
        loader = new AdjustBillLoader(mock(BillingDao.class), claims, mock(BillingNoteDao.class), null, STATUSES,
                null, PATIENTS, PROVIDERS, GST);
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "w")
                .file("/WEB-INF/jsp/billing/CA/BC/billTransactions.jsp", "")
                .bean(BillingmasterDAO.class, claims)
                .bean(DemographicDao.class, PATIENTS)
                .bean(ProviderDao.class, PROVIDERS)
                .bean(BillingDao.class, mock(BillingDao.class))
                .bean(BillingBCDao.class, mock(BillingBCDao.class))
                .bean(BillingServiceDao.class, FeeRows.with(fee(1, "FAKE1", "12.50", "2026-01-01"),
                        fee(2, "FAKE1", "19.00", "2026-03-02"), fee(3, "FAKE10", "99.00", "2025-01-01"),
                        fee(4, "AFAKE1", "40.00", "2020-01-01"), fee(5, "AFAKE1", "44.00", "2026-04-01")))
                .bean(BillRecipientsDao.class, mock(BillRecipientsDao.class))
                .bean(BillingHistoryDao.class, mock(BillingHistoryDao.class))
                .bean(BillingNoteDao.class, mock(BillingNoteDao.class))
                .bean(BillingStatusTypesDao.class, STATUSES)
                .bean(DiagnosticCodeDao.class, mock(DiagnosticCodeDao.class))
                .bean(GstSettingsService.class, GST)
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
        CLAIM.setBillingstatus("O");
        BILL.setBillingtype("MSP");
        CLAIM.setPhn(phn);
        CLAIM.setOinInsurerCode(insurer);
        CLAIM.setOinRegistrationNo(registration);

        Document page = adjustBill();
        assertThat(page.select("input[name=correctionVersion]").val()).isEqualTo(
                io.github.carlos_emr.carlos.billings.ca.service.LegacyBillingCorrectionVersion.bcAdjustment(BILL, CLAIM, "", ""));
        assertThat(page.select("td.bCellData:containsOwn(Health#)").text()).isEqualTo("Health# : " + expected);
    }

    @ParameterizedTest(name = "{0} claim with status [{1}]")
    @CsvSource({"MSP,O,Bill MSP - Not Submitted", "ICBC,O,Bill ICBC - Not Submitted", "ICBC,R,Rejected",
            "ICBC,I,Bill ICBC - Not Sent. Resubmit Bill puts it in the next Teleplan file.",
            "WCB,O,Bill WCB - Not Submitted", "WCB,R,Rejected"})
    void shouldNameTheBillingType_forEveryWaitingClaim(String type, String status, String expected) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        when(PATIENTS.getDemographic("101")).thenReturn(patient);
        BILL.setBillingtype(type);
        CLAIM.setBillingstatus(status);

        Document page = adjustBill();

        assertThat(page.select("#billtype").text()).isEqualTo(expected);
        assertThat(page.select("input[name=xml_status]").val()).isEqualTo(status);
    }

    /** The day of the service is 1 March 2026. */
    @ParameterizedTest(name = "{0} bill for {1}: {2}")
    @CsvSource({"MSP,FAKE1,12.50", "Pri,FAKE1,40.00", "Pri,AFAKE1,40.00", "MSP,FAKE10,99.00", "MSP,FAKE,0.00"})
    void shouldShowTheFeeOfExactlyThisCode_onTheDayOfTheService(String type, String code, String amount) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        when(PATIENTS.getDemographic("101")).thenReturn(patient);
        BILL.setBillingtype(type);
        CLAIM.setBillingstatus("O");
        CLAIM.setBillingCode(code);

        assertThat(adjustBill().select("#valueDisplay").text()).isEqualTo(amount);
    }

    /** Which buttons a claim has, and where each of them sends the page. */
    @ParameterizedTest(name = "claim with status [{0}]")
    @CsvSource({"O,saveBill Save resubmitBill Resubmit reprocessAndReSubmitBill ResubmitAndClose settleBill Settle",
            "S,submitButton ResubmitAndClose revertToPwe RevertToPaidWithExplanation"})
    void shouldSendThePage_toTheAddressOfTheButton(String status, String expected) throws Exception {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        when(PATIENTS.getDemographic("101")).thenReturn(patient);
        BILL.setBillingtype("MSP");
        CLAIM.setBillingstatus(status);

        Document page = adjustBill();

        String save = JspRenderServer.CONTEXT_PATH + "/billing/CA/BC/reprocessBill";
        Element form = page.selectFirst("form:has(input[name=correctionVersion])");
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("action")).isEqualTo(save + "Save");
        assertThat(form.select("button[type=submit]").stream().map(button -> button.id() + " "
                + (button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action")).substring(save.length()))
                .collect(Collectors.joining(" "))).isEqualTo(expected);
        assertThat(page.select("[name=submit], input[type=submit]")).isEmpty();
    }

    /** Enter in a field presses the first button of the form, also a hidden one. A disabled one does nothing. */
    @Test
    void shouldNotSendASettledClaim_withoutADebitRequest() throws Exception {
        when(PATIENTS.getDemographic("101")).thenReturn(new Demographic(101));
        BILL.setBillingtype("MSP");
        CLAIM.setBillingstatus("S");

        assertThat(adjustBill().select("#submitButton").hasAttr("disabled")).isTrue();
    }

    private static Document adjustBill() throws Exception {
        return server.request(PAGE).parameter("billingmaster_no", "99").render(request -> {
            AdjustBillViewModel adjust = new AdjustBillViewModel(CLAIM, BILL, "", "",
                    BillTransactionsViewModel.unauthorized(),
                    BillTypeFragmentViewModel.from(STATUSES, CLAIM.getBillingstatus(), STATUS_CODES));
            AdjustBillPageViewModel adjustPage = loader.details(adjust, null);
            request.setAttribute("adjust", adjust);
            request.setAttribute("adjustPage", adjustPage);
            request.setAttribute("billTransactions", adjust.billTransactions());
            request.setAttribute("billTypeFragment", adjust.billTypeFragment());
            if (!adjustPage.billTypeKey().isEmpty()) {
                request.setAttribute("billTypeKey", adjustPage.billTypeKey());
            }
            request.setAttribute("close", false);
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    private static BillingStatusTypes status(char code, String text) {
        BillingStatusTypes type = new BillingStatusTypes();
        type.setId(code);
        type.setDisplayNameExt(text);
        return type;
    }
}
