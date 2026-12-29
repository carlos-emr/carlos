/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportFilterDao;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.dao.ReportTableFieldCaptionDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.commn.service.ReportConfigurationService;
import io.github.carlos_emr.carlos.login.LoginResourceBean;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.data.RptTableFieldNameCaption;
import io.github.carlos_emr.carlos.report.gate.ReportFormCaption2Action;
import io.github.carlos_emr.carlos.report.gate.ReportFormConfig2Action;
import io.github.carlos_emr.carlos.report.gate.ReportFormDemoConfig2Action;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.CarlosConnectionFactory;
import io.github.carlos_emr.carlos.utility.CarlosDataSource;
import io.github.carlos_emr.carlos.utility.ErrorPageLogger;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import javax.sql.DataSource;
import org.apache.logging.log4j.Level;
import org.apache.struts2.ActionContext;
import org.apache.struts2.ActionSupport;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

/**
 * The shipped form report page, its settings pages and the error page in Tomcat, over a real data source
 * with one report session: how many sessions they take, and what a user sees when others hold them all.
 */
@Tag("integration")
@Tag("web")
@Tag("report")
@DisplayName("Form report when report sessions are scarce")
class ReportBusyPageJspIntegrationTest {
    private static final String REPORT = "/WEB-INF/jsp/report/reportResult.jsp";
    private static final String ERROR_PAGE = "/WEB-INF/jsp/error/errorpage.jsp";
    private static final String REFUSED_DOWNLOAD = "/WEB-INF/jsp/report-busy-fixture/download.jsp";
    private static final String REFUSED_ACTION = "/WEB-INF/jsp/report-busy-fixture/action.jsp";
    private static final String OTHER_FAILURE = "/WEB-INF/jsp/report-busy-fixture/other.jsp";
    private static final AtomicInteger LOGINS = new AtomicInteger();
    private static final ReportConfigurationService SETTINGS = mock(ReportConfigurationService.class);
    private static final ReportTableFieldCaptionDao CAPTIONS = mock(ReportTableFieldCaptionDao.class);

    /** The pages that set up a form report. Each checks the chosen column, saves, and lists the columns again. */
    private enum SettingsPage {
        FORM_FIELDS("reportFormConfig", ReportFormConfig2Action::new, "formFake", "note"),
        PATIENT_FIELDS("reportFormDemoConfig", ReportFormDemoConfig2Action::new, "demographic", "city"),
        CAPTIONS_OF_FIELDS("reportFormCaption", ReportFormCaption2Action::new, "formFake", "note");

        private final String jsp;
        private final Supplier<ActionSupport> action;
        private final String table;
        private final String column;

        SettingsPage(String name, Supplier<ActionSupport> action, String table, String column) {
            this.jsp = "/WEB-INF/jsp/report/" + name + ".jsp";
            this.action = action;
            this.table = table;
            this.column = column;
        }
    }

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
            statement.execute("CREATE TABLE demographic (demographic_no INT, city VARCHAR(40))");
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
        source.setReportMaxActive("1");
        source.setReportMaxWaiting("1");

        var item = new ReportItem();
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
        forgetTheFormList();
        var security = mock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(LoggedInInfo.class), any(), any(), (String) any())).thenReturn(true);

        server = JspRenderServer.builder(directory).jsp(REPORT, ERROR_PAGE).mapErrorPage()
                // A servlet, or an action that writes its own response.
                .file(REFUSED_DOWNLOAD, """
                        <% io.github.carlos_emr.carlos.report.data.ReportBusyNotice.send(request, response,
                                new io.github.carlos_emr.carlos.utility.ReportCapacityException()); %>""")
                // What the exception interceptor leaves for the action's "error" result.
                .file(REFUSED_ACTION, """
                        <% response.setStatus(503);
                           request.setAttribute(io.github.carlos_emr.carlos.report.data.ReportBusyNotice.ATTRIBUTE, true);
                           request.getRequestDispatcher("/WEB-INF/jsp/error/errorpage.jsp").forward(request, response); %>""")
                .file(OTHER_FAILURE, "<% response.sendError(503, \"FAKE technical detail\"); %>")
                // The error page's branding bean reads its settings into static fields when it is loaded.
                .isolateClass(LoginResourceBean.class).isolateClass(AcceptableUseAgreementManager.class)
                .bean(PropertyDao.class, mock(PropertyDao.class))
                .grantRole("doctor", "r", security)
                .bean(DataSource.class, source)
                .bean(ReportItemDao.class, items)
                .bean(ReportConfigDao.class, configuration)
                .bean(ReportConfigurationService.class, SETTINGS)
                .bean(ReportTableFieldCaptionDao.class, CAPTIONS)
                .bean(ReportFilterDao.class, mock(ReportFilterDao.class))
                .bean(EncounterFormDao.class, forms)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        try {
            if (server != null) server.close();
            if (source != null) source.close();
        } finally {
            forgetTheFormList();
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
        try (var _ = new OtherReports();
             var refusals = LogCapture.forLogger(ReportBusyNotice.class);
             var failures = LogCapture.forLogger(ErrorPageLogger.class)) {
            var page = report(language);

            assertThat(page.status()).isEqualTo(503);
            assertBusy(page, language);
            assertThat(page.document().select("#report-busy").text()).startsWith(start);
            assertThat(refusals.events()).singleElement().satisfies(event ->
                    assertThat(event.getLevel()).isEqualTo(Level.WARN));
            assertThat(failures.events()).isEmpty();
        }
        report(language).assertOk();
    }

    @ParameterizedTest
    @EnumSource
    void shouldShowTheSavedSettings_whenOtherReportsFillTheServerMeanwhile(SettingsPage settings) throws Exception {
        clearInvocations(SETTINGS, CAPTIONS);
        int before = LOGINS.get();
        var others = new AtomicReference<OtherReports>();

        JspRenderServer.RenderedPage page;
        try {
            page = server.request(settings.jsp).post().parameter("id", "7").parameter("submit", "Add")
                    .parameter("tableName", settings.table).parameter("selField", "FAKE caption|" + settings.column)
                    .parameter("name", settings.column).parameter("caption", "FAKE caption")
                    .render(request -> {
                        signIn(request);
                        assertThat(run(settings.action, request)).isEqualTo(ActionSupport.SUCCESS);
                        others.set(new OtherReports());
                    });
        } finally {
            if (others.get() != null) others.get().close();
        }

        page.assertOk();
        assertThat(page.document().select("option[value$=|" + settings.column + "], input[name=name][value="
                + settings.column + "]")).hasSize(1);
        assertThat(saves(SETTINGS, "insertWithOrder") + saves(CAPTIONS, "persist")).isOne();
        assertThat(LOGINS.get() - before).as("this page, and the two other reports").isEqualTo(3);
    }

    private static String run(Supplier<ActionSupport> action, HttpServletRequest request) throws Exception {
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), new LoggedInInfo());
        ActionContext.of().withServletRequest(request).withServletResponse(new MockHttpServletResponse()).bind();
        try {
            return action.get().execute();
        } finally {
            ActionContext.clear();
        }
    }

    private static long saves(Object mock, String method) {
        return mockingDetails(mock).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals(method)).count();
    }

    /** Two other reports. One holds the only session, and the other has the only place in line. */
    private static final class OtherReports implements AutoCloseable {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Connection running;
        private final Future<?> next;

        private OtherReports() throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            running = source.openReportConnection(deadline);
            next = executor.submit(() -> {
                source.openReportConnection(deadline).close();
                return null;
            });
            while (source.getReportMetrics().waiting() == 0 && System.nanoTime() < deadline) Thread.sleep(5);
        }

        @Override public void close() throws Exception {
            try (executor) {
                running.close();
                next.get(30, TimeUnit.SECONDS);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {REFUSED_DOWNLOAD, REFUSED_ACTION})
    void shouldShowTheSameMessage_forADownloadOrAnAction(String page) throws Exception {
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
        return server.request(REPORT).parameter("id", "7").header("Accept-Language", language)
                .render(ReportBusyPageJspIntegrationTest::signIn);
    }

    private static void signIn(HttpServletRequest request) {
        request.getSession().setAttribute("userrole", "doctor");
        request.getSession().setAttribute("user", "999998");
    }

    /** The class keeps the DAO it saw first, which may be another test's. */
    private static void forgetTheFormList() {
        ReflectionTestUtils.setField(RptTableFieldNameCaption.class, "encounterFormDao", null);
    }

    private static void assertBusy(JspRenderServer.RenderedPage page, String language) {
        String message = ResourceBundle.getBundle("oscarResources", Locale.of(language)).getString("report.busy");
        assertThat(page.document().select("#report-busy[role=alert]")).singleElement()
                .satisfies(notice -> assertThat(notice.text()).isEqualTo(message));
        assertThat(page.body()).contains("CARLOS Error: 503");
    }
}
