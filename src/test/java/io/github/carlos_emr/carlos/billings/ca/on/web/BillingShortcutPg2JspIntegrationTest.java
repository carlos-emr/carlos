/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingShortcutPg2ViewModel;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.apache.commons.lang3.StringUtils;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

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
                .calculationRows(List.of(new BillingShortcutPg2ViewModel.CalculationRow(
                        "heading", "", "Calculation for 2026-11-02", "")))
                .build());

        assertThat(page.forms().getFirst().elements().select("input[type=submit]")).extracting(button -> button.attr("value"))
                .containsExactly("Back to Edit", "Save", "Save and Back");
        assertThat(page.text()).contains("Calculation for 2026-11-02").doesNotContain("Billing records were added.");
        assertThat(page.select("body script")).isEmpty();
        assertThat(page.selectFirst("form").attr("action")).endsWith("/billing/CA/ON/BillingShortcutPg2Save");
        assertThat(page.select("input[formaction]")).extracting(button -> button.attr("value"),
                        button -> StringUtils.substringAfterLast(button.attr("formaction"), "/"))
                .containsExactly(tuple("Back to Edit", "billingShortcutPg1View"),
                        tuple("Save and Back", "BillingShortcutPg2SaveAndBack"));
    }

    @Test
    void shouldCloseTheWindowWithoutAnotherSave_whenTheBillIsSaved() throws Exception {
        Document page = server.request(PAGE).post().render(request -> {
            request.setAttribute("shortcutPg2Model", BillingShortcutPg2ViewModel.builder().build());
            request.setAttribute("hospitalBillSaved", true);
        }).assertOk().document();

        assertThat(page.text()).contains("Billing records were added.");
        assertThat(page.select("body script")).isEmpty();
        assertThat(page.select("[data-start=billing.shortcut.pg2.saved]")).hasSize(1);
        assertThat(page.forms().getFirst().elements().select("input[type=submit]")).extracting(button -> button.attr("value"))
                .containsExactly("Back to Edit");
    }

    @Test
    void shouldOfferOnlyBackToEdit_whenTheConfirmationNamesAnError() throws Exception {
        Document page = render(BillingShortcutPg2ViewModel.builder()
                .calculationRows(List.of(new BillingShortcutPg2ViewModel.CalculationRow(
                        "unpriced", "X730A", "No fee on 2026-11-04", "")))
                .notices(List.of(new BillingShortcutPg2ViewModel.NoticeLine(
                        "error", "Error: service code X730A has no fee on 2026-11-04.")))
                .saveRefused(true)
                .build());

        assertThat(page.forms().getFirst().elements().select("input[type=submit]")).extracting(button -> button.attr("value"))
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
