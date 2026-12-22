/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg2ViewModel;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Renders the hospital billing Confirmation, {@code billingShortcutPg2.jsp}: it offers Save only
 * while it names no error, since a save of a bill it names an error on is refused (#7300).
 *
 * @since 2026-12-19
 */
@Tag("integration")
@Tag("billing")
class BillingShortcutPg2JspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/ON/billingShortcutPg2.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldOfferSave_whenTheConfirmationNamesNoError() throws Exception {
        Document page = render(BillingShortcutPg2ViewModel.builder()
                .calculationHtml("<tr><td colspan='2'>Calculation for 2026-11-02</td></tr>")
                .build());

        assertThat(page.select("input[type=submit][name=button]")).extracting(button -> button.attr("value"))
                .containsExactly("Back to Edit", "Save", "Save and Back");
        assertThat(page.text()).contains("Calculation for 2026-11-02");
    }

    @Test
    void shouldOfferOnlyBackToEdit_whenTheConfirmationNamesAnError() throws Exception {
        Document page = render(BillingShortcutPg2ViewModel.builder()
                .calculationHtml("<tr bgcolor='#FFDDDD'><td align='right' width='20%'>X730A</td>"
                        + "<td align='right'>No fee on 2026-11-04</td></tr>")
                .errorMsg("<br><font color='red'>Error: service code X730A has no fee on 2026-11-04.</font><br>")
                .saveRefused(true)
                .build());

        assertThat(page.select("input[type=submit][name=button]")).extracting(button -> button.attr("value"))
                .containsExactly("Back to Edit");
        assertThat(page.text()).contains("Error: service code X730A has no fee on 2026-11-04.", "No fee on 2026-11-04");
    }

    private static Document render(BillingShortcutPg2ViewModel model) throws Exception {
        return server.request(PAGE)
                .post()
                .render(request -> request.setAttribute("shortcutPg2Model", model))
                .assertOk()
                .document();
    }
}
