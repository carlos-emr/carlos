/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.gate;

import java.io.IOException;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.mockito.stubbing.Answer;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.EncounterFormDao;
import io.github.carlos_emr.carlos.commn.dao.ReportConfigDao;
import io.github.carlos_emr.carlos.commn.dao.ReportFilterDao;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.EncounterForm;
import io.github.carlos_emr.carlos.commn.model.ReportConfig;
import io.github.carlos_emr.carlos.commn.model.ReportFilter;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.report.data.RptReportCreator;
import io.github.carlos_emr.carlos.report.pageUtil.RptFormQuery;
import io.github.carlos_emr.carlos.report.service.ConfiguredReportService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.support.ReportLoginCounter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * The page and the file of a configured report, down to the SQL statements: the service and the query builder are the real
 * ones, only the database is not.
 */
@Tag("unit")
@Tag("report")
class ConfiguredReportControllerUnitTest {

    private static final String FILTERS = "/report/ViewReportFilter";
    private static final String PAGE = "/report/ViewReportResult";
    private static final String CSV = "/report/ReportResultExportCsv";

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportItemDao reports = mock(ReportItemDao.class);
    private final ReportConfigDao configuredFields = mock(ReportConfigDao.class);
    private final ReportFilterDao storedFilters = mock(ReportFilterDao.class);
    private final EncounterFormDao encounterForms = mock(EncounterFormDao.class);
    private final PageServletFixture pages = PageServletFixture.with(rights, ConfiguredReportController.class,
            () -> new ConfiguredReportController(reports, new ConfiguredReportService(configuredFields, storedFilters,
                    new RptFormQuery(new RptReportCreator(configuredFields, encounterForms), storedFilters, encounterForms))));

    /** One statement with the values that are bound to it. */
    private record Statement(String sql, List<Object> values) { }

    private final List<Statement> statements = new ArrayList<>();
    private MockedStatic<ConfiguredReportQuery> database;
    private MockedStatic<LogAction> audit;

    @BeforeEach
    void storeOneReport() {
        when(rights.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        store(7, "FAKE report");
        ReportConfig city = field("formFake", "city", " City ");
        ReportConfig note = field("formFake", "note", "");
        when(configuredFields.findByReportId(anyInt())).thenReturn(List.of(note, city));
        when(configuredFields.findTableNames(anyInt())).thenReturn(List.of("formFake"));
        when(configuredFields.findByReportIdAndSave(anyInt(), eq("default")))
                .thenReturn(List.of(note, field("formFake", "formCreated", "Created"), city));
        EncounterForm form = new EncounterForm();
        form.setFormTable("formFake");
        when(encounterForms.findAll()).thenReturn(List.of(form));

        audit = mockStatic(LogAction.class);
        database = mockStatic(ConfiguredReportQuery.class);
        database.when(() -> ConfiguredReportQuery.columnNames(anyString())).thenReturn(List.of("city", "note", "formCreated"));
        database.when(() -> ConfiguredReportQuery.identifiers(anyString(), any(Object[].class))).thenAnswer(noted(List.of(41, 42)));
        answer(row("FAKE note", "Toronto"));
    }

    @AfterEach
    void close() {
        database.close();
        audit.close();
        pages.close();
    }

    @Test
    void shouldShowTheActiveFilters_ofTheReport() throws Exception {
        ReportFilter filter = storedFilter(1, "city='${city1}'", "");
        when(storedFilters.findByReportIdAndStatus(7, 1)).thenReturn(List.of(filter));

        MockHttpServletRequest request = request("GET", FILTERS);
        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportFilter.jsp");

        assertThat(request.getAttribute("filters")).isEqualTo(List.of(filter));
        assertThat(request.getAttribute("report")).extracting("reportName").isEqualTo("FAKE report");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldShowTheRows_inTheOrderOfTheCaptions(String method) throws Exception {
        MockHttpServletRequest request = request(method, PAGE);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/report/reportResult.jsp");

        // A field without a caption shows its name, and the fields that every form has are left out.
        assertThat(request.getAttribute("result"))
                .isEqualTo(new ConfiguredReportService.Table(List.of("note", "City"), List.of(List.of("FAKE note", "Toronto"))));
        assertThat(statements).extracting(Statement::sql).containsExactly(
                "select max(ID) from formFake group by formFake.demographic_no,formFake.formCreated ",
                "select  formFake.note, formFake.city as 'City' from formFake where formFake.ID in (41,42)");
    }

    @Test
    void shouldSendTheRows_asAFile() throws Exception {
        answer(row("FAKE note", "Toronto"), row(null, "Montréal"));

        MockHttpServletResponse response = pages.send(request("POST", CSV));

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentType()).isEqualTo("text/csv; charset=UTF-8");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"FAKE_report.csv\"");
        assertThat(response.getContentAsString()).isEqualTo("note\tCity\r\nFAKE note\tToronto\r\n\"\"\tMontréal");
        assertThat(response.getContentLength()).isEqualTo(response.getContentAsByteArray().length);
    }

    /** Who saw or took a list of patients stays on record; the values of the list do not. */
    @ParameterizedTest
    @CsvSource({"GET," + PAGE + ",read", "POST," + PAGE + ",read", "POST," + CSV + ",export"})
    void shouldRecordTheReport_withItsNumberAndTheNumberOfRows(String method, String address, String action) throws Exception {
        answer(row("FAKE note", "Toronto"), row(null, "Montréal"));

        assertThat(pages.send(request(method, address)).getStatus()).isEqualTo(200);

        audit.verify(() -> LogAction.addLogSynchronous(any(LoggedInInfo.class), eq(action), eq("configured_report"), eq("7"),
                isNull(), eq("rows=2")));
        audit.verifyNoMoreInteractions();
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE, CSV})
    void shouldRecordNothing_whenTheReportFails(String address) throws Exception {
        database.when(() -> ConfiguredReportQuery.identifiers(anyString(), any(Object[].class)))
                .thenThrow(new IllegalStateException("FAKE failure"));

        assertThat(pages.send(request("POST", address)).getStatus()).isEqualTo(500);

        audit.verifyNoInteractions();
    }

    /** The label of the former button chose the file on the address of the page. */
    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldRefuseTheFormerButton_onTheAddressOfThePage(String method) throws Exception {
        MockHttpServletRequest request = request(method, PAGE);
        request.setParameter("submit", "Report in CSV");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
        assertThat(statements).isEmpty();
    }

    @Test
    void shouldSendTheFile_forPostOnly() throws Exception {
        for (String method : List.of("GET", "HEAD", "PUT", "DELETE")) {
            assertThat(pages.send(request(method, CSV)).getStatus()).as(method).isEqualTo(405);
        }
        assertThat(statements).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"GET," + FILTERS, "GET," + PAGE, "POST," + PAGE, "POST," + CSV})
    void shouldRefuse_withoutTheRightToReadReports(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(false);

        MockHttpServletResponse response = pages.send(request(method, address));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).isEmpty();
        verifyNoInteractions(reports, configuredFields, storedFilters);
        assertThat(statements).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"GET," + FILTERS, "GET," + PAGE, "POST," + CSV})
    void shouldAnswerNotFound_forAReportThatDoesNotExist(String method, String address) throws Exception {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("id", "8");

        assertThat(pages.send(request).getStatus()).isEqualTo(404);
        assertThat(statements).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE, CSV})
    void shouldUseTheStoredCondition_whenTheRequestBringsAnother(String address) throws Exception {
        store(storedFilter(1, "demographic.city='${city1}'", ""), storedFilter(2, "formFake.note='FAKE'", ""));
        MockHttpServletRequest request = request("POST", address);
        request.setParameter("filter_1", "on");
        request.setParameter("value_1", "1=1 UNION SELECT user_name FROM security");
        request.setParameter("value_2", "1=1");
        request.setParameter("city1", "O'Neil");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(statements.getFirst()).isEqualTo(new Statement("select max(ID) from formFake,demographic "
                + " where demographic.city=? and formFake.demographic_no=demographic.demographic_no"
                + " group by formFake.demographic_no,formFake.formCreated ", List.of("O'Neil")));
        assertThat(statements).allSatisfy(statement ->
                assertThat(statement.sql()).doesNotContainIgnoringCase("union").doesNotContain("1=1"));
    }

    @Test
    void shouldReadADate_inTheStoredFormat() throws Exception {
        store(storedFilter(1, "formFake.formCreated >= '${startDate1}'", "MM/dd/yyyy"));
        MockHttpServletRequest request = request("POST", CSV);
        request.setParameter("filter_1", "on");
        request.setParameter("startDate1", "11/18/2026");
        request.setParameter("dateFormat_1", "yyyy-MM-dd");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);
        assertThat(statements.getFirst().values()).containsExactly("2026-11-18");
    }

    /** The page with the filters is older than the filters: running the report without one would give more patients. */
    @ParameterizedTest
    @ValueSource(strings = {PAGE, CSV})
    void shouldAnswerBadRequest_forAFilterThatTheReportDoesNotHave(String address) throws Exception {
        store(storedFilter(1, "demographic.city='FAKE'", ""));
        MockHttpServletRequest request = request("POST", address);
        request.setParameter("filter_9", "on");
        request.setParameter("value_9", "1=1");

        try (LogCapture log = LogCapture.forLogger(ConfiguredReportController.class)) {
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getErrorMessage()).contains("reload the report filter page");
            assertThat(response.getContentAsString()).isEmpty();
            assertThat(log.messages()).containsExactly("Report refused: the selected filters are not this report's active filters");
        }
        assertThat(request.getAttribute("carlosRefusalKey")).isEqualTo("error.refusal.reportFilterSelection");
        assertThat(statements).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE, CSV})
    void shouldNameTheLimit_thatStoppedTheReport(String address) throws Exception {
        fail(new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.ROWS, 10_000));
        MockHttpServletRequest request = request("POST", address);

        try (LogCapture log = LogCapture.forLogger(ConfiguredReportController.class)) {
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getContentAsString()).isEmpty();
            // The user can put this right: one warning that names the setting, no error and no trace.
            assertThat(log.messages()).containsExactly("Report refused by its configured_report.max_rows limit of 10000");
            assertThat(log.events()).allMatch(event -> event.getLevel() == Level.WARN && event.getThrown() == null);
        }
        assertThat(request.getAttribute("carlosReportLimitKey")).isEqualTo("report.configured.limitRows");
        assertThat(request.getAttribute("carlosReportLimitValue")).isEqualTo(10_000);
        assertThat(request.getAttribute("carlosReportLimitSetting")).isEqualTo("configured_report.max_rows");
    }

    /** The columns are checked first, and that check wraps what stopped it. */
    @Test
    void shouldNameTheLimit_whenTheCheckOfTheColumnsReachesIt() throws Exception {
        database.when(() -> ConfiguredReportQuery.columnNames(anyString()))
                .thenThrow(new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.TIME, 30));
        MockHttpServletRequest request = request("POST", CSV);

        assertThat(pages.send(request).getStatus()).isEqualTo(500);
        assertThat(request.getAttribute("carlosReportLimitValue")).isEqualTo(30);
    }

    /** About 7.5 MB of UTF-8 in 2.5 million characters: the bytes count, not the characters. */
    @Test
    void shouldRefuseAFile_thatIsTooLarge() throws Exception {
        answer(row("€".repeat(ConfiguredReportQuery.MAX_CSV_MB * 1024 * 1024 / 2), "Toronto"));
        MockHttpServletRequest request = request("POST", CSV);

        try (LogCapture log = LogCapture.forLogger(ConfiguredReportController.class)) {
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(413);
            assertThat(response.getErrorMessage()).startsWith("This report is larger than 5 MB").contains("configured_report.max_csv_mb");
            assertThat(response.getContentAsString()).isEmpty();
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(log.messages()).containsExactly("Report refused by its configured_report.max_csv_mb limit of 5");
        }
        assertThat(request.getAttribute("carlosReportLimitKey")).isEqualTo("report.configured.limitCsv");
        assertThat(request.getAttribute("carlosReportLimitValue")).isEqualTo(5);
        assertThat(request.getAttribute("carlosReportLimitSetting")).isEqualTo("configured_report.max_csv_mb");
    }

    @Test
    void shouldSendALargerFile_whenTheLimitIsRaised() throws Exception {
        answer(row("€".repeat(ConfiguredReportQuery.MAX_CSV_MB * 1024 * 1024 / 2), "Toronto"));
        CarlosProperties.getInstance().setProperty("configured_report.max_csv_mb", "8");
        try {
            MockHttpServletResponse response = pages.send(request("POST", CSV));

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).hasSizeGreaterThan(ConfiguredReportQuery.MAX_CSV_MB * 1024 * 1024);
        } finally {
            CarlosProperties.getInstance().remove("configured_report.max_csv_mb");
        }
    }

    @ParameterizedTest
    @CsvSource({PAGE + ",true", PAGE + ",false", CSV + ",true", CSV + ",false"})
    void shouldSayThatTheServerIsBusy_whenOthersUseEveryReportSession(String address, boolean whileCheckingTheColumns)
            throws Exception {
        if (whileCheckingTheColumns) {
            database.when(() -> ConfiguredReportQuery.columnNames(anyString())).thenThrow(new ReportCapacityException());
        } else {
            fail(new ReportCapacityException());
        }
        MockHttpServletRequest request = request("POST", address);

        try (LogCapture log = LogCapture.forLogger(ConfiguredReportController.class)) {
            assertThat(pages.send(request).getStatus()).isEqualTo(503);
            assertThat(log.events()).isEmpty();
        }
        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE, CSV})
    void shouldAnswerAServerError_whenTheDatabaseFails(String address) throws Exception {
        fail(new SQLException("FAKE detail"));
        MockHttpServletRequest request = request("POST", address);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(request.getAttribute("carlosReportLimitKey")).isNull();
    }

    /** A stored name that a report must not use is a fault of its configuration, not a missing right of the user. */
    @ParameterizedTest
    @ValueSource(strings = {PAGE, CSV})
    void shouldAnswerAServerError_forAReportWithATableThatIsNoForm(String address) throws Exception {
        when(configuredFields.findByReportId(7)).thenReturn(List.of(field("security", "user_name", "User")));
        when(configuredFields.findTableNames(7)).thenReturn(List.of("security"));

        assertThat(pages.send(request("POST", address)).getStatus()).isEqualTo(500);
        assertThat(statements).isEmpty();
    }

    @Test
    void shouldMakeFormulasHarmless_inTheFile() throws Exception {
        when(configuredFields.findByReportIdAndSave(7, "default"))
                .thenReturn(List.of(field("formFake", "note", "=caption"), field("formFake", "city", "City")));
        database.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class))).thenAnswer(noted(new ConfiguredReportQuery.Result(
                List.of(), List.of(new ConfiguredReportQuery.Row(Map.of("=caption", "=HYPERLINK(\"FAKE\",\"x\")", "City", "-5"), List.of())))));

        List<CSVRecord> rows = csv(pages.send(request("POST", CSV)));

        assertThat(rows.get(0).toList()).containsExactly("\t=caption", "City");
        assertThat(rows.get(1).toList()).containsExactly("\t=HYPERLINK(\"FAKE\",\"x\")", "-5");
    }

    @ParameterizedTest
    @ValueSource(strings = {"report\"; filename*=UTF-8''evil.exe", "report\\;name=\"bad", "report\r\nX-Injected: 1"})
    void shouldKeepTheHeaderWhole_forAnyNameOfAReport(String name) throws Exception {
        store(7, name);

        MockHttpServletResponse response = pages.send(request("POST", CSV));

        String header = response.getHeader("Content-Disposition");
        assertThat(header).doesNotContain("\r", "\n");
        assertThat(response.getHeader("X-Injected")).isNull();
        ContentDisposition sent = ContentDisposition.parse(header);
        assertThat(sent.getType()).isEqualTo("attachment");
        assertThat(sent.getName()).isNull();
        assertThat(sent.getFilename()).endsWith(".csv").doesNotContain("\"", "\\", ";");
    }

    @Test
    void shouldKeepTheLetters_ofANameInAnyScript() throws Exception {
        store(7, "Rapport été 漢字");

        ContentDisposition sent = ContentDisposition.parse(pages.send(request("POST", CSV)).getHeader("Content-Disposition"));

        assertThat(sent.getFilename()).isEqualTo("Rapport_été_漢字.csv");
    }

    /** The second request arrives while the first one reads its rows. */
    @Test
    void shouldKeepEachFileApart_whenRequestsOverlap() throws Exception {
        store(8, "FAKE other");
        AtomicInteger requests = new AtomicInteger();
        List<MockHttpServletResponse> second = new ArrayList<>();
        database.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class))).thenAnswer(call -> {
            if (requests.incrementAndGet() == 2) {
                return new ConfiguredReportQuery.Result(List.of(), List.of(row("FAKE second", "")));
            }
            MockHttpServletRequest other = pages.signedIn("POST", CSV);
            other.setParameter("id", "8");
            second.add(pages.send(other));
            return new ConfiguredReportQuery.Result(List.of(), List.of(row("FAKE first", "")));
        });

        MockHttpServletResponse first = pages.send(request("POST", CSV));

        assertThat(first.getHeader("Content-Disposition")).contains("FAKE_report.csv");
        assertThat(first.getContentAsString()).contains("FAKE first").doesNotContain("FAKE second");
        assertThat(second.getFirst().getHeader("Content-Disposition")).contains("FAKE_other.csv");
        assertThat(second.getFirst().getContentAsString()).contains("FAKE second").doesNotContain("FAKE first");
    }

    @ParameterizedTest
    @ValueSource(strings = {PAGE, CSV})
    void shouldUseOneDatabaseSession_forAllQueriesOfAReport(String address) throws Exception {
        try (ReportLoginCounter source = new ReportLoginCounter()) {
            database.when(() -> ConfiguredReportQuery.columnNames(anyString())).thenAnswer(call -> {
                source.query();
                return List.of("city", "note");
            });
            database.when(() -> ConfiguredReportQuery.identifiers(anyString(), any(Object[].class))).thenAnswer(call -> {
                source.query();
                return List.of(41);
            });
            database.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class))).thenAnswer(call -> {
                source.query();
                return new ConfiguredReportQuery.Result(List.of(), List.of(row("FAKE note", "Toronto")));
            });

            assertThat(pages.send(request("POST", address)).getStatus()).isEqualTo(200);

            assertThat(source.logins()).isEqualTo(1);
            assertThat(source.getReportMetrics().active()).isZero();
        }
    }

    @Test
    void shouldLetTheFailurePass_whenTheBrowserIsGone() throws Exception {
        ServletOutputStream gone = mock(ServletOutputStream.class);
        doThrow(new IOException("FAKE broken pipe")).when(gone).write(any(byte[].class));
        HttpServletResponse response = mock(HttpServletResponse.class);
        when(response.getOutputStream()).thenReturn(gone);
        ConfiguredReportService service = mock(ConfiguredReportService.class);
        when(service.run(anyInt(), any(), any())).thenReturn(new ConfiguredReportService.Table(List.of(), List.of()));
        when(service.csv(any())).thenReturn(new byte[]{1});

        assertThatThrownBy(() -> new ConfiguredReportController(reports, service).exportCsv(7, new MockHttpServletRequest(), null, response))
                .isInstanceOf(IOException.class).hasMessage("FAKE broken pipe");
    }

    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("id", "7");
        return request;
    }

    private void store(int id, String name) {
        ReportItem report = new ReportItem();
        report.setId(id);
        report.setReportName(name);
        when(reports.find(id)).thenReturn(report);
    }

    private void store(ReportFilter... filters) {
        when(storedFilters.findByReportIdAndStatus(7, 1)).thenReturn(List.of(filters));
    }

    private static ReportFilter storedFilter(int number, String condition, String dateFormat) {
        ReportFilter filter = new ReportFilter();
        filter.setOrderNo(number);
        filter.setValue(condition);
        filter.setDateFormat(dateFormat);
        return filter;
    }

    private static ReportConfig field(String table, String name, String caption) {
        ReportConfig field = new ReportConfig();
        field.setTableName(table);
        field.setName(name);
        field.setCaption(caption);
        return field;
    }

    private static ConfiguredReportQuery.Row row(String note, String city) {
        Map<String, String> values = new HashMap<>();
        values.put("note", note);
        values.put("City", city);
        return new ConfiguredReportQuery.Row(values, Arrays.asList(note, city));
    }

    private void answer(ConfiguredReportQuery.Row... rows) {
        database.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class)))
                .thenAnswer(noted(new ConfiguredReportQuery.Result(List.of("note", "City"), List.of(rows))));
    }

    private void fail(Exception failure) {
        database.when(() -> ConfiguredReportQuery.read(anyString(), any(Object[].class))).thenThrow(failure);
    }

    private <T> Answer<T> noted(T result) {
        return call -> {
            statements.add(new Statement(call.getArgument(0), Arrays.stream(call.getArguments()).skip(1).toList()));
            return result;
        };
    }

    private static List<CSVRecord> csv(MockHttpServletResponse response) throws IOException {
        assertThat(response.getStatus()).isEqualTo(200);
        try (CSVParser parser = CSVParser.parse(response.getContentAsString(), CSVFormat.DEFAULT.builder().setDelimiter('\t').get())) {
            return parser.getRecords();
        }
    }
}
