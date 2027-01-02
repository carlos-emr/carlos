/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 *
 * This file is part of CARLOS EMR. See LICENSE for terms.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BcBillFixture;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/**
 * The stored bill as the reports open it.
 *
 * @since 2026-12-31
 */
@DisplayName("BC bill: what the page shows")
@Tag("integration")
@Tag("billing")
class BillingViewJspIntegrationTest {

    private static final String BILL = "/WEB-INF/jsp/billing/CA/BC/billingView.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    private final BcBillFixture bill = new BcBillFixture(40, patient())
            .line(9040, "FAKE1", 55).line(9041, "<u>FAKE2</u>", 35.5).note("<u>Paid by cheque</u>");

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(BILL).grantRole("doctor", "r").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Demographic patient() {
        Demographic patient = new Demographic();
        patient.setDemographicNo(101);
        patient.setLastName("FAKE-Lastname");
        patient.setFirstName("FAKE-First");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("02");
        patient.setDateOfBirth("15");
        return patient;
    }

    private Document page() throws Exception {
        return server.request(BILL).render(request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("billView", bill.stored());
        }).assertOk().document();
    }

    @Test
    void shouldShowTheStoredLines_withTheirTotal() throws Exception {
        Document page = page();

        assertThat(page.select("tr:has(> td:matchesOwn(^FAKE1$)) > td").eachText())
                .containsExactly("FAKE1", "FAKE service", "1.0", "55.00", "55.00");
        assertThat(page.select("td:matchesOwn(^90.50$)")).hasSize(1);
        assertThat(page.body().text()).contains("FAKE-Lastname, FAKE-First");
    }

    @Test
    void shouldShowStoredTextAsText_whenItHoldsMarkup() throws Exception {
        bill.claim.setDxCode1("<u>1");
        bill.invoice.setBillingtype("<u>");

        Document page = page();

        assertThat(page.select("u")).isEmpty();
        assertThat(page.body().text()).contains("<u>FAKE2</u>", "<u>Paid by cheque</u>", "<u>1");
    }

    /** "Print Receipt" once opened the invoice that somebody had viewed last in any window (#4673). */
    @Test
    void shouldOpenTheReceipt_ofThisBill() throws Exception {
        assertThat(page().select("input[name=Submit3]").attr("data-receipt-url"))
                .endsWith("/billing/CA/BC/billingViewReceipt?billing_no=40");
    }

    @Test
    void shouldShowTheWholeDateOfBirth_andNotOnlyItsDay() throws Exception {
        assertThat(page().body().text()).contains("1980-02-15");
    }
}
