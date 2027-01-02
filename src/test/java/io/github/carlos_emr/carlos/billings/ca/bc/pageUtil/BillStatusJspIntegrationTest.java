/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billing.CA.BillingPatientNameLoader;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.AdjustBillController;
import io.github.carlos_emr.carlos.billings.ca.bc.adjust.BillStatusViewModelAssembler;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillRecipientsDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.BillingHistoryDao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanC12Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.commn.dao.BillingDao;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Renders BC Bill Status after its mass edit. */
@Tag("integration")
@Tag("billing")
class BillStatusJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/billStatus.jsp";
    private static final String BATCH_NOTICE = "None of the selected bills were saved. Correct the problem and try again.";

    @TempDir
    static Path directory;
    private static final BillingDao BILLS = mock(BillingDao.class);
    private static final ReportProviderDao REPORT_PROVIDERS = mock(ReportProviderDao.class);
    private static BillStatusViewModelAssembler assembler;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        assembler = new BillStatusViewModelAssembler(REPORT_PROVIDERS,
                mock(BillingPatientNameLoader.class), mock(SecurityInfoManager.class));
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "r")
                .bean(BillingmasterDAO.class, mock(BillingmasterDAO.class))
                .bean(BillingDao.class, BILLS)
                .bean(BillRecipientsDao.class, mock(BillRecipientsDao.class))
                .bean(BillingHistoryDao.class, mock(BillingHistoryDao.class))
                .bean(ReportProviderDao.class, REPORT_PROVIDERS)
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

    @Test
    void shouldNameTheBillsThatWereNotSaved_withTheReason() throws Exception {
        assertThat(alerts(Map.of("9554601", "billing.billingCorrection.alert.validServiceDate"))).containsExactly(
                BATCH_NOTICE + " Not saved: invoice 9554601. Enter the billing date as year, month and day, for example 20260131.");
        assertThat(alerts(Map.of("9554602", "error.refusal.healthNumberMissing"))).singleElement().asString()
                .startsWith(BATCH_NOTICE + " Not saved: invoice 9554602. The chart names another province");
        assertThat(alerts(Map.of("9554603", "billing.billingCorrection.alert.wcbForm"))).singleElement().asString()
                .startsWith(BATCH_NOTICE + " Not saved: invoice 9554603. A WorkSafeBC claim needs one WCB form for this patient");
    }

    /** Each button has an address of its own, and the claims are sent in the body. */
    @Test
    void shouldSendTheTickedClaims_toTheAddressOfTheButton() throws Exception {
        Document page = notSubmitted();

        Element form = page.selectFirst("form:has(#settleButton)");
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/billing/CA/BC/reprocessBillResubmitSelected");
        assertThat(form.select("#settleButton").attr("formaction"))
                .isEqualTo(JspRenderServer.CONTEXT_PATH + "/billing/CA/BC/reprocessBillSettleSelected");
        assertThat(page.select("[name=submitOperation]")).isEmpty();
    }

    @Test
    void shouldShowNoNotice_whenEveryBillWasSaved() throws Exception {
        assertThat(alerts(Map.of())).isEmpty();
        assertThat(alerts(null)).isEmpty();
    }

    /** An ICBC claim that an older version set aside (I) is not in the Teleplan file, so it must not look like one that waits. */
    @Test
    void shouldTellTheUnsentIcbcClaimsFromTheWaitingOnes_whenBothAreNotSubmitted() throws Exception {
        when(BILLS.findByManyThings(eq("O"), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(),
                anyBoolean())).thenReturn(List.of(row(9554701, "O"), row(9554702, "I")), List.<Object[]>of(row(9554701, "O")));

        Document page = notSubmitted();

        assertThat(page.select("#resultsTable tbody tr td:eq(7)").eachText()).containsExactly("NOSUB", "UNSENT");
        assertThat(page.select("input[name=billCheck]:not([disabled])").eachAttr("value"))
                .containsExactly("9554701_95547010", "9554702_95547020");
        assertThat(page.select("[role=alert]").eachText()).singleElement().asString()
                .startsWith("Claims marked UNSENT are not in the Teleplan file.")
                // P34: such a claim needs a submission code, and I needs the MVA code Y.
                .endsWith("If the service was more than 90 days ago, first open it with Edit, choose submission code"
                        + " I|ICBC Claim and set MVA to Yes.");
        assertThat(notSubmitted().select("[role=alert]")).isEmpty();
    }

    @Test
    void shouldKeepUnknownBalancesOutOfNumericKeys_whenTotalsArePartial() throws Exception {
        Object[] unknown = row(9554703, "O");
        unknown[11] = "unreadable";
        unknown[22] = "10";
        when(BILLS.findByManyThings(eq("O"), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(),
                anyBoolean())).thenReturn(List.of(unknown, row(9554704, "O")), List.of());

        Document page = notSubmitted();
        var table = page.selectFirst("#resultsTable[data-carlos-table]");
        assertThat(table.select("thead th[scope=col] span[data-table-sort]")).hasSize(13);
        assertThat(table.select("thead th:first-child span, thead th:last-child span")).isEmpty();
        assertThat(table.select("tbody td:eq(3)").eachAttr("data-sort-value")).containsOnly("1772323200000");
        assertThat(table.select("tbody td:eq(9)").eachAttr("data-sort-value")).containsExactly("10", "1");
        assertThat(table.select("tbody td:eq(10)").eachAttr("data-sort-value")).containsExactly("", "12.50");
        assertThat(table.select("tbody tr:first-child td:eq(12)").text()).isEqualTo("Unknown");
        assertThat(table.select("tbody tr:first-child input[disabled]")).hasSize(1);
        assertThat(table.select("tfoot").text()).contains("Count: 2", "Total (known amounts only):");
        assertThat(notSubmitted().select("#resultsTable tbody").text()).isEqualTo("No bills");
    }

    @Test
    void shouldShowTheAmountsInDollars_whateverTheLanguageOfTheServerIs() throws Exception {
        when(BILLS.findByManyThings(eq("O"), any(), any(), any(), any(), anyBoolean(), anyBoolean(), anyBoolean(),
                anyBoolean())).thenReturn(List.<Object[]>of(row(9554705, "O")), List.of());
        Locale server = Locale.getDefault();
        try {
            Locale.setDefault(Locale.FRENCH);

            assertThat(notSubmitted().select("#resultsTable tbody td:eq(10)").text()).isEqualTo("$12.50");
        } finally {
            Locale.setDefault(server);
        }
    }

    private static Document notSubmitted() throws Exception {
        return server.request(PAGE).parameter("billTypes", "O").render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("billStatus", assembler.assemble(request, null));
        }).assertOk().document();
    }

    /** A row of BillingDao#findByManyThings, in the order of its columns. */
    private static Object[] row(int invoice, String status) {
        return new Object[]{invoice, 101, "FAKE,Icbc", null, "ICBC", "O", "", 0, "2026-03-01", "", status, "12.50",
                "00100", "010", "", "", "999998", "2026-03-01", "", invoice * 10, "FAKE", "Doctor", "1"};
    }

    private static List<String> alerts(Map<String, String> notSaved) throws Exception {
        return server.request(PAGE).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute(AdjustBillController.NOT_SAVED, notSaved);
            request.setAttribute("billStatus", assembler.assemble(request, null));
        }).assertOk().document().select("[role=alert]").eachText();
    }
}
