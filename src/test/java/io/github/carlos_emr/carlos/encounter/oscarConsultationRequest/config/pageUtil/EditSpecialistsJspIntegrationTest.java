/*
 * Copyright (c) 2026 CARLOS Contributors
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.nio.file.Path;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

/** Renders the list of consultation specialists, which is also the answer to a saved edit. */
@Tag("integration")
@Tag("consultation")
class EditSpecialistsJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditSpecialists.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(PAGE)
                .grantRole("admin", "x")
                .bean(ConsultationServiceDao.class, mock(ConsultationServiceDao.class))
                .bean(ProfessionalSpecialistDao.class, mock(ProfessionalSpecialistDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static Document page(String saved) throws Exception {
        return server.render(PAGE, request -> {
            request.getSession().setAttribute("userrole", "admin");
            request.getSession().setAttribute("user", "999998");
            request.setAttribute("Added", saved);
        }).assertOk().document();
    }

    @Test
    void shouldNameTheSavedSpecialist_afterAnEdit() throws Exception {
        assertThat(page("FAKE-First <b>FAKE-Last").select(".alert-success").eachText())
                .containsExactly("Specialist FAKE-First <b>FAKE-Last has been saved.");
    }

    @Test
    void shouldAskBeforeItDeletes_theTickedSpecialists() throws Exception {
        Element form = page(null).selectFirst("form[method=post]");

        assertThat(form.attr("action")).endsWith("/encounter/DeleteSpecialists");
        assertThat(form.select("button[type=submit]").attr("onclick")).startsWith("return confirm(");
    }

    @Test
    void shouldShowNoMessage_whenTheListIsOpened() throws Exception {
        assertThat(page(null).select(".alert-success")).isEmpty();
    }
}
