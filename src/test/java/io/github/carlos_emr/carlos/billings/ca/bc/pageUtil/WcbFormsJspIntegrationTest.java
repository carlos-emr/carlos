/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.entities.WCB;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import java.util.List;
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
        WCB form = new WCB();
        form.setId(7);
        form.setW_diagnosis("FAKE-sprain");
        BillingmasterDAO forms = mock(BillingmasterDAO.class);
        when(forms.getWCBForms("101")).thenReturn(List.of());
        when(forms.getWCBForms("102")).thenReturn(List.of(form));
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("doctor", "r")
                .bean(BillingmasterDAO.class, forms).start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document formsOf(String demographicNo, String language) throws Exception {
        return server.request(PAGE).parameter("demographicNo", "999").header("Accept-Language", language)
                .render(request -> {
                    // The list and links must use the checked identity even if the raw parameter differs.
                    request.setAttribute(ViewWcbForms2Action.PATIENT_ATTRIBUTE, demographicNo);
                    request.getSession().setAttribute("userrole", "doctor");
                    request.getSession().setAttribute("user", "999998");
                }).assertOk().document();
    }

    @Test
    void shouldSayThatThePatientHasNoForm_whenTheListIsEmpty() throws Exception {
        Document page = formsOf("101", "en");

        assertThat(page.select("tr").last().text()).isEqualTo(NONE_YET);
        assertThat(page.select("input[name=WCBid]")).isEmpty();
        assertThat(page.text()).contains("New WCB Form");
        assertThat(formsOf("101", "fr").text()).doesNotContain(NONE_YET)
                .contains("Ce patient n'a pas encore de formulaire WCB.");
    }

    @Test
    void shouldListTheForms_whenThePatientHasSome() throws Exception {
        Document page = formsOf("102", "en");

        assertThat(page.select("input[name=WCBid]").eachAttr("value")).containsExactly("7");
        assertThat(page.select("a[onclick*=viewformwcb]")).hasSize(2).allSatisfy(link ->
                assertThat(link.attr("onclick")).contains("demographic_no=102&").doesNotContain("demographic_no=999"));
        assertThat(page.text()).contains("FAKE-sprain").doesNotContain(NONE_YET);
    }
}
