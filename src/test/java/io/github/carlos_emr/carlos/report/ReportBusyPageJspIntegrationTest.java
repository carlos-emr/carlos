/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportFilterDao;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.login.LoginResourceBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.data.RptReportCreator;
import io.github.carlos_emr.carlos.report.gate.ConfiguredReportController;
import io.github.carlos_emr.carlos.report.pageUtil.RptFormQuery;
import io.github.carlos_emr.carlos.report.service.ConfiguredReportService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.CarlosConnectionFactory;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import io.github.carlos_emr.carlos.utility.ErrorPageLogger;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The shipped form report page and error page in Tomcat, over a real data source with one report
 * session: how many sessions a report takes, and what its user sees when others hold them all.
 */
@Tag("integration")
@Tag("web")
@Tag("report")
@DisplayName("Form report when report sessions are scarce")
class ReportBusyPageJspIntegrationTest {
    private static final String REPORT = "/report/ViewReportResult";
    private static final String ERROR_PAGE = "/WEB-INF/jsp/error/errorpage.jsp";
    private static final String REFUSED_DOWNLOAD = "/WEB-INF/jsp/report-busy-fixture/download.jsp";
    private static final String REFUSED_PAGE = "/WEB-INF/jsp/report-busy-fixture/action.jsp";
    private static final String OTHER_FAILURE = "/WEB-INF/jsp/report-busy-fixture/other.jsp";
    private static final AtomicInteger LOGINS = new AtomicInteger();

    @TempDir
    static Path directory;
    private static String documentsBefore;
    private static CarlosDataSource source;
    private static JspRenderServer server;

    @BeforeAll
    static void startAReportOverOneTable() throws Exception {
        documentsBefore = CarlosProperties.getInstance().getProperty("BASE_DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", directory.toString());
        String url = "jdbc:h2:mem:" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1";
        try (var connection = DriverManager.getConnection(url, "sa", ""); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE formFake (ID INT, demographic_no INT, formCreated DATE, note VARCHAR(40))");
            statement.execute("INSERT INTO formFake VALUES (1, 41, DATE '2026-01-01', 'FAKE first version'), "
                    + "(2, 41, DATE '2026-01-01', 'FAKE latest version'), (3, 42, DATE '2026-01-02', 'FAKE other patient')");
        }
        source = new CarlosDataSource() {
            @Override
            protected CarlosConnectionFactory createConnectionFactory() throws SQLException {
                LOGINS.incrementAndGet();
                return super.createConnectionFactory();
            }
        };
        source.setDriverClassName("org.h2.Driver");
        source.setUrl(url);
        source.setUsername("sa");
        source.setPassword("");
        source.setReportMaxActive(1);

        var item = new ReportItem();
        item.setId(7);
        item.setReportName("FAKE form report");
        var items = mock(ReportItemDao.class);
        when(items.find(7)).thenReturn(item);
        var field = new ReportConfig();
        field.setTableName("formFake");
        field.setName("note");
        var configuration = mock(ReportConfigDao.class);
        when(configuration.findByReportId(7)).thenReturn(List.of(field));
        when(configuration.findTableNames(7)).thenReturn(List.of("formFake"));
        when(configuration.findByReportIdAndSave(7, "default")).thenReturn(List.of(field));
        var form = new EncounterForm();
        form.setFormTable("formFake");
        var forms = mock(EncounterFormDao.class);
        when(forms.findAll()).thenReturn(List.of(form));
        var filters = mock(ReportFilterDao.class);
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);

        server = JspRenderServer.builder(directory).jsp(ERROR_PAGE).mapErrorPage()
                // A servlet, or a controller that writes its own response.
                .file(REFUSED_DOWNLOAD, """
                        <% io.github.carlos_emr.carlos.report.data.ReportBusyNotice.send(request, response,
                                new io.github.carlos_emr.carlos.utility.ReportCapacityException()); %>""")
                // What the error handling of the pages leaves for the error page.
                .file(REFUSED_PAGE, """
                        <% response.setStatus(503);
                           request.setAttribute(io.github.carlos_emr.carlos.report.data.ReportBusyNotice.ATTRIBUTE, true);
                           request.getRequestDispatcher("/WEB-INF/jsp/error/errorpage.jsp").forward(request, response); %>""")
                .file(OTHER_FAILURE, "<% response.sendError(503, \"FAKE technical detail\"); %>")
                // The error page's branding bean reads its settings into static fields when it is loaded.
                .isolateClass(LoginResourceBean.class).isolateClass(AcceptableUseAgreementManager.class)
                .bean(PropertyDao.class, mock(PropertyDao.class))
                .grantRole("doctor", "r", security)
                .bean(DataSource.class, source)
                .controller(ConfiguredReportController.class, () -> {
                    var query = new RptFormQuery(new RptReportCreator(configuration, forms), filters, forms);
                    return new ConfiguredReportController(items, new ConfiguredReportService(configuration, filters, query));
                })
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        try {
            if (server != null) server.close();
            if (source != null) source.close();
        } finally {
            if (documentsBefore == null) CarlosProperties.getInstance().remove("BASE_DOCUMENT_DIR");
            else CarlosProperties.getInstance().setProperty("BASE_DOCUMENT_DIR", documentsBefore);
        }
    }

    @Test
    void shouldLogInToTheDatabaseOnce_forAWholeFormReport() throws Exception {
        int before = LOGINS.get();

        var page = report("en").assertOk();

        assertThat(page.document().select("tbody td").eachText())
                .contains("FAKE latest version", "FAKE other patient").doesNotContain("FAKE first version");
        assertThat(LOGINS.get() - before).isEqualTo(1);
        assertThat(source.getReportMetrics().active()).isZero();
    }

    @ParameterizedTest
    @CsvSource({"en, The server is busy", "fr, Le serveur"})
    void shouldSayTheServerIsBusy_whenEveryReportSessionIsInUse(String language, String start) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
        try (var others = Executors.newSingleThreadExecutor();
             var running = source.openReportConnection(deadline);
             var refusals = LogCapture.forLogger(IncidentLog.class);
             var failures = LogCapture.forLogger(ErrorPageLogger.class)) {
            var next = others.submit(() -> {
                source.openReportConnection(deadline).close();
                return null;
            });
            while (source.getReportMetrics().waiting() == 0 && System.nanoTime() < deadline) Thread.sleep(5);

            var page = report(language);

            assertThat(page.status()).isEqualTo(503);
            assertBusy(page, language);
            assertThat(page.document().select("#report-busy").text()).startsWith(start);
            assertThat(refusals.events()).singleElement().satisfies(event ->
                    assertThat(event.getLevel()).isEqualTo(Level.WARN));
            assertThat(failures.events()).isEmpty();
            running.close();
            next.get(30, TimeUnit.SECONDS);
        }
        report(language).assertOk();
    }

    @ParameterizedTest
    @ValueSource(strings = {REFUSED_DOWNLOAD, REFUSED_PAGE})
    void shouldShowTheSameMessage_forADownloadOrAPage(String page) throws Exception {
        var refused = server.request(page).render(request -> { });

        assertThat(refused.status()).isEqualTo(503);
        assertBusy(refused, "en");
    }

    @Test
    void shouldNotBlameOtherReports_forAnotherUnavailablePage() throws Exception {
        var page = server.request(OTHER_FAILURE).parameter(ReportBusyNotice.ATTRIBUTE, "true").render(request -> { });

        assertThat(page.status()).isEqualTo(503);
        assertThat(page.body()).contains("CARLOS Error: 503").doesNotContain("report-busy", "FAKE technical detail");
    }

    private static JspRenderServer.RenderedPage report(String language) throws Exception {
        return server.open(REPORT).parameter("id", "7").header("Accept-Language", language).render(request -> {
            PageServletFixture.signIn(request.getSession());
            request.getSession().setAttribute("userrole", "doctor");
        });
    }

    private static void assertBusy(JspRenderServer.RenderedPage page, String language) {
        String message = ResourceBundle.getBundle("oscarResources", Locale.of(language)).getString("report.busy");
        assertThat(page.document().select("#report-busy[role=alert]")).singleElement()
                .satisfies(notice -> assertThat(notice.text()).isEqualTo(message));
        assertThat(page.body()).contains("CARLOS Error: 503");
    }
}
