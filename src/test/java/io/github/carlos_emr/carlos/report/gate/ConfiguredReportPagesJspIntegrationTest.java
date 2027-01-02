/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.gate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.ReportFilter;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.service.ConfiguredReportService;
import io.github.carlos_emr.carlos.report.service.ConfiguredReportService.Table;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The page with the filters of a configured report, whose two buttons are pressed as a browser does it, and its result. */
@Tag("integration")
@Tag("report")
class ConfiguredReportPagesJspIntegrationTest {

    private static final String NAME = "FAKE <report> & \"more\"";
    private static final String SCRIPT = "if (1 < 2 && document.baseurl) { window.fakeFilter = \"ready\"; }";
    /** The rows of the result: the page has other tables around it. */
    private static final String ROWS = "table[data-carlos-table] tbody tr";
    private static final ReportItemDao REPORTS = mock(ReportItemDao.class);
    private static final ConfiguredReportService SERVICE = mock(ConfiguredReportService.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), any(), any(), any())).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/report/reportFilter.jsp", "/WEB-INF/jsp/report/reportResult.jsp")
                .bean(OscarLogDao.class, mock(OscarLogDao.class))
                .controller(ConfiguredReportController.class, () -> new ConfiguredReportController(REPORTS, SERVICE))
                .grantRole("doctor", "x", security)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneReport() throws Exception {
        reset(REPORTS, SERVICE);
        ReportItem report = new ReportItem();
        report.setId(7);
        report.setReportName(NAME);
        when(REPORTS.find(7)).thenReturn(report);
        when(SERVICE.filters(7)).thenReturn(List.of(filter(1, "FAKE <b>first</b>", SCRIPT), filter(2, "FAKE second", null)));
        when(SERVICE.run(anyInt(), any(), any())).thenReturn(new Table(
                List.of("Name <b>&\"", "Amount", "Date"), List.of(Arrays.asList("<b>FAKE</b>", "10", "31/12/2025"), Arrays.asList(null, "", "x"))));
        when(SERVICE.csv(any())).thenReturn("FAKE file".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void shouldAskForTheFilters_withTheFirstOneTicked() throws Exception {
        JspRenderServer.RenderedPage response = server.open("/report/ViewReportFilter").parameter("id", "7")
                .header("Accept-Language", "en")
                .render(ConfiguredReportPagesJspIntegrationTest::signIn)
                .assertOk();
        Document page = response.document();

        assertThat(page.select("th").text()).isEqualTo(NAME);
        assertThat(page.select("input[type=checkbox]").eachAttr("name")).containsExactly("filter_1", "filter_2");
        assertThat(page.select("input[type=checkbox][checked]").eachAttr("name")).containsExactly("filter_1");
        assertThat(page.select("form tr td:nth-child(2)").eachText()).containsExactly("FAKE <b>first</b>", "FAKE second");
        assertThat(page.select("form[name=baseurl]")).hasSize(1);
        // Stored filter JavaScript is no longer emitted inline so strict CSP script-src 'self' holds.
        assertThat(response.header("Content-Security-Policy").orElse(""))
                .contains("script-src 'self'; script-src-attr 'none'");
        assertThat(page.select("script:not([src])")).isEmpty();
        assertThat(response.body()).doesNotContain(SCRIPT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pl", "pt-BR"})
    void shouldAnswerWithTheFileOrThePage_asTheButtonSays(String language) throws Exception {
        Document page = draw(server.open("/report/ViewReportFilter").parameter("id", "7"), language);
        Elements buttons = page.select("form[name=baseurl] button[type=submit]");
        assertThat(buttons).hasSize(2);

        assertThat(press(buttons.first(), language).render(ConfiguredReportPagesJspIntegrationTest::signIn).assertOk()
                .document().select(ROWS)).hasSize(2);
        JspRenderServer.RenderedPage file = press(buttons.last(), language).render(ConfiguredReportPagesJspIntegrationTest::signIn).assertOk();

        assertThat(file.body()).isEqualTo("FAKE file");
        assertThat(file.header("Content-Type").orElseThrow()).startsWith("text/csv");
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Set<String>> ticked = ArgumentCaptor.forClass(Set.class);
        verify(SERVICE, times(2)).run(eq(7), ticked.capture(), any());
        assertThat(ticked.getAllValues()).allSatisfy(filters -> assertThat(filters).containsExactly("1"));
    }

    @Test
    void shouldShowTheRows_withKeysToSortThem() throws Exception {
        Document page = draw(server.open("/report/ViewReportResult").parameter("id", "7"), "en");

        assertThat(page.select("th [data-table-sort]").eachText()).containsExactly("Name <b>&\"", "Amount", "Date");
        assertThat(page.select(ROWS + " td").eachText()).startsWith("<b>FAKE</b>", "10", "31/12/2025");
        assertThat(page.select(ROWS + " b")).isEmpty();
        assertThat(page.select(ROWS + ":first-child td").eachAttr("data-sort-type")).containsExactly("text", "number", "date");
        assertThat(page.select(ROWS + ":first-child td").eachAttr("data-sort-value")).containsExactly("<b>FAKE</b>", "10", "1767139200000");
        assertThat(page.select(ROWS + ":last-child td").first().text().replace("\u00a0", "")).isEmpty();
        assertThat(page.select("a[href$=/report/ViewReportFilter?id=7]")).hasSize(1);
    }

    private static ReportFilter filter(int number, String description, String script) {
        ReportFilter filter = new ReportFilter();
        filter.setOrderNo(number);
        filter.setDescription(description);
        filter.setJavascript(script);
        return filter;
    }

    /** What a browser sends when this button is pressed. */
    private static JspRenderServer.Request press(Element button, String language) {
        Element form = button.closest("form");
        String action = button.hasAttr("formaction") ? button.attr("formaction") : form.attr("action");
        assertThat(form.attr("method")).isEqualTo("post");
        JspRenderServer.Request request = server.open(action.substring(JspRenderServer.CONTEXT_PATH.length())).post()
                .header("Accept-Language", language);
        for (Element field : form.select("input[type=hidden][name], input[type=checkbox][checked]")) {
            request.parameter(field.attr("name"), field.hasAttr("value") ? field.val() : "on");
        }
        return request;
    }

    private static Document draw(JspRenderServer.Request request, String language) throws Exception {
        return request.header("Accept-Language", language).render(ConfiguredReportPagesJspIntegrationTest::signIn).assertOk().document();
    }

    private static void signIn(HttpServletRequest request) {
        PageServletFixture.signIn(request.getSession());
        request.getSession().setAttribute("userrole", "doctor");
    }
}
