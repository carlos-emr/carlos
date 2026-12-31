/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportFactory;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObject;
import io.github.carlos_emr.carlos.report.reportByTemplate.Reporter;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.ResponseSanitizationFilter;

import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockFilterConfig;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.ui.ExtendedModelMap;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.WriteListener;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import jakarta.servlet.http.HttpSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Running a report template derives its reporter from the stored active {@link ReportTemplates} record and keeps the CSV on
 * the server (issues #6628, #6882). Its CSV and XLSX files are built from what was kept for the session
 * ({@link ReportCsvDownloads}); the request carries only the result's token.
 */
@Tag("unit")
@Tag("report")
class ReportTemplateRunControllerUnitTest {

    private static final String BASE = "/oscarReport/reportByTemplate/";
    private static final String CSV = BASE + "ReportResultExportCsv";
    private static final String SPREADSHEET = BASE + "ReportResultExportSpreadsheet";
    private static final String PAGES = "/WEB-INF/jsp/oscarReport/reportByTemplate/";

    private static java.util.stream.Stream<String> rawTextCells() {
        return java.util.stream.Stream.of("+1 555-0123", "- see note", "@FAKE", "=1+1",
                "\tFAKE literal tab", "\t\tFAKE two tabs", "\rFAKE return", "\nFAKE newline",
                " \t@FAKE spaced", "\uFEFF=1+1", "\uFF1D1+1", "\uFF0BFAKE", "\uFF0DFAKE", "\uFF20FAKE",
                " ordinary whitespace ", "literal\tinternal tab", " 00123 ", "\t12345678901234567",
                " -0 ", " 1e20 ", " 1.23456789012345678 ");
    }

    private static String guardedCsv(String header, String value) throws IOException {
        var text = new StringBuilder();
        try (var csv = new org.apache.commons.csv.CSVPrinter(text, org.apache.commons.csv.CSVFormat.DEFAULT)) {
            csv.printRecord(io.github.carlos_emr.carlos.utility.SpreadsheetCsv.sanitizeCell(header));
            csv.printRecord(io.github.carlos_emr.carlos.utility.SpreadsheetCsv.sanitizeCell(value));
        }
        return text.toString();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("rawTextCells")
    void shouldRestoreRawTextInXlsx_withoutTurningItIntoAFormula(String raw) throws Exception {
        export(SPREADSHEET, runReport(guardedCsv("value", raw)), "0");
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new ByteArrayInputStream(response.getContentAsByteArray()))) {
            var cell = workbook.getSheetAt(0).getRow(1).getCell(0);
            assertThat(cell.getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
            assertThat(cell.getStringCellValue()).isEqualTo(raw);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {" 12.50", "42 ", "\t-12.50\r\n", " 0 "})
    void shouldRetainLegacyNumericDetection_forWhitespacePaddedCanonicalNumbers(String raw) throws Exception {
        export(SPREADSHEET, runReport(guardedCsv(" 2026 ", raw)), "0");
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new ByteArrayInputStream(response.getContentAsByteArray()))) {
            var sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo(" 2026 ");
            var cell = sheet.getRow(1).getCell(0);
            assertThat(cell.getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.NUMERIC);
            assertThat(cell.getNumericCellValue()).isEqualTo(Double.parseDouble(raw.trim()));
        }
    }

    @Test
    void shouldRestoreRawHeaderTextInXlsx_whileKeepingItAStringCell() throws Exception {
        export(SPREADSHEET, runReport(guardedCsv("=FAKE header", "FAKE body")), "0");
        try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                new ByteArrayInputStream(response.getContentAsByteArray()))) {
            var cell = workbook.getSheetAt(0).getRow(0).getCell(0);
            assertThat(cell.getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
            assertThat(cell.getStringCellValue()).isEqualTo("=FAKE header");
        }
    }

    @Test
    void shouldRetainTheCsvGuardExactly_whenTheRequestedDownloadIsCsv() throws Exception {
        String guarded = guardedCsv("=FAKE header", "+1 555-0123");
        export(CSV, runReport(guarded), "0");
        assertThat(response.getContentAsByteArray()).isEqualTo(guarded.getBytes(StandardCharsets.UTF_8));
    }

    private static final String PROVIDER = "999998";

    /**
     * CSVs as the reporters produce them, and the SHA-256 of the files the previous action built when the
     * result page posted exactly this CSV back: the CSV bytes, and, for the XLSX, the sorted map of each ZIP
     * entry to the SHA-256 of its contents (entry contents are deterministic; ZIP timestamps are not). The
     * digests were taken from the posted-CSV action. CSV digests and three workbook digests remain
     * unchanged; #5917 updates only the guarded-cell workbook to its reviewed raw-cell representation.
     */
    private static final String[][] PREVIOUS_GENERATION = {
        {"name,amount\r\nsynthetic,12.50\r\n",
            "426b06dc76a78a7461a5287f6e968fa341885d22c50fdeaa752e972ae76fc705",
            "8975d6cf3f15f1fc16e7e3737e02da573645d8b7b833ddaeb2b4dfbdc878abc3"},
        {"chart,reference,precision,formula,negativeId,exponent,negativeZero,sixteenDigits\r\n"
            + "00123,12345678901234567,1.23456789012345678,=1+1,-001,1e20,-0,1234567890123456\r\n",
            "cba822dae55cbdb01efc0a10373c444b9fea7785f79d363e19bff06c38c9a507",
            "9361bfa114927ae5f1c1da5436f3e757fcec49fea9228a831ef3043695049bd3"},
        // #5917: CSV stays byte-identical; this workbook now restores raw header/formula text.
        {"\"\t=header\",multiline,amount\r\n\"\t=1+1\",\"Zo\u00eb,\"\"text\"\"\r\nnext\",-12.50\r\n",
            "8831d434cc046ba4af718dd1aa95295ff2a136836a98de18da515ebc17c39cbd",
            "abfd2a230bae7ed1137e91e2f9332bc6f630ad159d1742a9eafe80b1a3305d72"},
        {"arabic,fullwidth,2026,count\r\n\u0661\u0662,\uff11\uff12,42,999999999999999\r\n",
            "e6b0859d01564448d9f31034d7f45b4a134036af439e483df8862b5d4b2fbe54",
            "57c4ee0621ea63f1c8eebbeece3694581edb192c737788cfd4e1764d0a94b090"},
    };

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final ReportTemplatesDao templates = mock(ReportTemplatesDao.class);
    private final ReportTemplateRunController controller = new ReportTemplateRunController(templates);
    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final MockHttpSession session = new MockHttpSession();

    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(rights, ReportTemplateRunController.class, () -> controller);
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER);
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        when(rights.hasPrivilege(user, "_report", SecurityInfoManager.READ, null)).thenReturn(true);
        request = request("POST", CSV);
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest sent = pages.request(method, address);
        sent.setSession(session);
        return sent;
    }

    /** Leaves what a run leaves: the reporter's CSVs, kept for this session. */
    private String runReport(String... csvs) {
        MockHttpServletRequest run = request("POST", BASE + "GenerateReportAction");
        ReportObject report = mock(ReportObject.class);
        when(report.isSequence()).thenReturn(csvs.length > 1);
        run.setAttribute("reportobject", report);
        if (csvs.length > 1) {
            run.setAttribute("sequenceLength", csvs.length);
            for (int query = 0; query < csvs.length; query++) {
                run.setAttribute("csv-" + query, csvs[query]);
            }
        } else {
            run.setAttribute("csv", csvs[0]);
        }
        ReportCsvDownloads.offer(run, PROVIDER);
        return (String) run.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE);
    }

    /** Sends the form of the page with the result. */
    private void export(String address, String token, String index) throws Exception {
        request = request("POST", address);
        request.setParameter("resultToken", token);
        request.setParameter("resultIndex", index);
        response = pages.send(request);
    }

    /** The handler alone, with a response that fails. */
    private String exportInto(String address, String token, HttpServletResponse target) throws IOException {
        ReportResultForm form = new ReportResultForm(token, "0", null);
        ExtendedModelMap model = new ExtendedModelMap();
        return CSV.equals(address) ? controller.exportCsv(form, user, request, target, model)
                : controller.exportSpreadsheet(form, user, request, target, model);
    }

    private static String sha256(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    /** SHA-256 of the sorted map of ZIP entry name to the SHA-256 of its contents. */
    private static String xlsxContentDigest(byte[] xlsx) throws Exception {
        TreeMap<String, String> entries = new TreeMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.put(entry.getName(), sha256(zip.readAllBytes()));
            }
        }
        return sha256(entries.toString().getBytes(StandardCharsets.UTF_8));
    }

    private void assertRunAgainMessage() {
        assertThat(response.getForwardedUrl()).isEqualTo(PAGES + "resultUnavailable.jsp");
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_GONE);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Nested
    @DisplayName("running a template")
    class Running {

        private final Reporter reporter = mock(Reporter.class);
        private final ReportTemplates stored = new ReportTemplates();
        private MockedStatic<ReportFactory> reporters;

        @BeforeEach
        void setUp() {
            stored.setId(42);
            stored.setActive(1);
            stored.setType("sql");
            when(templates.find(42)).thenReturn(stored);
            reporters = mockStatic(ReportFactory.class);
            reporters.when(() -> ReportFactory.getReporter("sql")).thenReturn(reporter);
            request = request("POST", BASE + "GenerateReportAction");
            request.setParameter("templateId", "42");
        }

        @AfterEach
        void tearDown() {
            reporters.close();
        }

        /** What a reporter leaves on the request. */
        private void reporterLeaves(String csv) {
            when(reporter.generateReport(any())).thenAnswer(invocation -> {
                HttpServletRequest sent = invocation.getArgument(0);
                sent.setAttribute("reportobject", mock(ReportObject.class));
                sent.setAttribute("csv", csv);
                return true;
            });
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "POST"})
        void shouldKeepTheCsvAndPublishItsToken_whenTheReportSucceeds(String method) throws Exception {
            request.setMethod(method);
            reporterLeaves("name\r\nFAKE-synthetic\r\n");

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "resultReport.jsp");

            String token = (String) request.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE);
            assertThat(token).isNotBlank();
            assertThat(request.getAttribute("csv")).isNull();
            ByteArrayOutputStream kept = new ByteArrayOutputStream();
            ReportCsvDownloads.find(session, PROVIDER, token, "0").orElseThrow().writeTo(kept);
            assertThat(kept.toString(StandardCharsets.UTF_8)).isEqualTo("name\r\nFAKE-synthetic\r\n");
        }

        @Test
        void shouldDispatchTheStoredType_whateverTheRequestNames() throws Exception {
            request.setParameter("type", "thirdAppt");
            Reporter named = mock(Reporter.class);
            reporters.when(() -> ReportFactory.getReporter("thirdAppt")).thenReturn(named);
            when(reporter.generateReport(any())).thenReturn(true);

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "resultReport.jsp");

            verify(reporter).generateReport(any());
            verifyNoInteractions(named);
        }

        @ParameterizedTest
        @ValueSource(strings = {"", "   ", "abc", "-1", "0", "41", "7"})
        void shouldRunNothing_withoutAnActiveTemplate(String templateId) throws Exception {
            ReportTemplates inactive = new ReportTemplates();
            inactive.setId(7);
            inactive.setActive(0);
            inactive.setType("sql");
            when(templates.find(7)).thenReturn(inactive);
            request.setParameter("templateId", templateId);

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "resultUnavailable.jsp");

            assertThat(request.getAttribute("errormsg")).isEqualTo("Report template not found or inactive.");
            verifyNoInteractions(reporter);
        }

        @Test
        void shouldShowTheConfiguration_whenNoReporterKnowsTheType() throws Exception {
            stored.setType("unknown");

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "reportConfiguration.jsp");

            assertThat(request.getAttribute("errormsg")).isEqualTo("Unsupported report template type.");
            assertThat(request.getAttribute("templateid")).isEqualTo("42");
            verifyNoInteractions(reporter);
        }

        @Test
        void shouldKeepNothing_whenTheReporterRefuses() throws Exception {
            when(reporter.generateReport(any())).thenAnswer(invocation -> {
                HttpServletRequest sent = invocation.getArgument(0);
                sent.setAttribute("csv", "");
                sent.setAttribute("errormsg", "FAKE refusal");
                return false;
            });

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGES + "reportConfiguration.jsp");

            assertThat(request.getAttribute("errormsg")).isEqualTo("FAKE refusal");
            assertThat(request.getAttribute("templateid")).isEqualTo("42");
            assertThat(request.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE)).isNull();
            assertThat(request.getAttribute(ReportCsvDownloads.DOWNLOADS_ATTRIBUTE)).isNull();
        }

        @Test
        void shouldRunNothing_withoutASession() throws Exception {
            MockHttpServletRequest sent = pages.request("POST", BASE + "GenerateReportAction");
            sent.setParameter("templateId", "42");

            assertThat(pages.send(sent).getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);

            assertThat(sent.getSession(false)).isNull();
            verifyNoInteractions(reporter);
        }

        @Test
        void shouldRefuseTheRun_whenTheSessionEndsBeforeTheUserIsRead() {
            session.invalidate();
            HttpServletRequest sent = mock(HttpServletRequest.class);
            when(sent.getSession(false)).thenReturn(session);

            assertThatThrownBy(() -> controller.run("42", sent, new ExtendedModelMap()))
                    .isInstanceOf(SecurityException.class).hasCauseInstanceOf(IllegalStateException.class);
            verifyNoInteractions(reporter);
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        void shouldDiscardTheCsv_whenTheSessionEndsDuringTheRun(boolean signInAgain) {
            when(reporter.generateReport(any())).thenAnswer(invocation -> {
                session.invalidate();
                if (signInAgain) {
                    request.getSession(true);
                }
                request.setAttribute("csv", "synthetic\r\n");
                return true;
            });

            assertThat(controller.run("42", request, new ExtendedModelMap()))
                    .isEqualTo("oscarReport/reportByTemplate/resultReport");

            assertThat(request.getAttribute("csv")).isNull();
            assertThat(request.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE)).isNull();
            assertThat(request.getAttribute(ReportCsvDownloads.DOWNLOADS_ATTRIBUTE)).isEqualTo(List.of(false));
            HttpSession now = request.getSession(false);
            if (signInAgain) {
                assertThat(now).isNotNull().isNotSameAs(session);
                assertThat(now.getAttributeNames().hasMoreElements()).isFalse();
            } else {
                assertThat(now).isNull();
            }
        }
    }

    @Nested
    @DisplayName("downloads built from the kept result")
    class Downloads {

        @ParameterizedTest(name = "corpus {0}")
        @ValueSource(ints = {0, 1, 2, 3})
        @DisplayName("should send the same CSV bytes the posted-CSV export produced for the same data")
        void shouldSendTheSameCsvBytes_asThePreviousGeneration(int corpus) throws Exception {
            export(CSV, runReport(PREVIOUS_GENERATION[corpus][0]), "0");

            assertThat(response.getContentLength()).isEqualTo(response.getContentAsByteArray().length);
            assertThat(sha256(response.getContentAsByteArray())).isEqualTo(PREVIOUS_GENERATION[corpus][1]);
        }

        @ParameterizedTest(name = "corpus {0}")
        @ValueSource(ints = {0, 1, 2, 3})
        @DisplayName("should match reviewed XLSX fixtures, including restored raw guarded cells")
        void shouldMatchReviewedXlsxWorkbooks_forUnchangedAndCorrectedRawCellFixtures(int corpus) throws Exception {
            export(SPREADSHEET, runReport(PREVIOUS_GENERATION[corpus][0]), "0");

            assertThat(xlsxContentDigest(response.getContentAsByteArray())).isEqualTo(PREVIOUS_GENERATION[corpus][2]);
        }

        @Test
        @DisplayName("should send a UTF-8 CSV attachment with nosniff")
        void shouldSendCsvAttachmentHeaders_forCsvDownload() throws Exception {
            export(CSV, runReport("name\r\nsynthetic\r\n"), "0");

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("name\r\nsynthetic\r\n");
            assertThat(response.getContentType()).isEqualTo("text/csv;charset=UTF-8");
            assertThat(response.getCharacterEncoding()).isEqualTo(StandardCharsets.UTF_8.name());
            assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"oscarReport.csv\"");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        }

        @Test
        @DisplayName("should send an XLSX attachment with nosniff when exporting a spreadsheet")
        void shouldSendXlsxAttachmentHeaders_whenExportingSpreadsheet() throws Exception {
            export(SPREADSHEET, runReport("name,amount\nsynthetic,12.50\n"), "0");
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentType())
                    .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet;charset=UTF-8");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("Content-Disposition")).isEqualTo("attachment; filename=\"oscarReport.xlsx\"");
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            byte[] bytes = response.getContentAsByteArray();
            assertThat(bytes).startsWith(new byte[] {'P', 'K', 3, 4});
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                assertThat(workbook.getSheetName(0)).isEqualTo("OSCAR_Report");
                assertThat(workbook.getSheetAt(0).getRow(1).getCell(0).getStringCellValue()).isEqualTo("synthetic");
                assertThat(workbook.getSheetAt(0).getRow(1).getCell(1).getNumericCellValue()).isEqualTo(12.5);
            }
        }

        @Test
        @DisplayName("should send the CSV of the query the request names in a sequence")
        void shouldSendTheNamedQuery_forSequencedReport() throws Exception {
            export(CSV, runReport("first\r\n", "second\r\n"), "1");

            assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("second\r\n");
        }

        @Test
        void shouldPreserveTextExactly_whenExportingNumericLookingIdentifiers() throws Exception {
            export(SPREADSHEET, runReport("chart,reference,precision,formula,negativeId,exponent,negativeZero,sixteenDigits\n00123,12345678901234567,1.23456789012345678,=1+1,-001,1e20,-0,1234567890123456\n"), "0");
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                    new ByteArrayInputStream(response.getContentAsByteArray()))) {
                var row = workbook.getSheetAt(0).getRow(1);
                String[] expected = {"00123", "12345678901234567", "1.23456789012345678", "=1+1", "-001", "1e20", "-0", "1234567890123456"};
                for (int column = 0; column < expected.length; column++) {
                    assertThat(row.getCell(column).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
                    assertThat(row.getCell(column).getStringCellValue()).isEqualTo(expected[column]);
                }
            }
        }

        @Test
        void shouldKeepNonAsciiDigitsAsText_whenExportingNumericLookingValues() throws Exception {
            export(SPREADSHEET, runReport("arabic,fullwidth,mixed,decimal\n\u0661\u0662,\uff11\uff12,1\u0661,1.\u0661\n"), "0");
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                    new ByteArrayInputStream(response.getContentAsByteArray()))) {
                var row = workbook.getSheetAt(0).getRow(1);
                String[] expected = {"\u0661\u0662", "\uff11\uff12", "1\u0661", "1.\u0661"};
                for (int column = 0; column < expected.length; column++) {
                    assertThat(row.getCell(column).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
                    assertThat(row.getCell(column).getStringCellValue()).isEqualTo(expected[column]);
                }
            }
        }

        @Test
        void shouldKeepSafeNumbersNumeric_whenExportingCountsAndAmounts() throws Exception {
            export(SPREADSHEET, runReport("2026,amount,zero,maximum\n42,-12.50,0,999999999999999\n"), "0");
            try (var workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook(
                    new ByteArrayInputStream(response.getContentAsByteArray()))) {
                assertThat(workbook.getSheetAt(0).getRow(0).getCell(0).getStringCellValue()).isEqualTo("2026");
                double[] expected = {42, -12.5, 0, 999999999999999d};
                var row = workbook.getSheetAt(0).getRow(1);
                for (int column = 0; column < expected.length; column++) {
                    assertThat(row.getCell(column).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.NUMERIC);
                    assertThat(row.getCell(column).getNumericCellValue()).isEqualTo(expected[column]);
                }
            }
        }
    }

    @Nested
    @DisplayName("a result this session no longer holds")
    class Unavailable {

        @Test
        @DisplayName("should ignore a posted CSV and ask to run the report again")
        void shouldIgnorePostedCsv_withoutAToken() throws Exception {
            request.setParameter("csv", "FAKE-posted,=HYPERLINK(\"x\")\r\n");

            response = pages.send(request);

            assertRunAgainMessage();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {CSV, SPREADSHEET})
        @DisplayName("should ask to run the report again for a token this session does not hold")
        void shouldAskToRunAgain_forUnknownToken(String address) throws Exception {
            runReport("name\r\n");

            export(address, "0".repeat(64), "0");

            assertRunAgainMessage();
        }

        @Test
        @DisplayName("should ask to run the report again when another session's token is posted")
        void shouldAskToRunAgain_forAnotherSessionsToken() throws Exception {
            request.setParameter("resultToken", runReport("name\r\n"));
            MockHttpSession other = new MockHttpSession();
            LoggedInInfo.setLoggedInInfoIntoSession(other, user);
            request.setSession(other);

            response = pages.send(request);

            assertRunAgainMessage();
        }

        @Test
        @DisplayName("should ask to run the report again when another provider is signed in to the session")
        void shouldAskToRunAgain_forAnotherProvider() throws Exception {
            String token = runReport("name\r\n");
            when(user.getLoggedInProviderNo()).thenReturn("100");

            export(CSV, token, "0");

            assertRunAgainMessage();
        }

        @Test
        @DisplayName("should ask to run the report again for a query that offers no download")
        void shouldAskToRunAgain_forQueryWithoutCsv() throws Exception {
            export(CSV, runReport("first\r\n", ""), "1");

            assertRunAgainMessage();
        }

        @ParameterizedTest(name = "templateid={0}")
        @CsvSource(value = {"42,42", "0,", "-3,", "abc,", "'',"})
        @DisplayName("should pass only a positive template id to the message, for its run-again link")
        void shouldPassOnlyPositiveTemplateId_toTheMessage(String templateId, Integer expected) throws Exception {
            request.setParameter("templateid", templateId);

            response = pages.send(request);

            assertRunAgainMessage();
            assertThat(request.getAttribute("templateid")).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("request checks")
    class RequestChecks {

        /** The token would stand in the address of a GET, and so in histories and logs. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"GET", "HEAD", "PUT", "DELETE", "PATCH"})
        void shouldRefuseEachMethodButPost_withoutDownload(String method) throws Exception {
            for (String address : new String[]{CSV, SPREADSHEET}) {
                MockHttpServletRequest sent = request(method, address);
                sent.setParameter("resultToken", runReport("name\r\n"));

                response = pages.send(sent);

                assertThat(response.getStatus()).as(address).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                assertThat(response.getHeader("Allow")).isEqualTo("POST");
                assertThat(response.getHeader("Content-Disposition")).isNull();
            }
        }

        /** The former address took the format in the name of a button. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"getCSV", "getXLS"})
        void shouldNotAnswer_onTheFormerAddress(String button) throws Exception {
            MockHttpServletRequest sent = request("POST", BASE + "generateOutFilesAction");
            sent.setParameter("resultToken", runReport("name\r\n"));
            sent.setParameter(button, "Export");

            response = pages.send(sent);

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
            assertThat(response.getHeader("Content-Disposition")).isNull();
        }

        @Test
        @DisplayName("should refuse a provider without admin or report read, before reading the result")
        void shouldRefuse_whenProviderLacksReportRead() throws Exception {
            when(rights.hasPrivilege(user, "_report", SecurityInfoManager.READ, null)).thenReturn(false);

            export(CSV, runReport("name\r\n"), "0");

            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentAsString()).doesNotContain("name");
        }

        @Test
        @DisplayName("should refuse a request without a signed-in provider")
        void shouldRefuse_whenNoProviderIsSignedIn() throws Exception {
            request.setSession(new MockHttpSession());
            request.setParameter("resultToken", "0".repeat(64));

            assertThat(pages.send(request).getStatus()).isEqualTo(HttpServletResponse.SC_FORBIDDEN);
        }

        @ParameterizedTest
        @ValueSource(strings = {"run", "exportCsv", "exportSpreadsheet"})
        void shouldAskForReportRead_forEachOperation(String handler) {
            DeclaredRights.assertNeeds(controller, handler, "r", "_admin", "_report");
        }

        @Test
        void shouldAskForTheRightToReports_whenThePageIsLeft() {
            DeclaredRights.assertNeeds(controller, "resultLeft", "r", "_report");
        }

        /** The browser tells this while it leaves the page; another tab may still offer the files. */
        @Test
        void shouldKeepTheResult_whenItsPageIsLeft() throws Exception {
            String token = runReport("name\r\n");

            MockHttpServletResponse left = pages.send(request("POST", BASE + "ViewClearSession"));
            assertThat(left.getStatus()).isEqualTo(HttpServletResponse.SC_NO_CONTENT);
            assertThat(left.getForwardedUrl()).isNull();

            export(CSV, token, "0");
            assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("name\r\n");
        }
    }

    @Nested
    @DisplayName("generation failures")
    class Failures {

        private void assertFailureMessage() throws Exception {
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getContentAsString()).startsWith("The report download failed.");
        }

        @Test
        void shouldRefuseBeforeWriting_whenKeptCsvExceedsTheWorksheetRowLimit() throws Exception {
            // Two MiB of real CSV reaches the preflight guard without constructing a workbook.
            String rows = "a\n".repeat(io.github.carlos_emr.carlos.report.SpreadsheetExport.MAX_ROWS + 1);
            export(SPREADSHEET, runReport(rows), "0");
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertFailureMessage();
        }

        @Test
        @DisplayName("should answer 400 with no attachment when a kept CSV cannot be parsed for the XLSX")
        void shouldRejectMalformedCsv_whenGeneratingXlsx() throws Exception {
            export(SPREADSHEET, runReport("\"unterminated"), "0");
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
            assertFailureMessage();
        }

        @Test
        @DisplayName("should answer 500 before writing anything when a cell is too long for a workbook")
        void shouldRefuseBeforeWriting_whenACellIsTooLongForAWorkbook() throws Exception {
            export(SPREADSHEET, runReport("name,note\nsynthetic," + "x".repeat(32_768) + "\n"), "0");
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertFailureMessage();
        }

        @Test
        void shouldReturnAVisibleErrorAndAllowRetry_whenACsvWriteFailsBeforeCommit() throws Exception {
            String csv = "name\r\nZoë\r\n";
            String token = runReport(csv);
            response = new MockHttpServletResponse();
            HttpServletResponse failingResponse = mock(HttpServletResponse.class, delegatesTo(response));
            when(failingResponse.getOutputStream()).thenThrow(new IOException("synthetic server write failure"));

            assertThat(exportInto(CSV, token, failingResponse)).isNull();
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getHeader("Content-Length")).isNull();
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentType()).startsWith("text/plain");
            assertThat(response.getContentAsString()).contains("report download failed").doesNotContain("Zoë");

            export(CSV, token, "0");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).containsExactly(csv.getBytes(StandardCharsets.UTF_8));
        }

        @Test
        void shouldReturnALocalizedErrorAndAllowRetry_whenTheAcquiredStreamFailsOnItsFirstWrite() throws Exception {
            String csv = "name\r\nZoë\r\n";
            String token = runReport(csv);
            response = new MockHttpServletResponse();
            request.addHeader("Accept-Language", "fr-CA");
            request.addPreferredLocale(Locale.CANADA_FRENCH);
            FailingServletOutputStream stream = new FailingServletOutputStream(0);
            ResponseSanitizationFilter filter = new ResponseSanitizationFilter();
            filter.init(new MockFilterConfig());
            filter.doFilter(request, response, (incoming, outgoing) -> {
                assertThat(outgoing).isNotSameAs(response);
                HttpServletResponse failingResponse = new HttpServletResponseWrapper((HttpServletResponse) outgoing) {
                    @Override
                    public ServletOutputStream getOutputStream() throws IOException {
                        super.getOutputStream();
                        return stream;
                    }
                };
                assertThat(exportInto(CSV, token, failingResponse)).isNull();
            });
            assertThat(stream.failed).isTrue();
            assertThat(stream.transferred.size()).isZero();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertThat(response.getHeader("Content-Disposition")).isNull();
            assertThat(response.getContentLength()).isEqualTo(response.getContentAsByteArray().length);
            assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
            assertThat(response.getContentType()).startsWith("text/plain");
            assertThat(response.getCharacterEncoding()).isEqualToIgnoringCase("UTF-8");
            assertThat(response.getContentAsString()).startsWith("Le téléchargement du rapport a échoué.")
                    .doesNotContain("Zoë", "synthetic client disconnect");

            export(CSV, token, "0");
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
            assertThat(response.getContentAsByteArray()).isEqualTo(csv.getBytes(StandardCharsets.UTF_8));
        }

        @Test
        void shouldAbortTheTransferWithoutAppendingAnErrorBody_whenTheCsvIsAlreadyCommitted() throws Exception {
            String token = runReport("name\r\nFAKE row\r\n");
            HttpServletResponse partial = mock(HttpServletResponse.class);
            when(partial.isCommitted()).thenReturn(true);
            FailingServletOutputStream stream = new FailingServletOutputStream(2);
            when(partial.getOutputStream()).thenReturn(stream);

            assertThatThrownBy(() -> exportInto(CSV, token, partial))
                    .isInstanceOf(IOException.class).hasMessage("synthetic client disconnect");
            assertThat(stream.transferred.toString(StandardCharsets.UTF_8)).isEqualTo("na");
            verify(partial, never()).reset();
            verify(partial, never()).getWriter();
        }

        @Test
        void shouldPropagateATomcatClientAbort_withoutWritingAnErrorPage() throws Exception {
            String token = runReport("name\r\nFAKE row\r\n");
            HttpServletResponse disconnected = mock(HttpServletResponse.class);
            ClientAbortException abort = new ClientAbortException("synthetic browser cancellation");
            when(disconnected.getOutputStream()).thenThrow(abort);

            assertThatThrownBy(() -> exportInto(CSV, token, disconnected)).isSameAs(abort);
            verify(disconnected, never()).reset();
            verify(disconnected, never()).getWriter();
        }

        @Test
        void shouldSayThatTheDownloadFailed_whenTheXlsxStreamIsUnavailable() throws Exception {
            String token = runReport("alpha,beta\n1,2");
            response = new MockHttpServletResponse();
            HttpServletResponse failingResponse = mock(HttpServletResponse.class, delegatesTo(response));
            when(failingResponse.getOutputStream()).thenThrow(new IOException("write failed"));

            assertThat(exportInto(SPREADSHEET, token, failingResponse)).isNull();

            verify(failingResponse).reset();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertFailureMessage();
        }

        @Test
        @DisplayName("should leave the response uncommitted and report a server error when XLSX output fails mid-write")
        void shouldReportServerError_whenXlsxOutputFailsMidWrite() throws Exception {
            String token = runReport(manyRows());
            response = new MockHttpServletResponse();
            HttpServletResponse failingResponse = mock(HttpServletResponse.class, delegatesTo(response));
            FailingServletOutputStream output = new FailingServletOutputStream(4_096);
            when(failingResponse.isCommitted()).thenAnswer(invocation -> output.flushes > 0);
            when(failingResponse.getOutputStream()).thenReturn(output);

            assertThat(exportInto(SPREADSHEET, token, failingResponse)).isNull();

            assertThat(output.failed).isTrue();
            // A flush would commit a real response and turn the 500 into a 200 with a truncated sheet.
            assertThat(output.flushes).isZero();
            assertThat(output.closes).isZero();
            verify(failingResponse).reset();
            assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
            assertFailureMessage();
        }

        /** The servlet cuts the connection, so the browser does not take half a workbook for a whole one. */
        @Test
        void shouldAbortTheTransfer_whenTheWorkbookIsAlreadyCommitted() throws Exception {
            String token = runReport(manyRows());
            HttpServletResponse partial = mock(HttpServletResponse.class);
            when(partial.isCommitted()).thenReturn(true);
            when(partial.getOutputStream()).thenReturn(new FailingServletOutputStream(4_096));

            assertThatThrownBy(() -> exportInto(SPREADSHEET, token, partial))
                    .isInstanceOf(IOException.class).hasMessage("synthetic client disconnect");
            verify(partial, never()).reset();
            verify(partial, never()).getWriter();
        }

        @Test
        void shouldLogTheFailure_withoutAnyValueOfTheReport() throws Exception {
            try (LogCapture log = LogCapture.forLogger(ReportTemplateRunController.class)) {
                export(SPREADSHEET, runReport("name\nFAKE-patient,\"unterminated"), "0");

                assertThat(log.messages()).singleElement().asString().startsWith("Report by Template download failed: ")
                        .doesNotContain("FAKE-patient", "unterminated");
            }
        }

        private static String manyRows() {
            StringBuilder csv = new StringBuilder("name,amount\n");
            for (int i = 0; i < 2_000; i++) {
                csv.append("synthetic row ").append(i).append(',').append(i).append(".25\n");
            }
            return csv.toString();
        }
    }

    /** A response stream that fails after {@code failAfter} bytes and records commit-causing calls. */
    private static final class FailingServletOutputStream extends ServletOutputStream {
        private final int failAfter;
        private final ByteArrayOutputStream transferred = new ByteArrayOutputStream();
        private int flushes;
        private int closes;
        private boolean failed;

        FailingServletOutputStream(int failAfter) {
            this.failAfter = failAfter;
        }

        @Override
        public void write(int value) throws IOException {
            write(new byte[] {(byte) value}, 0, 1);
        }

        @Override
        public void write(byte[] bytes, int offset, int length) throws IOException {
            int accepted = Math.min(failAfter - transferred.size(), length);
            transferred.write(bytes, offset, accepted);
            if (failed || accepted < length) {
                failed = true;
                throw new IOException("synthetic client disconnect");
            }
        }

        @Override
        public void flush() {
            flushes++;
        }

        @Override
        public void close() {
            closes++;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setWriteListener(WriteListener listener) {
            throw new UnsupportedOperationException();
        }
    }
}
