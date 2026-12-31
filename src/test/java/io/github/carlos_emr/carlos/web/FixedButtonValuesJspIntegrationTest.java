/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;

import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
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
    private static final String CONFIG = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/";
    private static final String SPECIALISTS = CONFIG + "EditSpecialists.jsp";
    private static final String INSTITUTIONS = CONFIG + "EditInstitutions.jsp";
    private static final String DEPARTMENTS = CONFIG + "EditDepartments.jsp";
    private static final String SCHEDULE_DATE = "/WEB-INF/jsp/schedule/scheduledatepopup.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory)
                .jsp(SPECIALISTS, INSTITUTIONS, DEPARTMENTS, SCHEDULE_DATE)
                .grantRole("admin", "x")
                .bean(ConsultationServiceDao.class, mock(ConsultationServiceDao.class))
                .bean(ProfessionalSpecialistDao.class, mock(ProfessionalSpecialistDao.class))
                .bean(InstitutionDao.class, mock(InstitutionDao.class))
                .bean(DepartmentDao.class, mock(DepartmentDao.class))
                .bean(ScheduleTemplateDao.class, mock(ScheduleTemplateDao.class))
                .bean(ScheduleTemplateCodeDao.class, mock(ScheduleTemplateCodeDao.class))
                .bean(ScheduleDateDao.class, mock(ScheduleDateDao.class))
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    /** Polish holds some labels with an HTML code, French translates every label. */
    private static JspRenderServer.Request page(String jsp, String language) {
        return server.request(jsp).header("Accept-Language", language);
    }

    private static Document render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            setup.getSession().setAttribute("userrole", "admin");
            setup.getSession().setAttribute("user", "999998");
        }).assertOk().document();
    }

    /** The value which the script of the button that carries {@code word} writes into {@code field}. */
    private static List<String> written(Document html, String field) {
        Pattern assignment = Pattern.compile("\\." + field + "\\.value='([^']*)'");
        return html.select("input[onclick]").eachAttr("onclick").stream().map(assignment::matcher)
                .filter(Matcher::find).map(match -> match.group(1)).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {SPECIALISTS, INSTITUTIONS, DEPARTMENTS})
    void shouldPostDelete_fromEveryConsultationEditor(String jsp) throws Exception {
        for (String language : new String[]{"pl", "fr", "en"}) {
            Element delete = render(page(jsp, language)).selectFirst("form [name=delete]");

            assertThat(delete.val()).as(language).isEqualTo("Delete");
            assertThat(delete.attr("type")).isEqualTo("submit");
            assertThat(delete.attr("onclick")).startsWith("return confirm(");
            assertThat(delete.text()).as("label").isNotBlank().doesNotContain("&");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pl", "fr", "en"})
    void shouldPostSaveOrDelete_fromTheScheduleDateWindow(String language) throws Exception {
        Document html = render(page(SCHEDULE_DATE, language).parameter("provider_no", "990001")
                .parameter("year", "2032").parameter("month", "2").parameter("day", "9"));

        Element form = html.expectFirst("form[name=schedule]");
        assertThat(form.attr("method")).isEqualToIgnoringCase("post");
        assertThat(form.select("input[type=submit][name]")).as("a button that sends its label").isEmpty();
        assertThat(form.select("input[type=submit]")).extracting(button ->
                        button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action"))
                .containsExactly("/carlos/schedule/DateSave", "/carlos/schedule/DateDelete");
    }

    /** These two pages read the database themselves, so their buttons are read from the source. */
    @Test
    void shouldPostAddOrDelete_fromTheReportFieldPages() throws Exception {
        for (String name : new String[]{"reportFormConfig.jsp", "reportFormDemoConfig.jsp"}) {
            Document source = Jsoup.parse(Files.readString(Path.of("src/main/webapp/WEB-INF/jsp/report", name)));

            assertThat(source.select("[name=submit]").eachAttr("value")).as(name).contains("Add", "Delete");
            assertThat(source.select("[name=submit][value*=fmt:message]")).as(name).isEmpty();
        }
    }
}
