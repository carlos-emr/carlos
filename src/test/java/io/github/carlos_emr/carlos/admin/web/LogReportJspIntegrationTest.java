/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import java.nio.file.Path;
import java.util.List;

import org.jsoup.nodes.Document;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.dao.QueryTimeoutException;

import io.github.carlos_emr.carlos.admin.service.LogReportLoader;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.ReportProvider;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.Row;
import io.github.carlos_emr.carlos.admin.service.ServerLogLoader;
import io.github.carlos_emr.carlos.admin.service.ServerLogLoader.ServerLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Rendering and resubmission of the Security Log Report, and the log files of the server. */
@Tag("integration")
@Tag("admin")
@DisplayName("Log Admin Report page")
class LogReportJspIntegrationTest {

    private static final LogReportLoader REPORTS = mock(LogReportLoader.class);
    private static final ServerLogLoader SERVER_LOGS = mock(ServerLogLoader.class);

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), nullable(String.class))).thenReturn(true);
        server = JspRenderServer.builder(directory)
                .jsp("/WEB-INF/jsp/admin/logReport.jsp")
                .jsp("/WEB-INF/jsp/admin/oscarLogging.jsp")
                .controller(LogReportController.class, () -> new LogReportController(REPORTS, SERVER_LOGS))
                .bean(SecurityInfoManager.class, rights)
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    @BeforeEach
    void storeOneEntry() {
        doReturn(List.of(new ReportProvider("101", "FAKE Adams"), new ReportProvider("102", "FAKE <b>Baker")))
                .when(REPORTS).providersFor(any());
        doReturn(List.of(new Row("2026-01-05 09:00:00.0", "FAKE-action", "eChart", "42", "10.0.0.1", "FAKE <b>Baker", "7",
                "first\n<i>second"))).when(REPORTS).rows(any(), any(), any());
    }

    private static JspRenderServer.RenderedPage render(JspRenderServer.Request request) throws Exception {
        return request.render(setup -> PageServletFixture.signIn(setup.getSession()));
    }

    private static JspRenderServer.Request report(String provider, String content) {
        return server.open("/admin/LogReportRun").post().parameter("providerNo", provider).parameter("content", content)
                .parameter("startDate", "2026-01-01").parameter("endDate", "2026-01-31");
    }

    @ParameterizedTest
    @CsvSource({"en, could not be loaded", "es, No se pudo", "fr, n'a pas pu", "pl, Nie udało", "pt-BR, Não foi possível"})
    @DisplayName("a failed report shows a message in place of the table, in the user's language")
    void shouldShowAMessageInPlaceOfTheTable_whenTheReportFailed(String language, String words) throws Exception {
        doThrow(new QueryTimeoutException("FAKE")).when(REPORTS).rows(any(), any(), any());

        JspRenderServer.RenderedPage answer = render(report("*", "admin").header("Accept-Language", language));

        assertThat(answer.status()).isEqualTo(500);
        Document html = answer.document();
        assertThat(html.select("[role=alert]").text()).contains(words).doesNotContain("???").doesNotContain("''");
        assertThat(html.select("table")).isEmpty();
        assertThat(html.select("form[name=myform] input[name=submit]")).as("the report can be run again").hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"login, login", "admin, admin", "unknown, admin", ", admin"})
    @DisplayName("an unchanged form submits the same content filter, defaulting to Admin")
    void shouldPreserveContentType_whenResubmittingTheReport(String content, String expected) throws Exception {
        Document html = render(content == null ? server.open("/admin/LogReport") : report("101", content))
                .assertOk().document();

        FormElement form = html.expectFirstNode("form[name=myform]", FormElement.class);
        assertThat(form.attr("action")).isEqualTo(JspRenderServer.CONTEXT_PATH + "/admin/LogReportRun");
        assertThat(form.formData().stream().filter(field -> field.key().equals("content"))
                .map(field -> field.value())).containsExactly(expected);
        assertThat(form.expectFirst("[name=startDate]").val()).isEqualTo(content == null ? "" : "2026-01-01");
        assertThat(form.expectFirst("[name=endDate]").val()).isEqualTo(content == null ? "" : "2026-01-31");
        assertThat(form.select("[name=providerNo] option[selected]").eachAttr("value"))
                .isEqualTo(content == null ? List.of() : List.of("101"));
    }

    @Test
    @DisplayName("a report on all providers names the provider of each row")
    void shouldShowTheRows_whenTheReportRan() throws Exception {
        Document html = render(report("*", "admin")).assertOk().document();

        assertThat(html.select("[role=alert]")).isEmpty();
        assertThat(html.expectFirst("h4").text()).isEqualTo("All - Log Report");
        assertThat(html.select("table tr").get(1).select("td").eachText()).containsExactly("2026-01-05 09:00:00.0",
                "FAKE-action", "eChart", "42", "10.0.0.1", "FAKE <b>Baker", "7", "first <i>second");
        assertThat(html.select("table th")).hasSize(8);
        assertThat(html.select("table br")).hasSize(1);
        assertThat(html.select("table i, table b")).isEmpty();
    }

    @Test
    @DisplayName("a report on one provider names this provider above the table")
    void shouldNameTheProviderInTheHeading_ofAReportOnOne() throws Exception {
        Document html = render(report("102", "admin")).assertOk().document();

        assertThat(html.expectFirst("h4").text()).isEqualTo("FAKE <b>Baker - Log Report");
        assertThat(html.select("table th")).hasSize(7);
        assertThat(html.select("table tr").get(1).select("td")).hasSize(7);
    }

    @Test
    void shouldSayWhichDateFormatIsMeant_whenATextIsNoDate() throws Exception {
        Document html = render(server.open("/admin/LogReportRun").post().parameter("startDate", "\"FAKE"))
                .assertOk().document();

        assertThat(html.select("[role=alert]").text()).isEqualTo("Invalid date format. Please use YYYY-MM-DD.");
        assertThat(html.expectFirst("[name=startDate]").val()).isEqualTo("\"FAKE");
    }

    @Test
    void shouldShowTheServerLogAsText_ofTheChosenDay() throws Exception {
        doReturn(new ServerLog("FAKE <script>line</script>", null)).when(SERVER_LOGS).load("mysql", "2026-04-01");

        Document html = render(server.open("/admin/ViewOscarLogging?reportDate=2026-04-01&reportType=mysql"))
                .assertOk().document();

        assertThat(html.expectFirst("#log-results").text()).isEqualTo("FAKE <script>line</script>");
        assertThat(html.expectFirst("#reportDate").val()).isEqualTo("2026-04-01");
        assertThat(html.select("#reportType option[selected]").eachAttr("value")).containsExactly("mysql");
        assertThat(html.select(".alert-danger")).isEmpty();
    }

    @Test
    void shouldSayWhyNoServerLogIsShown_whenThereIsAProblem() throws Exception {
        doReturn(new ServerLog(null, "Logging path is not configured.")).when(SERVER_LOGS).load("general", "2026-04-01");

        Document html = render(server.open("/admin/ViewOscarLogging?reportDate=2026-04-01")).assertOk().document();

        assertThat(html.select(".alert-danger").text()).isEqualTo("Logging path is not configured.");
        assertThat(html.select("#log-results")).isEmpty();
        assertThat(html.select("#logForm")).hasSize(1);
    }
}
