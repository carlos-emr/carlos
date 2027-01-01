/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.BillingHistory;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillFixture;
import io.github.carlos_emr.carlos.billings.ca.bc.privateBilling.BcPayeeAndClinicDisplayResolver;
import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.model.BillingPaymentType;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders the receipt of a BC private bill of $100.00 from the page itself. */
@DisplayName("BC private receipt: what it prints")
@Tag("integration")
@Tag("billing")
class BillReceiptContentJspIntegrationTest {
    private static final String RECEIPT = "/WEB-INF/jsp/billing/CA/BC/billReceipt.jsp";
    private static final int LINE = 9040;

    @TempDir
    static Path directory;
    private static final BillingHistoryDao PAYMENTS = mock(BillingHistoryDao.class);
    private static final ClinicDAO CLINICS = mock(ClinicDAO.class);
    private static final BcPayeeAndClinicDisplayResolver RESOLVER = mock(BcPayeeAndClinicDisplayResolver.class);
    private static final Clinic CLINIC = new Clinic();
    private static JspRenderServer server;
    private Demographic patient;

    @BeforeAll
    static void startServer() throws Exception {
        CLINIC.setId(1);
        when(CLINICS.getClinic()).thenReturn(CLINIC);
        server = JspRenderServer.builder(directory).jsp(RECEIPT).grantRole("doctor", "w").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeABill() {
        patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("FAKE-Lastname");
        patient.setFirstName("FAKE-First");
        patient.setAddress("1 FAKE Street");
        patient.setCity("Victoria");
        patient.setProvince("BC");
        patient.setPostal("V8W 1A1");
        patient.setSex("F");
        when(PAYMENTS.findByBillingMasterNo(LINE)).thenReturn(List.of());
        CLINIC.setClinicDelimPhone("604-555-0100|604-555-0101");
        CLINIC.setClinicDelimFax("604-555-0102");
    }

    @Test
    void shouldPrintTheProvinceSymbol_whenThePatientHasTheCodeOfTheProvinceList() throws Exception {
        patient.setProvince("CA-BC");

        assertThat(receipt().select("div:containsOwn(1 FAKE Street)").text())
                .isEqualTo("1 FAKE Street Victoria, BC V8W 1A1");
    }

    @Test
    void shouldTakeAPostalCode_whenItIsTypedWithItsSpace() throws Exception {
        assertThat(receipt().select("input[name=recipientPostal]").attr("maxlength")).isEqualTo("7");
    }

    @Test
    void shouldNameThePostalCodeBox_forAScreenReader() throws Exception {
        assertThat(FieldNames.of(receipt(), "input[name=recipientPostal]")).containsExactly("Postal:");
    }

    @Test
    void shouldPrintStoredTextAsText_whenItHoldsMarkup() throws Exception {
        patient.setProvince("<SCRIPT SRC=//AB.CD>");
        patient.setSex("<");
        CLINIC.setClinicDelimPhone("<u>PH</u>|604-555-0101");
        CLINIC.setClinicDelimFax("<u>FX</u>");
        BcBillFixture bill = new BcBillFixture(40, patient).line(LINE, "<u>CD</u>", 100);
        bill.claim.setDxCode1("<u>1");
        bill.claim.setDxCode2("<u>2");
        bill.claim.setDxCode3("<u>3");

        Document page = receipt(bill);

        assertThat(page.select("u, script[src*=AB.CD]")).isEmpty();
        assertThat(page.body().text()).contains("Victoria, <SCRIPT SRC=//AB.CD> V8W 1A1", "Gender: <",
                "Telephone: <u>PH</u>", "Fax: <u>FX</u>", "<u>CD</u>", "<u>1 <u>2 <u>3");
    }

    @Test
    void shouldTakeAdjustmentsOffTheBalance_andShowThemApartFromPayments() throws Exception {
        history(history("30.00", 1, "CASH"), history("20.00", 10, "INT. ADJ."));

        Document page = receipt();

        assertThat(amount(page, "Payments:")).isEqualTo("30.00");
        assertThat(amount(page, "Adjustments:")).isEqualTo("20.00");
        assertThat(amount(page, "Balance")).isEqualTo("50.00");
        assertThat(amount(page, "Adjustment")).isEqualTo("-20.00");
    }

    @Test
    void shouldAskForMore_whenTheAdjustmentIsADebit() throws Exception {
        history(history("-50.00", 10, "INT. ADJ."));

        Document page = receipt();

        assertThat(amount(page, "Refunds:")).isEqualTo("0.00");
        assertThat(amount(page, "Balance")).isEqualTo("150.00");
    }

    @Test
    void shouldNotMentionAdjustments_whenTheBillHasNone() throws Exception {
        history(history("100.00", 2, "CHEQUE"), history("0.0", 10, "INT. ADJ."));

        Document page = receipt();

        assertThat(page.body().text()).doesNotContain("Adjustment");
        assertThat(amount(page, "Balance")).isEqualTo("0.00");
    }

    @Test
    void shouldPrintTheAmountsLikeInCanada_whateverTheLanguageOfTheServerIs() throws Exception {
        history(history("30.00", 1, "CASH"));
        Locale server = Locale.getDefault();
        try {
            Locale.setDefault(Locale.FRENCH);

            Document page = receipt();

            assertThat(amount(page, "Total:")).isEqualTo("100.00");
            assertThat(amount(page, "Payments:")).isEqualTo("30.00");
            assertThat(amount(page, "Balance")).isEqualTo("70.00");
            assertThat(page.text()).doesNotContain("\u00a4");
        } finally {
            Locale.setDefault(server);
        }
    }

    private static void history(Object[]... rows) {
        when(PAYMENTS.findByBillingMasterNo(LINE)).thenReturn(List.of(rows));
    }

    private static Object[] history(String amount, int typeId, String typeName) {
        BillingHistory entry = new BillingHistory();
        entry.setId(typeId);
        entry.setBillingMasterNo(LINE);
        entry.setAmountReceived(amount);
        entry.setPaymentTypeId(typeId);
        entry.setCreationDate(new java.util.Date(0));
        BillingPaymentType type = new BillingPaymentType();
        type.setId(typeId);
        type.setPaymentType(typeName);
        return new Object[]{entry, type};
    }

    /** The amount beside a label below the lines of the bill. */
    private static String amount(Document page, String label) {
        Elements rows = page.select(
                "tr:has(> td:matchesOwn(^" + label + "$)), tr:has(> td > div > strong:matchesOwn(^" + label + "$))");
        return rows.isEmpty() ? "no such line" : rows.last().select("> td").last().text().replaceAll("[^0-9.-]", "");
    }

    private Document receipt() throws Exception {
        return receipt(new BcBillFixture(40, patient).line(LINE, "AFAKE1", 100));
    }

    private static Document receipt(BcBillFixture bill) throws Exception {
        var viewModel = bill.stored();
        var receiptPage = new BcBillReceiptViewModelAssembler(PAYMENTS, CLINICS, RESOLVER).assemble(viewModel);
        return server.request(RECEIPT).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("billView", viewModel);
            request.setAttribute("receiptPage", receiptPage);
        }).assertOk().document();
    }
}
