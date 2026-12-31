/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Properties;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService;
import io.github.carlos_emr.carlos.report.service.DemographicReportFavouriteService.Favourite;
import io.github.carlos_emr.carlos.report.service.DemographicReportLoader;
import io.github.carlos_emr.carlos.report.service.PatientSetService;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** The pages of the demographic report, whose buttons are pressed as a browser does it. */
@Tag("integration")
@Tag("report")
@DisplayName("Pages of the demographic report")
class DemographicReportPagesJspIntegrationTest {
    private static final String OPEN = "/oscarReport/ViewReportDemographicReport";
    private static final String NAME = "FAKE \"A&B\" <O'Neil>";
    private static final DemographicReportLoader REPORTS = mock(DemographicReportLoader.class);
    private static final DemographicReportFavouriteService SAVED = mock(DemographicReportFavouriteService.class);
    private static final PatientSetService SETS = mock(PatientSetService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = start(directory, "x");
    }

    private static JspRenderServer start(Path where, String level) throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        return JspRenderServer.builder(where)
                .jsp("/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp",
                        "/WEB-INF/jsp/oscarReport/ManageDemographicQueryFavourites.jsp")
                .controller(DemographicReportController.class, () -> new DemographicReportController(REPORTS, SAVED, SETS))
                .grantRole("doctor", level, security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneQuery() {
        reset(REPORTS, SAVED, SETS);
        when(REPORTS.choices()).thenReturn(new DemographicReportLoader.Choices(List.of("RO", "\"<R&D>"),
                List.of("AC", "IN"), List.of("999998", "101", "")));
        when(REPORTS.rows(any())).thenReturn(List.of(List.of("41", "FAKE-<Smith>"), List.of("43", "")));
        when(SAVED.all()).thenReturn(List.of(new Favourite(7, NAME), new Favourite(8, "FAKE other")));
    }

    @Test
    void shouldOfferTheValuesOfTheRecords_andTheSavedQueries() throws Exception {
        Document page = page(OPEN);

        assertThat(page.select("input[name=rosterStatus]").eachAttr("value")).containsExactly("RO", "\"<R&D>");
        assertThat(page.select("input[name=patientStatus]").eachAttr("value")).containsExactly("AC", "IN");
        assertThat(page.select("input[name=providerNo]").eachAttr("value")).containsExactly("999998", "101");
        assertThat(page.select("#provider li").eachText()).containsExactly("FAKE, Doctor", "101");
        assertThat(page.select("#savedQuery option").eachAttr("value")).containsExactly("7", "8");
        assertThat(page.select("#savedQuery option").eachText()).containsExactly(NAME, "FAKE other");
        assertThat(page.select(".section-header").eachText()).containsExactly("Search For", "Where");
        assertThat(page.select("input[name=scheduleNav]")).isEmpty();
    }

    @Test
    void shouldListThePatients_whenTheReportIsRun() throws Exception {
        Document page = page(OPEN);
        tick(page, "demographic_no", "last_name");
        page.selectFirst("#lastName").val("FAKE-<Smith> \"x\"");
        page.selectFirst("textarea[name=demoIds]").text("41, 43");

        Document listed = press(page, "Run Query");

        assertThat(listed.select(".section-header").last().text()).isEqualTo("Search Returned: 2 Results");
        Element table = listed.select("table").last();
        assertThat(table.select("th").eachText()).containsExactly("Demographic #", "Last Name");
        assertThat(table.select("td").stream().map(cell -> cell.text().replace("\u00a0", "")).toList())
                .containsExactly("41", "FAKE-<Smith>", "43", "");
        assertThat(listed.select("input[name=select][checked]").eachAttr("value")).containsExactly("demographic_no", "last_name");
        assertThat(listed.selectFirst("#lastName").val()).isEqualTo("FAKE-<Smith> \"x\"");
        assertThat(listed.selectFirst("textarea[name=demoIds]").text()).isEqualTo("41, 43");
        verify(SAVED, never()).save(any());
        verifyNoInteractions(SETS);
    }

    /** The age counts the birthday, unless the user chooses the calendar year. */
    @Test
    void shouldTickTheExactAge_inAnEmptyForm() throws Exception {
        assertThat(page(OPEN).select("input[name=ageStyle][checked]").eachAttr("value")).containsExactly("1");
    }

    /** The Enter key presses the first button of a form. */
    @Test
    void shouldRunTheReport_withTheEnterKey() throws Exception {
        Element form = page(OPEN).selectFirst("#lastName").closest("form");

        assertThat(form.selectFirst("input[type=submit]").val()).isEqualTo("Run Query");
        assertThat(form.selectFirst("input[type=submit]").hasAttr("formaction")).isFalse();
        assertThat(form.attr("action")).endsWith("/report/DemographicReportRun");
    }

    @Test
    void shouldSaveTheForm_withItsButton() throws Exception {
        Document page = page(OPEN);
        tick(page, "last_name");
        page.selectFirst("#queryName").val(NAME);

        Document saved = press(page, "Save Query");

        ArgumentCaptor<RptDemographicReport2Form> form = ArgumentCaptor.forClass(RptDemographicReport2Form.class);
        verify(SAVED).save(form.capture());
        assertThat(form.getValue().getQueryName()).isEqualTo(NAME);
        assertThat(form.getValue().getSelect()).containsExactly("last_name");
        assertThat(saved.selectFirst("#queryName").val()).isEqualTo(NAME);
        verify(REPORTS, never()).rows(any());
    }

    @Test
    void shouldPutThePatientsIntoTheSet_withItsButton() throws Exception {
        Document page = page(OPEN);
        tick(page, "demographic_no", "last_name");
        page.selectFirst("input[name=setName]").val("FAKE set");

        Document listed = press(page, "Run Query And Save to Patient Set");

        verify(SETS).add("FAKE set", List.of(41, 43));
        assertThat(listed.select(".section-header").last().text()).isEqualTo("Search Returned: 2 Results");
    }

    /** The saved query brings its columns, so the form for it has no part in the check for a ticked column. */
    @Test
    void shouldFillTheForm_withTheChosenQuery() throws Exception {
        RptDemographicReport2Form query = new RptDemographicReport2Form();
        query.setSelect(new String[] {"hin", "newsletter"});
        query.setAge("4");
        query.setStartYear("18m");
        query.setRosterStatus(new String[] {"\"<R&D>"});
        query.setProviderNo(new String[] {"101"});
        query.setSex("2");
        when(SAVED.load(7)).thenReturn(Optional.of(query));
        Document page = page(OPEN);
        assertThat(page.selectFirst("#savedQuery").closest("form").attr("onsubmit")).isEmpty();

        Document filled = press(page, "Load Query");

        assertThat(filled.select("input[name=select][checked]").eachAttr("value")).containsExactly("hin", "newsletter");
        assertThat(filled.select("#age option[selected]").val()).isEqualTo("4");
        assertThat(filled.selectFirst("input[name=startYear]").val()).isEqualTo("18m");
        assertThat(filled.select("input[name=rosterStatus][checked]").eachAttr("value")).containsExactly("\"<R&D>");
        assertThat(filled.select("input[name=providerNo][checked]").eachAttr("value")).containsExactly("101");
        assertThat(filled.select("#sex option[selected]").val()).isEqualTo("2");
    }

    @Test
    void shouldDeleteTheTickedQueries_onTheirPage() throws Exception {
        Document page = page("/oscarReport/ViewManageDemographicQueryFavourites");
        assertThat(page.select("tr td:last-child").eachText()).containsExactly(NAME, "FAKE other");
        page.select("input[name=queryFavourite][value=7]").attr("checked", "");

        Element button = page.selectFirst("input[value=Delete Selected]");
        request(button.closest("form"), button).render(DemographicReportPagesJspIntegrationTest::signIn);

        verify(SAVED).delete(List.of(7));
    }

    /** A user who may only read reports runs them and loads queries, and sees no button that would be refused. */
    @Test
    void shouldOfferNoChange_toAReaderOfReports(@TempDir Path elsewhere) throws Exception {
        assertThat(page(OPEN).select("input[type=submit]").eachAttr("value")).containsExactly("Load Query", "Run Query",
                "Save Query", "Run Query And Save to Patient Set");

        try (JspRenderServer reader = start(elsewhere, "r")) {
            Document report = reader.open(OPEN).render(DemographicReportPagesJspIntegrationTest::signIn).assertOk().document();
            assertThat(report.select("input[type=submit]").eachAttr("value")).containsExactly("Load Query", "Run Query");
            assertThat(report.select("input[name=queryName], input[name=setName]")).isEmpty();

            Document saved = reader.open("/oscarReport/ViewManageDemographicQueryFavourites")
                    .render(DemographicReportPagesJspIntegrationTest::signIn).assertOk().document();
            assertThat(saved.select("tr td:last-child").eachText()).containsExactly(NAME, "FAKE other");
            assertThat(saved.select("input")).isEmpty();
        }
    }

    private static void tick(Document page, String... columns) {
        for (String column : columns) {
            page.select("input[name=select][value=" + column + "]").attr("checked", "");
        }
    }

    private static Document page(String address) throws Exception {
        return server.open(address).render(DemographicReportPagesJspIntegrationTest::signIn).assertOk().document();
    }

    private static Document press(Document page, String label) throws Exception {
        Element button = page.selectFirst("input[type=submit][value=" + label + "]");
        return request(button.closest("form"), button).render(DemographicReportPagesJspIntegrationTest::signIn).assertOk()
                .document();
    }

    /** What the browser sends for this button: to its own address, or to the one of the form. */
    private static JspRenderServer.Request request(Element form, Element button) {
        String action = button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action");
        JspRenderServer.Request request = server.open(action.substring(JspRenderServer.CONTEXT_PATH.length()));
        if (form.attr("method").equalsIgnoreCase("post")) {
            request.post();
        }
        for (Element field : form.select("input[name]:not([type=submit], [type=checkbox], [type=radio]), input[checked][name],"
                + " textarea[name]")) {
            request.parameter(field.attr("name"), field.val());
        }
        for (Element choice : form.select("select[name]")) {
            Element chosen = choice.selectFirst("option[selected]") == null ? choice.selectFirst("option")
                    : choice.selectFirst("option[selected]");
            request.parameter(choice.attr("name"), chosen.val());
        }
        return request;
    }

    private static void signIn(jakarta.servlet.http.HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
        PageServletFixture.signIn(request.getSession());
        Properties names = new Properties();
        names.setProperty("999998", "FAKE, Doctor");
        request.getSession().setAttribute("providerBean", names);
    }
}
