/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.login.LoginResourceBean;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.mocks.MockInvocationReleaseExtension;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.ErrorPageLogger;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import org.apache.logging.log4j.Level;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Renders the shared error page as Tomcat's Jasper compiles it, for a report page that fails.
 *
 * <p>Six report pages name the error page in their own {@code errorPage} directive. Their failure never
 * reaches the Struts exception mapping: Jasper sets status 500 and hands the exception straight to this
 * page. It must still tell a report that was refused from one that is broken.</p>
 *
 * @since 2026-12-28
 */
@DisplayName("Error page for a refused report")
@Tag("integration")
@Tag("report")
@ExtendWith(MockInvocationReleaseExtension.class)
class ErrorPageReportRefusalJspIntegrationTest {
    private static final String ERROR_PAGE = "/WEB-INF/jsp/error/errorpage.jsp";
    private static final String FAILING_PAGE = "/WEB-INF/jsp/failing.jsp";
    private static final String FAILURE = "test.failure";

    @TempDir
    static Path directory;
    private static JspRenderServer server;
    private static String documentDirectory;

    @BeforeAll
    static void startServer() throws Exception {
        // The page's support contact comes from a file below the document directory; there is none here.
        documentDirectory = CarlosProperties.getInstance().getProperty("BASE_DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", directory.toString());
        server = JspRenderServer.builder(directory)
                .jsp(ERROR_PAGE)
                .isolateClass(LoginResourceBean.class).isolateClass(AcceptableUseAgreementManager.class)
                .bean(PropertyDao.class, mock(PropertyDao.class))
                .file(FAILING_PAGE, "<%@ page errorPage=\"" + ERROR_PAGE + "\" contentType=\"text/html; charset=UTF-8\" %>"
                        + "<p>Half a report</p><% if (true) throw (RuntimeException) request.getAttribute(\"" + FAILURE + "\"); %>")
                .start();
    }

    @AfterAll
    static void stopServer() throws Exception {
        try {
            if (server != null) {
                server.close();
            }
        } finally {
            if (documentDirectory == null) {
                CarlosProperties.getInstance().remove("BASE_DOCUMENT_DIR");
            } else {
                CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", documentDirectory);
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"en", "fr-CA", "es", "pl", "pt-BR"})
    @DisplayName("should say in the reader's language that the server is busy, with status 503 and no log entry")
    void shouldAskTheUserToTryAgain_whenNoReportSessionWasFree(String language) throws Exception {
        String message = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language)).getString("report.busy");

        JspRenderServer.RenderedPage page;
        try (LogCapture logs = LogCapture.forLogger(ErrorPageLogger.class)) {
            page = render(language, new IllegalStateException("Form report columns could not be read",
                    new ReportCapacityException(4, 20)));
            assertThat(logs.events()).isEmpty();
        }

        assertThat(page.status()).isEqualTo(503);
        Document html = page.document();
        assertThat(html.selectFirst("#report-limit").text()).isEqualTo(message);
        assertThat(html.selectFirst("#error-code > p").text()).isEqualTo("CARLOS Error: 503");
        assertThat(html.text()).doesNotContain("Half a report", "ReportCapacityException", "Form report columns");
        assertThat(html.select("#incident-reference")).isEmpty();
    }

    @Test
    @DisplayName("should have its own wording of the busy message in each of the five languages")
    void shouldTranslateTheBusyMessage_forEveryLanguage() {
        Set<String> wordings = new HashSet<>();
        for (String language : new String[] {"en", "fr", "es", "pl", "pt-BR"}) {
            wordings.add(ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language)).getString("report.busy"));
        }
        assertThat(wordings).hasSize(5).allSatisfy(wording -> assertThat(wording).isNotBlank());
    }

    @Test
    @DisplayName("should name the limit and keep status 500 when a limit stopped the page's report")
    void shouldNameTheLimit_whenALimitStoppedTheReport() throws Exception {
        JspRenderServer.RenderedPage page = render("en", new IllegalStateException("Form report columns could not be read",
                new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30)));

        assertThat(page.status()).isEqualTo(500);
        assertThat(page.document().selectFirst("#report-limit").text()).contains("30", "configured_report.timeout_seconds");
    }

    @Test
    @DisplayName("should keep status 500, say nothing about limits and log the trace for any other failure")
    void shouldStayAnOrdinaryError_whenTheReportIsBroken() throws Exception {
        try (LogCapture logs = LogCapture.forLogger(ErrorPageLogger.class)) {
            JspRenderServer.RenderedPage page = render("en", new IllegalStateException("broken report"));

            assertThat(page.status()).isEqualTo(500);
            assertThat(page.document().select("#report-limit")).isEmpty();
            assertThat(logs.events()).singleElement().satisfies(event -> assertThat(event.getLevel()).isEqualTo(Level.ERROR));
        }
    }

    @Test
    @DisplayName("should answer 503 when an action refused the report and forwarded here")
    void shouldAnswerServiceUnavailable_whenAnActionPublishedTheRefusal() throws Exception {
        JspRenderServer.RenderedPage page = server.render(ERROR_PAGE,
                request -> ReportLimitNotice.publish(request, new ReportCapacityException(4, 20)));

        assertThat(page.status()).isEqualTo(503);
        assertThat(page.document().select("#report-limit")).hasSize(1);
    }

    private static JspRenderServer.RenderedPage render(String language, RuntimeException failure) throws Exception {
        return server.request(FAILING_PAGE).header("Accept-Language", language)
                .render(request -> request.setAttribute(FAILURE, failure));
    }
}
