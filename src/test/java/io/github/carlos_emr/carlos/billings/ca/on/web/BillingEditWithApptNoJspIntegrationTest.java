/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingEditWithApptNoViewModel;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks the POST from an appointment to the Ontario bill editor. */
@Tag("integration")
@Tag("billing")
class BillingEditWithApptNoJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/ON/billingEditWithApptNo.jsp";
    private static JspRenderServer server;

    @BeforeAll
    static void startServer(@TempDir Path directory) throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) server.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Y", ""})
    void shouldKeepTheManualReviewFlag_whenOpeningAnAppointmentBill(String review) throws Exception {
        var model = BillingEditWithApptNoViewModel.builder().mReview(review).build();

        var flags = render(model).select("form[name=editBillingForm] input[name=m_review]");

        assertThat(flags).hasSize(1);
        assertThat(flags.val()).isEqualTo(review);
    }

    @Test
    void shouldPostTheAppointmentToOntario_whenTheApplicationHasAContextPath() throws Exception {
        var model = BillingEditWithApptNoViewModel.builder().appointmentNo("42").billNo("17").build();

        var form = render(model).expectFirst("form[name=editBillingForm]");

        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/billing");
        assertThat(form.select("input[name=billRegion]")).hasSize(1);
        assertThat(form.select("input[name=billRegion]").val()).isEqualTo("ON");
        assertThat(form.select("input[name=appointment_no]").val()).isEqualTo("42");
        assertThat(form.select("input[name=billNo_old]").val()).isEqualTo("17");
    }

    @Test
    void shouldLeaveTheBillClosed_whenTheItemIsBlocked() throws Exception {
        var model = BillingEditWithApptNoViewModel.builder().billedItemBlocked(true).build();

        Document page = render(model);

        assertThat(page.select("form[name=editBillingForm]")).isEmpty();
        assertThat(page.select("input[type=submit]")).isEmpty();
        assertThat(page.text()).contains("cannot delete billed items");
    }

    private static Document render(BillingEditWithApptNoViewModel model) throws Exception {
        return server.request(PAGE).post().render(request -> request.setAttribute("editApptModel", model))
                .assertOk().document();
    }
}
