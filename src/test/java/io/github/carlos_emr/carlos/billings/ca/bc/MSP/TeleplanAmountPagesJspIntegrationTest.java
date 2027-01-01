/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS00Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS21Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS22Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS23Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.dao.TeleplanS25Dao;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS00;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS21;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS22;
import io.github.carlos_emr.carlos.billing.CA.BC.model.TeleplanS23;
import io.github.carlos_emr.carlos.billings.ca.bc.pageUtil.RemittanceViewModelAssembler;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import org.jsoup.nodes.Document;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the BC remittance pages that decode Teleplan amounts. Teleplan writes a negative amount
 * with its last digit replaced by a letter or a brace, so "000123J" is -12.31. A field that is no
 * amount must be named as such, not shown as money or as 0.00.
 */
@Tag("integration")
@Tag("billing")
class TeleplanAmountPagesJspIntegrationTest {
    private static final String PAGES = "/WEB-INF/jsp/billing/CA/BC/";
    private static final String LIST = PAGES + "viewReconcileReports.jsp";
    private static final String SUMMARY = PAGES + "genTAS22.jsp";
    private static final String DETAIL = PAGES + "genTAS00.jsp";
    private static final String BILLED = PAGES + "genTAS01.jsp";
    private static final String CLAIM = PAGES + "genTAS00ByOfficeNo.jsp";
    private static final String CORRUPT = "12<b>5";
    private static final String CORRUPT_SHOWN = "Unparsed Teleplan amount: 12<b>5";

    @TempDir
    static Path directory;
    private static RemittanceViewModelAssembler assembler;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        TeleplanS21 remittance = new TeleplanS21();
        remittance.setId(9);
        remittance.setStatus('N');
        remittance.setAmountBilled("000050000");
        remittance.setAmountPaid("00001234}");
        remittance.setBalanceForward("00000123J");
        remittance.setCheque(null);
        remittance.setNewBalance(CORRUPT);
        TeleplanS21Dao remittances = mock(TeleplanS21Dao.class);
        when(remittances.search_all_tahd("D")).thenReturn(List.of(remittance));

        TeleplanS22 practitioner = new TeleplanS22();
        practitioner.setAmountBilled("000050000");
        practitioner.setAmountPaid("00000123R");
        TeleplanS22Dao practitioners = mock(TeleplanS22Dao.class);
        when(practitioners.search_taS22(anyInt(), anyString(), anyString())).thenReturn(List.of(practitioner));

        TeleplanS23 adjustment = new TeleplanS23();
        adjustment.setrPercent("01250");
        adjustment.setoPercent("0125}");
        adjustment.setgAmount("00000123K");
        adjustment.setrAmount("00000123L");
        adjustment.setoAmount("00000123M");
        adjustment.setBalanceForward("00000123N");
        adjustment.setAdjMade("00000123O");
        adjustment.setAdjOutstanding(CORRUPT);
        TeleplanS23Dao adjustments = mock(TeleplanS23Dao.class);
        when(adjustments.search_taS23(anyInt(), anyString(), anyString())).thenReturn(List.of(adjustment));

        TeleplanS00 line = new TeleplanS00();
        line.setOfficeNo("0000041");
        line.setBillAmount("0005000");
        line.setPaidAmount("000123J");
        line.setAja1("000120}");
        line.setAja2("000123P");
        line.setAja3("000123Q");
        line.setAja4("0000500");
        line.setAja5(" ");
        line.setAja6(CORRUPT);
        line.setAja7("000124K");
        line.setS00Type("S01");
        TeleplanS00Dao lines = mock(TeleplanS00Dao.class);
        when(lines.search_taprovider(any())).thenReturn(List.of());
        when(lines.search_taS01(anyInt(), anyString(), anyString())).thenReturn(List.of(line));
        when(lines.search_taS00(anyInt(), anyString(), anyString())).thenReturn(List.of());
        when(lines.findByOfficeNumbers(anyList())).thenReturn(List.of(line));

        TeleplanS25Dao messages = mock(TeleplanS25Dao.class);
        assembler = new RemittanceViewModelAssembler(remittances, lines, practitioners, adjustments, messages);
        server = JspRenderServer.builder(directory).jsp(LIST, SUMMARY, DETAIL, BILLED, CLAIM).grantRole("admin", "w")
                .bean(TeleplanS21Dao.class, remittances)
                .bean(TeleplanS22Dao.class, practitioners)
                .bean(TeleplanS23Dao.class, adjustments)
                .bean(TeleplanS25Dao.class, messages)
                .bean(TeleplanS00Dao.class, lines)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document open(String page) throws Exception {
        return server.request(page)
                .render(request -> {
                    request.setAttribute("rano", 9);
                    request.setAttribute("proNo", "");
                    request.setAttribute("officeNo", "41");
                    if (LIST.equals(page)) {
                        request.setAttribute("reconcileReports", assembler.reconcileReports());
                    } else if (DETAIL.equals(page)) {
                        request.setAttribute("remittanceView", assembler.explainedClaims(9, ""));
                    } else if (BILLED.equals(page)) {
                        request.setAttribute("remittanceView", assembler.paidAsBilledClaims(9, ""));
                    } else if (SUMMARY.equals(page)) {
                        request.setAttribute("remittanceSummary", assembler.summary(9, ""));
                    } else if (CLAIM.equals(page)) {
                        request.setAttribute("claimHistory", assembler.claimHistory("41"));
                    }
                    request.getSession().setAttribute("userrole", "admin");
                    request.getSession().setAttribute("user", "999998");
                }).assertOk().document();
    }

    /** The texts of the cells of the row under the heading row that starts with this text. */
    private static List<String> rowUnder(Document page, String heading) {
        return page.select("tr").stream().filter(row -> row.child(0).text().equals(heading)).findFirst().orElseThrow()
                .nextElementSibling().children().eachText();
    }

    @Test
    void shouldShowSignedDollars_onTheReconciliationList() throws Exception {
        assertThat(open(LIST).select("td[align=right]").eachText())
                .containsSubsequence("500.00", "-123.40", "-12.31", "0.00", CORRUPT_SHOWN);
    }

    @Test
    void shouldShowSignedDollars_onTheRemittanceSummary() throws Exception {
        assertThat(open(SUMMARY).select("td[align=right]").eachText()).containsSubsequence("500.00", "-12.39",
                "12.50", "-12.50", "-12.32", "-12.33", "-12.34", "-12.35", "-12.36", CORRUPT_SHOWN);
    }

    @Test
    void shouldShowSignedDollars_onTheBilledReport() throws Exception {
        assertThat(rowUnder(open(BILLED), "Office No"))
                .containsSubsequence("-12.00", "-12.37", "-12.38", "5.00", "0.00", CORRUPT_SHOWN, "-12.42", "-12.31");
    }

    @Test
    void shouldLinkClaimsPaidAsBilled_besideDetail() throws Exception {
        Elements links = open(LIST).select("a[href*=ViewGenTAS0]");
        assertThat(links.eachText()).containsExactly("Detail", "Paid as billed");
        assertThat(links.eachAttr("href")).allMatch(href -> href.endsWith("?rano=9&proNo="))
                .last().asString().contains("/billing/CA/BC/ViewGenTAS01?");
    }

    @Test
    void shouldNameTheClaims_eachRemittancePageLists() throws Exception {
        Document detail = open(DETAIL);
        assertThat(detail.title()).endsWith("Paid with explanation, refused, held or moved");
        assertThat(detail.select("th[align=center]").first().text())
                .endsWith("Paid with explanation, refused, held or moved");
        Document billed = open(BILLED);
        assertThat(billed.title()).endsWith("Paid as billed");
        assertThat(billed.select("th[align=center]").first().text()).endsWith("Paid as billed");
    }

    @Test
    void shouldShowSignedDollars_inTheClaimsPaymentWindow() throws Exception {
        assertThat(rowUnder(open(CLAIM), "Office No"))
                .containsSubsequence("50.00", "-12.31", "-12.00", "-12.37", "-12.38", "5.00", "0.00", CORRUPT_SHOWN);
    }
}
