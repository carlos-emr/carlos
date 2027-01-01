/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders {@code billingCorrectionRefused.jsp}, the page {@code BillingCorrectionController}
 * forwards to with HTTP 409 when {@code BillingCorrectionService} refuses a bill correction.
 *
 * <p>The page prints the refusal's bundle message, the refusal's one argument (a service code,
 * never a patient value) encoded for HTML, and a link back to the bill. Nothing else from the
 * request reaches the page.</p>
 *
 * @since 2026-12-10
 */
@Tag("integration")
@Tag("billing")
class BillingCorrectionRefusedJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/ON/billingCorrectionRefused.jsp";

    private static final String SAVED = "/WEB-INF/jsp/billing/CA/ON/billingCorrectionSaved.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).jsp(SAVED).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void shouldEncodeTheRefusalArgument_whenItContainsMarkup() throws Exception {
        JspRenderServer.RenderedPage page = server.request(PAGE)
                .header("Accept-Language", "en-CA")
                .post()
                .render(refusal("billing.billingCorrection.refused.itemFeeUnavailable", "<b>X</b>", 42))
                .assertOk();

        assertThat(page.body()).contains("Service code &lt;b&gt;X&lt;/b&gt; has no fee");
        Document html = page.document();
        assertThat(html.select("#billing-correction-refused b")).isEmpty();
        assertThat(html.select("#billing-correction-refused").text())
                .startsWith("Service code <b>X</b> has no fee in the schedule for this service date");
        assertThat(html.title()).isEqualTo("Bill not saved");
        assertThat(html.select("h1").text()).isEqualTo("Bill not saved");
        assertThat(html.select("html").attr("lang")).isEqualTo("en");
    }

    @Test
    void shouldNameTheIncompleteRow_whenTheCorrectionCannotBeSaved() throws Exception {
        Document html = server.request(PAGE).header("Accept-Language", "en-CA").post()
                .render(refusal("billing.billingCorrection.refused.incompleteRow", "21", 42)).assertOk().document();
        assertThat(html.select("#billing-correction-refused").text()).startsWith("Service row 21 is incomplete or no longer matches this bill. Nothing was saved.");
    }

    @Test
    void shouldLinkBackToTheAdminBill_whenAdminSubmitWasPosted() throws Exception {
        Document html = server.request(PAGE)
                .header("Accept-Language", "en-CA")
                .parameter("adminSubmit", "adminSubmit")
                .post()
                .render(refusal("billing.billingCorrection.refused.paidExceedsTotal", null, 42))
                .assertOk()
                .document();

        assertThat(html.select("a#billing-correction-reopen").attr("href"))
                .isEqualTo("/carlos/billing/CA/ON/BillingONCorrection?billing_no=42&admin");
        assertThat(html.select("a#billing-correction-reopen").text()).isEqualTo("Reopen the bill");
        assertThat(html.select("#billing-correction-refused").text()).contains("This bill cannot be settled");
        assertThat(html.select("button[data-on-click=go-back]")).singleElement()
                .satisfies(button -> assertThat(button.text()).isEqualTo("Go back"));
        assertThat(html.select("script[src*=/js/carlosPage.js]")).hasSize(1);
    }

    @Test
    void shouldLinkBackToTheBill_whenNoAdminSubmitWasPosted() throws Exception {
        Document html = server.request(PAGE)
                .header("Accept-Language", "en-CA")
                .post()
                .render(refusal("billing.billingCorrection.refused.stale", null, 42))
                .assertOk()
                .document();

        assertThat(html.select("a#billing-correction-reopen").attr("href"))
                .isEqualTo("/carlos/billing/CA/ON/BillingONCorrection?billing_no=42");
        assertThat(html.select("#billing-correction-refused").text())
                .startsWith("This bill changed after you opened it");
    }

    @Test
    void shouldShowTheRefusalInFrench_whenTheBrowserAsksForFrench() throws Exception {
        Document html = server.request(PAGE)
                .header("Accept-Language", "fr-CA")
                .post()
                .render(refusal("billing.billingCorrection.refused.itemFeeUnavailable", "A007A", 42))
                .assertOk()
                .document();

        assertThat(html.select("html").attr("lang")).isEqualTo("fr");
        // The apostrophe is U+2019, which MessageFormat leaves alone; a plain one would be eaten.
        assertThat(html.select("#billing-correction-refused").text())
                .contains("A007A")
                .contains("’")
                .doesNotContain("{0}");
        assertThat(html.select("h1").text()).isNotEqualTo("Bill not saved").isNotBlank();
    }

    /** What {@code BillingCorrectionController} leaves on the request when the service refuses. */
    @Test
    void shouldOfferOnlyAGetLink_whenReloadFailsAfterCommit() throws Exception {
        Document html = server.request(SAVED).header("Accept-Language", "en-CA").post()
                .render(request -> request.setAttribute("correctionBillingNo", 42)).assertOk().document();
        assertThat(html.title()).isEqualTo("Bill saved");
        assertThat(html.select("[role=status]").text()).contains("Your changes were saved.");
        assertThat(html.select("form, button")).isEmpty();
        assertThat(html.select("#billing-correction-reopen").attr("href"))
                .endsWith("/billing/CA/ON/BillingONCorrection?billing_no=42");
    }

    private static JspRenderServer.RequestSetup refusal(String key, String argument, Integer billingNo) {
        return request -> {
            request.setAttribute("correctionRefusalKey", key);
            request.setAttribute("correctionRefusalArgument", argument);
            request.setAttribute("correctionBillingNo", billingNo);
        };
    }
}
