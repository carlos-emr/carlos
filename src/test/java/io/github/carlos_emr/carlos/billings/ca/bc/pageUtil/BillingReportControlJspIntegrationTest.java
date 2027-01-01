/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.billing.CA.dao.BillingDetailDao;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.Billing;
import io.github.carlos_emr.carlos.test.web.FieldNames;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/** Renders the BC Billing Report and reads what it says about each invoice. */
@Tag("integration")
@Tag("billing")
@DisplayName("BC Billing Report lists")
class BillingReportControlJspIntegrationTest {

    private static final String CONTROL = "/WEB-INF/jsp/billing/CA/BC/billingReportControl.jsp";
    private static final String CENTER = "/WEB-INF/jsp/billing/CA/BC/billingReportCenter.jsp";

    private static final List<String> LISTS = List.of("Unbilled", "Billed, needs action", "Unsettled");

    private final BillingDao billings = mock(BillingDao.class);
    private final BcBillingReportViewModelAssembler assembler = new BcBillingReportViewModelAssembler(
            mock(ReportProviderDao.class), billings, mock(BillingDetailDao.class), mock(OscarAppointmentDao.class));

    /** A new WCB or ICBC invoice has the same status as an MSP one; only its billing type names the insurer. */
    @Test
    void shouldNameTheInsurerAndTheStatusInWords_forEveryInvoiceInTheBilledList(@TempDir Path tempDir) throws Exception {
        List<Billing> bills = new ArrayList<>();
        for (String[] bill : new String[][] {{"O", "MSP"}, {"O", "WCB"}, {"O", "ICBC"}, {"O", "Pri"}, {"O", null}, {"W", "WCB"},
                {"P", "Pri"}, {"A", "Pri"}, {"N", "MSP"}, {"H", "MSP"}, {"R", "MSP"}, {"F", "MSP"}, {"Z", "MSP"}, {"C", "MSP"},
                {"E", "MSP"}, {"X", "MSP"}, {"T", "MSP"}, {"q", "MSP"}}) {
            bills.add(bill(bills.size() + 1, bill[0], bill[1]));
        }
        when(billings.search_bill_history_daterange(eq("101"), any(Date.class), any(Date.class))).thenReturn(bills);

        Document page = report(tempDir, "billed");

        assertThat(page.select("table[border=2] tr td:nth-child(4)").eachText()).containsExactly(
                "Bill MSP (With Appt. Doctor)", "Bill WCB (With Appt. Doctor)", "Bill ICBC (With Appt. Doctor)",
                "Bill Patient (With Appt. Doctor)", "Bill MSP (With Appt. Doctor)", "Bill WCB (With Appt. Doctor)",
                "Bill Patient (With Appt. Doctor)", "Paid Private (With Appt. Doctor)", "Do Not Bill (With Appt. Doctor)",
                "Capitated Bill (With Appt. Doctor)", "Rejected (With Appt. Doctor)", "Refused (With Appt. Doctor)",
                "Held (With Appt. Doctor)", "Data Centre Changed (With Appt. Doctor)", "Paid With Explanation (With Appt. Doctor)",
                "Bad Debt (With Appt. Doctor)", "Transfer to Collection (With Appt. Doctor)", "q (With Appt. Doctor)");
        assertThat(page.select("table[border=2] a").eachAttr("title")).startsWith("Bill MSP", "Bill WCB", "Bill ICBC").endsWith("q");
    }

    @Test
    void shouldSayWhichInvoicesAreNotInTheBilledList_whenItIsOpened(@TempDir Path tempDir) throws Exception {
        Document page = report(tempDir, "billed");

        assertThat(page.text()).contains("Sent and settled invoices are not in this list.", "Unsettled", "Edit Invoices");
        assertThat(checkedChoice(page)).isEqualTo("Billed, needs action");
        assertThat(FieldNames.of(page, "input[name=reportAction]")).containsExactlyElementsOf(LISTS);
    }

    @Test
    void shouldOfferTheSentInvoices_whenUnsettledIsChosen(@TempDir Path tempDir) throws Exception {
        when(billings.search_unsettled_history_daterange(eq("101"), any(Date.class), any(Date.class)))
                .thenReturn(List.of(bill(7, "B", "MSP")));

        Document page = report(tempDir, "unsettled");

        assertThat(checkedChoice(page)).isEqualTo("Unsettled");
        assertThat(page.select("table[border=2] a").eachText()).containsExactly("7");
        // The page has a base address, so a "#" link that is followed would leave the report.
        assertThat(page.select("table[border=2] a").attr("data-on-click")).isEqualTo("open-window");
        assertThat(page.select("table[border=2] a").attr("href")).contains("/billing/CA/BC/billingView?billing_no=7");
    }

    @Test
    void shouldSayThatNothingWasFound_whenNoInvoiceIsUnsettled(@TempDir Path tempDir) throws Exception {
        Document page = report(tempDir, "unsettled");

        assertThat(page.select("table[border=2] td").eachText()).containsExactly("No results found");
    }

    @Test
    void shouldOfferTheSameLists_onTheReportCentre(@TempDir Path tempDir) throws Exception {
        try (JspRenderServer server = server(tempDir, CENTER)) {
            Document page = server.render(CENTER, request -> {
                request.getSession().setAttribute("userrole", "admin");
                request.setAttribute("billingReportControlModel", assembler.assembleControl(request));
            }).assertOk().document();

            assertThat(page.select("input[name=reportAction]").eachAttr("value")).containsExactly("unbilled", "billed", "unsettled");
            assertThat(FieldNames.of(page, "input[name=reportAction]")).containsExactlyElementsOf(LISTS);
        }
    }

    private Document report(Path tempDir, String action) throws Exception {
        try (JspRenderServer server = server(tempDir, CONTROL)) {
            return server.request(CONTROL).parameter("reportAction", action).parameter("providerview", "101")
                    .parameter("xml_vdate", "2026-04-01").parameter("xml_appointment_date", "2026-04-30")
                    .render(request -> {
                        request.getSession().setAttribute("userrole", "admin");
                        BcBillingReportControlViewModel control = assembler.assembleControl(request);
                        request.setAttribute("billingReportControlModel", control);
                        request.setAttribute("billingReportFragmentModel", assembler.assembleFragment(request, control));
                    }).assertOk().document();
        }
    }

    private JspRenderServer server(Path tempDir, String page) throws Exception {
        return JspRenderServer.builder(tempDir).jsp(page).grantRole("admin", "r").bean(BillingDao.class, billings)
                .bean(ReportProviderDao.class, mock(ReportProviderDao.class)).bean(BillingDetailDao.class, mock(BillingDetailDao.class))
                .bean(OscarAppointmentDao.class, mock(OscarAppointmentDao.class)).start();
    }

    /** The words beside the selected report. */
    private static String checkedChoice(Document page) {
        List<String> chosen = FieldNames.of(page, "input[name=reportAction][checked]");
        assertThat(chosen).hasSize(1);
        return chosen.getFirst();
    }

    private static Billing bill(int number, String status, String type) {
        Billing bill = new Billing();
        ReflectionTestUtils.setField(bill, "id", number);
        bill.setStatus(status);
        bill.setBillingtype(type);
        bill.setDemographicNo(1);
        bill.setDemographicName("FAKE-Patient,Report");
        bill.setProviderNo("101");
        bill.setApptProviderNo("101");
        bill.setBillingDate(new Date(0));
        bill.setBillingTime(new Date(0));
        return bill;
    }
}
