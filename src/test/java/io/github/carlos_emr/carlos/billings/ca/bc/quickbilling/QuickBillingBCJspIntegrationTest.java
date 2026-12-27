/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/** Renders the BC Quick Billing page and reads the message shown after Submit. */
@Tag("integration")
@Tag("billing")
@DisplayName("BC Quick Billing page after Submit")
class QuickBillingBCJspIntegrationTest {

    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/quickBillingBC.jsp";

    @Test
    void shouldNameUnsavedBills_whenSaveFailed(@TempDir Path tempDir) throws Exception {
        try (JspRenderServer server = JspRenderServer.builder(tempDir).jsp(PAGE).grantRole("doctor", "w").start()) {
            Document html = server.render(PAGE, req -> {
                req.getSession().setAttribute("userrole", "doctor");
                req.getSession().setAttribute("user", "999998");
                req.getSession().setAttribute(QuickBillingBCFormBean.SESSION_ATTRIBUTE, new QuickBillingBCFormBean());
                req.setAttribute("saved", Boolean.FALSE);
                req.setAttribute("saveFailed", Boolean.TRUE);
                req.setAttribute("unsavedBills", "FAKE-<b>Patient2</b>, Quick");
            }).assertOk().document();

            assertThat(html.getElementById("saved").text())
                    .startsWith("Some invoices could not be saved.")
                    .endsWith("Not saved: FAKE-<b>Patient2</b>, Quick");
        }
    }
}
