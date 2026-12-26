/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProgramDao;
import io.github.carlos_emr.carlos.PMmodule.dao.ProgramProviderDAO;
import io.github.carlos_emr.carlos.PMmodule.service.ProgramProviderService;
import io.github.carlos_emr.carlos.admin.service.ProviderRoleUpdateService;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.commn.dao.ConsultationServiceDao;
import io.github.carlos_emr.carlos.commn.dao.DepartmentDao;
import io.github.carlos_emr.carlos.commn.dao.InstitutionDao;
import io.github.carlos_emr.carlos.commn.dao.ProfessionalSpecialistDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderDataDao;
import io.github.carlos_emr.carlos.commn.dao.RecycleBinDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleHolidayDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateCodeDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleTemplateDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.ScheduleHoliday;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplate;
import io.github.carlos_emr.carlos.commn.model.ScheduleTemplatePrimaryKey;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.context.WebApplicationContext;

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
    private static final String TEMPLATE = "/WEB-INF/jsp/schedule/scheduleedittemplate.jsp";
    private static final String HOLIDAYS = "/WEB-INF/jsp/schedule/scheduleholidaysetting.jsp";
    private static final String PROVIDER_ROLE = "/WEB-INF/jsp/admin/providerRole.jsp";

    private static final ScheduleTemplateDao TEMPLATES = mock(ScheduleTemplateDao.class);
    private static final ScheduleHolidayDao HOLIDAY_ROWS = mock(ScheduleHolidayDao.class);
    private static final UserAdminTargetValidator ROLES = mock(UserAdminTargetValidator.class);
    private static final WebApplicationContext SPRING = mock(WebApplicationContext.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        ProviderDataDao providers = mock(ProviderDataDao.class);
        when(providers.findProviderSecUserRoles(any(), any())).thenReturn(
                List.<Object[]>of(new Object[]{41, "doctor", "990001", "FAKE-First", "FAKE-Last"}));
        when(SPRING.getBean("programProviderService")).thenReturn(mock(ProgramProviderService.class));
        ScheduleTemplate stored = new ScheduleTemplate();
        stored.setId(new ScheduleTemplatePrimaryKey("990001", "FAKE day"));
        stored.setSummary("FAKE");
        stored.setTimecode("1".repeat(96));
        when(TEMPLATES.findByProviderNoAndName("990001", "FAKE day")).thenReturn(List.of(stored));
        when(ROLES.isSuperAdmin(any())).thenReturn(true);
        when(ROLES.assignableRoleNames(any())).thenReturn(List.of("doctor", "nurse"));
        when(ROLES.changeStaffRole(any(), any(), any(), any(), any())).thenReturn("FAKE changed");
        server = JspRenderServer.builder(directory)
                .jsp(SPECIALISTS, INSTITUTIONS, DEPARTMENTS, SCHEDULE_DATE, TEMPLATE, HOLIDAYS, PROVIDER_ROLE)
                .grantRole("admin", "x")
                .bean(ConsultationServiceDao.class, mock(ConsultationServiceDao.class))
                .bean(ProfessionalSpecialistDao.class, mock(ProfessionalSpecialistDao.class))
                .bean(InstitutionDao.class, mock(InstitutionDao.class))
                .bean(DepartmentDao.class, mock(DepartmentDao.class))
                .bean(ScheduleTemplateDao.class, TEMPLATES)
                .bean(ScheduleHolidayDao.class, HOLIDAY_ROWS)
                .bean(ScheduleTemplateCodeDao.class, mock(ScheduleTemplateCodeDao.class))
                .bean(ScheduleDateDao.class, mock(ScheduleDateDao.class))
                .bean(ProgramDao.class, mock(ProgramDao.class))
                .bean(ProgramProviderDAO.class, mock(ProgramProviderDAO.class))
                .bean(SecRoleDao.class, mock(SecRoleDao.class))
                .bean(SecuserroleDao.class, mock(SecuserroleDao.class))
                .bean(RecycleBinDao.class, mock(RecycleBinDao.class))
                .bean(ProviderDataDao.class, providers)
                .bean(ProviderRoleUpdateService.class, mock(ProviderRoleUpdateService.class))
                .bean(UserAdminTargetValidator.class, ROLES)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void forgetEarlierPosts() {
        clearInvocations(TEMPLATES, HOLIDAY_ROWS, ROLES);
    }

    /** Polish holds some labels with an HTML code, French translates every label. */
    private static JspRenderServer.Request page(String jsp, String language) {
        return server.request(jsp).header("Accept-Language", language);
    }

    private static Document render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> {
            setup.getServletContext().setAttribute(WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, SPRING);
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

        assertThat(written(html, "Submit")).containsExactly("Save", "Delete");
    }

    @ParameterizedTest
    @ValueSource(strings = {"pl", "fr", "en"})
    void shouldSaveReopenAndDeleteATemplate_withTheWordsThePageWrites(String language) throws Exception {
        Document html = render(template(language));
        List<String> words = written(html, "dboperation");
        assertThat(words).as("Edit, Delete, Save").hasSize(3);

        render(template(language).parameter("dboperation", words.get(0)).post());
        verify(TEMPLATES).findByProviderNoAndName("990001", "FAKE day");
        verify(TEMPLATES, never()).remove(any(Object.class));

        render(template(language).parameter("dboperation", words.get(2)).parameter("summary", "FAKE").post());
        verify(TEMPLATES).persist(any(ScheduleTemplate.class));

        clearInvocations(TEMPLATES);
        render(template(language).parameter("dboperation", words.get(1)).post());
        verify(TEMPLATES).remove(eq((Object) new ScheduleTemplatePrimaryKey("990001", "FAKE day")));
        verify(TEMPLATES, never()).persist(any(ScheduleTemplate.class));
    }

    private static JspRenderServer.Request template(String language) {
        return page(TEMPLATE, language).parameter("providerid", "990001").parameter("providername", "FAKE")
                .parameter("name", "FAKE day");
    }

    @ParameterizedTest
    @ValueSource(strings = {"pl", "fr", "en"})
    void shouldSaveAndDeleteAHoliday_withTheWordsThePageWrites(String language) throws Exception {
        Matcher written = Pattern.compile("dboperation\\.value = '([^']*)'")
                .matcher(render(page(HOLIDAYS, language)).select("script").html());
        List<String> words = written.results().map(match -> match.group(1)).toList();
        assertThat(words).containsExactly("Delete", "Save");

        render(holiday(language).parameter("dboperation", words.get(1)).parameter("holiday_name", "FAKE holiday").post());
        verify(HOLIDAY_ROWS).persist(any(ScheduleHoliday.class));

        ScheduleHoliday stored = new ScheduleHoliday();
        when(HOLIDAY_ROWS.find(any(Object.class))).thenReturn(stored);
        clearInvocations(HOLIDAY_ROWS);
        render(holiday(language).parameter("dboperation", words.get(0)).parameter("holiday_name", " ").post());
        verify(HOLIDAY_ROWS).remove(stored.getId());
        verify(HOLIDAY_ROWS, never()).persist(any(ScheduleHoliday.class));
    }

    private static JspRenderServer.Request holiday(String language) {
        return page(HOLIDAYS, language).parameter("sdate_2032-02-09", "2032-02-09");
    }

    @ParameterizedTest
    @ValueSource(strings = {"pl", "fr", "en"})
    void shouldAddAndRemoveAStaffRole_withTheWordsTheRowPosts(String language) throws Exception {
        List<String> words = render(page(PROVIDER_ROLE, language)).select("#provTable [name=submit]").eachAttr("value");
        assertThat(words).as("Add, Delete").hasSize(2);

        assertThat(render(role(language, words.get(1))).select(".alert").text()).contains("FAKE changed");
        verify(ROLES).changeStaffRole(any(), eq("990001"), isNull(), isNull(), any());

        clearInvocations(ROLES);
        render(role(language, words.get(0)).parameter("roleNew", "nurse"));
        verify(ROLES).changeStaffRole(any(), eq("990001"), eq("nurse"), isNull(), any());
    }

    private static JspRenderServer.Request role(String language, String submit) {
        return page(PROVIDER_ROLE, language).parameter("providerId", "990001").parameter("roleId", "41")
                .parameter("roleOld", "doctor").parameter("submit", submit).post();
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
