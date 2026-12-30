/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Vector;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.FormElement;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Rendering and resubmission of the Security Log Report. */
@Tag("integration")
@Tag("admin")
@DisplayName("Log Admin Report page")
class LogReportJspIntegrationTest {
    private static final String PAGE = "/WEB-INF/jsp/admin/logReport.jsp";

    @TempDir
    static Path directory;
    private static JspRenderServer server;

    @BeforeAll
    static void startServer() throws Exception {
        server = JspRenderServer.builder(directory).jsp(PAGE).grantRole("admin", "x").start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        if (server != null) {
            server.close();
        }
    }

    private static void setAdminSession(HttpServletRequest request) {
        request.getSession().setAttribute("user", "999998");
        request.getSession().setAttribute("userrole", "admin");
    }

    private static Document page(String language, boolean failed) throws Exception {
        return server.request(PAGE).header("Accept-Language", language)
                .parameter("startDate", "2026-01-01").parameter("endDate", "2026-01-31")
                .render(request -> {
                    setAdminSession(request);
                    if (failed) {
                        request.setAttribute("reportFailed", Boolean.TRUE);
                    } else {
                        Properties row = new Properties();
                        row.setProperty("action", "FAKE-action");
                        Vector<Properties> rows = new Vector<>();
                        rows.add(row);
                        request.setAttribute("vec", rows);
                    }
                }).assertOk().document();
    }

    @ParameterizedTest
    @CsvSource({"en, could not be loaded", "es, No se pudo", "fr, n'a pas pu", "pl, Nie udało", "pt-BR, Não foi possível"})
    @DisplayName("a failed report shows a message in place of the table, in the user's language")
    void shouldShowAMessageInPlaceOfTheTable_whenTheReportFailed(String language, String words) throws Exception {
        Document html = page(language, true);

        assertThat(html.select("[role=alert]").text()).contains(words).doesNotContain("???").doesNotContain("''");
        assertThat(html.select("table")).isEmpty();
        assertThat(html.select("form[name=myform] input[name=submit]")).as("the report can be run again").hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"login, login", "admin, admin", "unknown, admin", ", admin"})
    @DisplayName("an unchanged form submits the same content filter, defaulting to Admin")
    void shouldPreserveContentType_whenResubmittingTheReport(String content, String expected) throws Exception {
        var report = server.request(PAGE);
        if (content != null) {
            report.post().parameter("content", content);
        }
        Document html = report.render(LogReportJspIntegrationTest::setAdminSession).assertOk().document();

        FormElement form = html.expectFirstNode("form[name=myform]", FormElement.class);
        assertThat(form.formData().stream().filter(field -> field.key().equals("content"))
                .map(field -> field.value())).containsExactly(expected);
    }

    @Test
    @DisplayName("a report that ran shows its rows and no message")
    void shouldShowTheRows_whenTheReportRan() throws Exception {
        Document html = page("en", false);

        assertThat(html.select("[role=alert]")).isEmpty();
        assertThat(html.select("table").text()).contains("FAKE-action");
    }
}
