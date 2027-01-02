/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.bc.quickbilling;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Renders the pages that tell a clerk that the price of a BC service code is not an amount. */
@DisplayName("BC pages about a service code without a valid price")
@Tag("integration")
@Tag("billing")
class BcServiceCodePriceMessagesJspIntegrationTest {

    private static final String BC = "/WEB-INF/jsp/billing/CA/BC/";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(BC + "billingAddCode.jsp", BC + "billingAddPrivateCode.jsp")
                .grantRole("doctor", "w").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"billingAddCode.jsp", "billingAddPrivateCode.jsp"})
    void shouldSayWhatAPriceIs_whenTheAddPageRefusesOne(String page) throws Exception {
        Document doc = render(BC + page);
        Element form = doc.selectFirst("form[name=BillingAddCodeForm]");
        assertThat(form).isNotNull();
        assertThat(form.attr("data-invalid-price-message")).isEqualTo(
                "Price has to be a numeric value of zero or more, such as 12.50,"
                        + " with at most two decimal places and 8 characters.");
        assertThat(doc.select("script[src*='/js/billing/CA/BC/billingAddCode.js']")).isNotEmpty();
    }

    private static Document render(String page) throws Exception {
        return server.render(page, request -> {
            request.getSession().setAttribute("userrole", "doctor");
            request.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }
}
