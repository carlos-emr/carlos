/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Renders the list of WCB forms the BC bill form loads when the bill type is WCB. A WCB bill needs one
 * of them, so a patient without any must be told so there and not only when Continue refuses the bill.
 */
@Tag("integration")
@Tag("billing")
class WcbFormsJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/billing/CA/BC/wcbForms.jsp";
    private static final String NONE_YET = "This patient has no WCB form yet.";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "r").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static WCB form(int number, String diagnosis) {
        WCB form = new WCB();
        form.setId(number);
        form.setW_diagnosis(diagnosis);
        return form;
    }

    /** @param chosen the form of the bill that is open, or empty */
    private static Document list(List<WCB> forms, String chosen, String language) throws Exception {
        WcbFormsViewModel model = WcbFormsViewModelAssembler.fromForms(
                101, chosen, "", "999998", forms, Locale.forLanguageTag(language));
        return server.request(PAGE).parameter("demographicNo", "101").parameter("wcbid", chosen)
                .header("Accept-Language", language).render(request -> {
                    request.setAttribute("page", model);
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                }).assertOk().document();
    }

    @Test
    void shouldSayThatThePatientHasNoForm_whenTheListIsEmpty() throws Exception {
        Document page = list(List.of(), "", "en");

        assertThat(page.select("tr").last().text()).isEqualTo(NONE_YET);
        assertThat(page.select("input[name=WCBid]")).isEmpty();
        assertThat(page.text()).contains("New WCB Form");
        assertThat(list(List.of(), "", "fr").text()).doesNotContain(NONE_YET)
                .contains("Ce patient n'a pas encore de formulaire WCB.");
    }

    @Test
    void shouldListTheForms_whenThePatientHasSome() throws Exception {
        Document page = list(List.of(form(7, "FAKE-sprain"), form(8, "FAKE <b>strain</b>")), "8", "en");

        assertThat(page.select("input[name=WCBid]").eachAttr("value")).containsExactly("7", "8");
        assertThat(page.select("input[name=WCBid][checked]").eachAttr("value")).containsExactly("8");
        assertThat(page.text()).contains("FAKE-sprain", "FAKE <b>strain</b>").doesNotContain(NONE_YET);
    }
}
