/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SiteDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.schedule.web.ScheduleDatePopupController;
import io.github.carlos_emr.carlos.schedule.web.ScheduleDatePopupViewModelAssembler;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Path;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The server decides by the posted value of these buttons. The value must therefore be the same word in every
 * language; only the label is translated. A translated value is also decoded by the browser, so a label stored
 * with an HTML code never comes back as it is stored.
 */
@Tag("integration")
@Tag("web")
class FixedButtonValuesJspIntegrationTest {
    private static final String SCHEDULE_DATE = "/WEB-INF/jsp/schedule/scheduledatepopup.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin.schedule"), eq("w"), isNull())).thenReturn(true);
        SiteDao sites = mock(SiteDao.class);
        ScheduleDatePopupViewModelAssembler assembler = new ScheduleDatePopupViewModelAssembler(
                mock(ScheduleTemplateDao.class), mock(ScheduleDateDao.class), sites);
        server = JspRenderServer.builder(directory)
                .jsp(SCHEDULE_DATE)
                .grantRole("admin", "x", rights)
                .controller(ScheduleDatePopupController.class,
                        () -> new ScheduleDatePopupController(rights, sites, assembler))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Polish holds some labels with an HTML code, French translates every label. */
    private static JspRenderServer.Request page(String path, String language) {
        return server.open(path).header("Accept-Language", language);
    }

    private static Document render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    @ParameterizedTest
    @ValueSource(strings = {"pl", "fr", "en"})
    void shouldPostSaveOrDelete_fromTheScheduleDateWindow(String language) throws Exception {
        Document html = render(page("/schedule/DatePopup", language).parameter("provider_no", "990001")
                .parameter("year", "2032").parameter("month", "2").parameter("day", "9"));

        Element form = html.expectFirst("form[name=schedule]");
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.select("input[type=submit][name]")).as("a button that sends its label").isEmpty();
        assertThat(form.select("input[type=submit]")).extracting(button ->
                        button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action"))
                .containsExactly("/carlos/schedule/DateSave", "/carlos/schedule/DateDelete");
    }
}
