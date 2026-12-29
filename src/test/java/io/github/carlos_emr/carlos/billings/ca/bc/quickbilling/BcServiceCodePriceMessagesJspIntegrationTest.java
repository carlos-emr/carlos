/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Renders the pages that tell a clerk that the price of a BC service code is not an amount. */
@DisplayName("BC pages about a service code without a valid price")
@Tag("integration")
@Tag("billing")
class BcServiceCodePriceMessagesJspIntegrationTest {

    private static final String BC = "/WEB-INF/jsp/billing/CA/BC/";
    private static final String QUICK_BILLING = BC + "quickBillingBC.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(QUICK_BILLING, BC + "billingAddCode.jsp", BC + "billingAddPrivateCode.jsp")
                .grantRole("doctor", "w").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldNameTheServiceCode_whenAQuickBillWasNotAdded() throws Exception {
        assertThat(render(QUICK_BILLING, "FAKE<b>1").getElementById("codeWithoutPrice").text())
                .startsWith("Service code FAKE<b>1 has no valid price, so it cannot be billed.");
        assertThat(render(QUICK_BILLING, null).getElementById("codeWithoutPrice")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode.jsp", "billingAddPrivateCode.jsp"})
    void shouldSayWhatAPriceIs_whenTheAddPageRefusesOne(String page) throws Exception {
        // The encoder writes each space of a script string as its hexadecimal escape.
        assertThat(render(BC + page, null).select("script").html().replace("\\x20", " ")).contains(
                "alert('Price has to be a numeric value of zero or more, such as 12.50,"
                        + " with at most two decimal places and 8 characters.');");
    }

    private static Document render(String page, String codeWithoutPrice) throws Exception {
        return server.render(page, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
            request.getSession().setAttribute(QuickBillingBCFormBean.SESSION_ATTRIBUTE, new QuickBillingBCFormBean());
            request.setAttribute(QuickBillingBCController.CODE_WITHOUT_PRICE, codeWithoutPrice);
        }).assertOk().document();
    }
}
