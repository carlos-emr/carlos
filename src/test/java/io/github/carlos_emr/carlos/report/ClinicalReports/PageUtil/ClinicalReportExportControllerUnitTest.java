/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpSession;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;

import io.github.carlos_emr.carlos.app.mvc.DeclaredRights;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The files of the clinical reports: each window of a session gets the patients that it shows and no others, a patient's
 * text stays text, and a report that is gone is said to be gone.
 *
 * @since 2026-12-06
 */
@DisplayName("Files of the clinical reports")
@Tag("unit")
@Tag("report")
@Tag("security")
class ClinicalReportExportControllerUnitTest {

    private static final String CSV = "/report/ClinicalReportExportCsv";
    private static final String SPREADSHEET = "/report/ClinicalReportExportSpreadsheet";
    private static final String COUNTS = "/report/ViewReportExport";
    private static final String NAME = "FAKE report/été; 漢字, \"totals\"";
    private static final String FILE_NAME = NAME.replace("/", "---").replace(" ", "_");
    private static final String REPORT = "'Montréal','12','20','60'";

    private final MockHttpSession session = new MockHttpSession();
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        pages = PageServletFixture.with(rights, ClinicalReportExportController.class, ClinicalReportExportController::new);
        PageServletFixture.signIn(session);
    }

    @AfterEach
    void close() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"exportCsv", "exportSpreadsheet", "exportCounts"})
    void shouldNeedTheRightToReadReports_forEveryFile(String handler) {
        DeclaredRights.assertNeeds(new ClinicalReportExportController(), handler, "r", "_report");
    }

    @Test
    void shouldSendThePatientsOfItsOwnPage_whenTwoWindowsShowAReport() throws Exception {
        session.setAttribute("clinicalReportCSV", "LEGACY_STALE_COHORT\n");
        String alpha = keep(session, "Name,Note\n\"FAKE Alpha\",\"\t=1+1\"\n");
        String beta = keep(session, "Name,Note\n\"FAKE Beta\",\"\t=1+1\"\n");

        MockHttpServletResponse csv = download(CSV, alpha);

        assertThat(csv.getStatus()).isEqualTo(200);
        assertThat(csv.getContentAsString(StandardCharsets.UTF_8)).isEqualTo("Name,Note\n\"FAKE Alpha\",\"\t=1+1\"\n");
        assertThat(csv.getContentType()).startsWith("text/csv").containsIgnoringCase("charset=UTF-8");
        assertKeptByNobody(csv, "oscarReport.csv");

        MockHttpServletResponse spreadsheet = download(SPREADSHEET, beta);

        assertThat(spreadsheet.getStatus()).isEqualTo(200);
        assertThat(spreadsheet.getContentType())
                .isEqualTo("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        assertKeptByNobody(spreadsheet, "oscarReport.xlsx");
        assertThat(rows(spreadsheet)).containsExactly(List.of("Name", "Note"), List.of("FAKE Beta", "=1+1"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "FAKE-token", "0000000000000000000000000000000000000000000000000000000000000000,1"})
    void shouldRefuseTheFile_whenNoTokenIsSent(String token) throws Exception {
        for (String address : List.of(CSV, SPREADSHEET)) {
            assertRefused(download(address, token), 400);
        }
    }

    @Test
    void shouldSayThatTheListIsGone_whenTheTokenIsOfNobodyOrOfAnotherSession() throws Exception {
        MockHttpSession other = new MockHttpSession();
        PageServletFixture.signIn(other);
        for (String token : List.of("0".repeat(64), keep(other, "Name\nFAKE other session\n"))) {
            for (String address : List.of(CSV, SPREADSHEET)) {
                assertRefused(download(address, token), 410);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {CSV, SPREADSHEET})
    void shouldAnswerOnlyToPost_forTheListOfPatients(String address) throws Exception {
        MockHttpServletRequest request = request("GET", address);
        request.setParameter("exportToken", keep(session, "Name\nFAKE\n"));

        assertThat(pages.send(request).getStatus()).isEqualTo(405);
    }

    @Test
    void shouldGiveBackTheTextOfThePatient_forEveryCellThatIsGuarded() throws Exception {
        JsonNode cases = new ObjectMapper()
                .readTree(Files.readString(Path.of("scripts/fixtures/spreadsheet-csv-cell-cases.json"))).get("cases");
        assertThat(cases).isNotEmpty();
        for (JsonNode example : cases) {
            String text = example.get("input").asText();

            // The word beside it keeps the row, which would be a blank line for an empty text.
            List<List<String>> rows = rows(download(SPREADSHEET, keep(session, csv("FAKE", text))));

            assertThat(rows).as(text).hasSize(1);
            if (!isNumber(text)) {
                assertThat(rows.getFirst().getLast()).as(text).isEqualTo(text);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"12, true", "-3.5, true", "2026-12-31: 7.1, false", "NaN, false", "Infinity, false", "555-0100, false"})
    void shouldStoreNumbersAsNumbers_andEverythingElseAsText(String text, boolean number) throws Exception {
        MockHttpServletResponse response = download(SPREADSHEET, keep(session, csv("Reading") + csv(text)));

        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            assertThat(workbook.getSheetAt(0).getRow(1).getCell(0).getCellType())
                    .isEqualTo(number ? CellType.NUMERIC : CellType.STRING);
        }
    }

    @Test
    void shouldSendTheCountsOfOneReport_byItsKey() throws Exception {
        ran(report("FAKE-key", NAME), report("FAKE-other", "FAKE other"));

        MockHttpServletResponse response = counts("key", "FAKE-key");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(REPORT);
        assertThat(response.getContentType()).startsWith("text/csv").containsIgnoringCase("charset=UTF-8");
        assertAttachment(response, FILE_NAME + ".csv");
    }

    @Test
    void shouldSendOneLineForEachReport_withoutAKey() throws Exception {
        ran(report("FAKE-key", NAME), report("FAKE-other", "FAKE other"));

        MockHttpServletResponse response = counts(null, null);

        assertAttachment(response, "report.csv");
        try (var lines = CSVFormat.DEFAULT.parse(new StringReader(response.getContentAsString(StandardCharsets.UTF_8)))) {
            assertThat(lines.getRecords()).extracting(line -> line.toList()).containsExactly(
                    List.of(FILE_NAME, "'Montréal'", "'12'", "'20'", "'60'"),
                    List.of("FAKE_other", "'Montréal'", "'12'", "'20'", "'60'"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"=1/2", "+SUM(1,2)/all", "-cmd/all", "@SUM(1)/all", "\uFEFF=1/2", "\uFF1D1/2"})
    void shouldGuardTheNameOfAReport_thatLooksLikeAFormula(String name) throws Exception {
        ran(report("FAKE-key", name));

        try (var lines = CSVFormat.DEFAULT.parse(
                new StringReader(counts(null, null).getContentAsString(StandardCharsets.UTF_8)))) {
            assertThat(lines.getRecords()).singleElement()
                    .satisfies(line -> assertThat(line.get(0)).isEqualTo("\t" + name.replace("/", "---")));
        }
    }

    @ParameterizedTest
    @CsvSource({"key, FAKE-evicted", "id, 0"})
    void shouldSayThatTheReportIsGone_whenItIsNotInTheList(String field, String value) throws Exception {
        ran(report("FAKE-key", NAME));

        MockHttpServletResponse response = counts(field, value);

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).isEqualTo("This report is no longer available.");
        assertThat(response.getHeader("Content-Disposition")).isNull();
    }

    @Test
    void shouldSendTheLineThatSaysSo_whenNoReportWasRun() throws Exception {
        MockHttpServletResponse response = counts(null, null);

        assertAttachment(response, "error.csv");
        assertThat(response.getContentAsString()).isEqualTo("ERROR:No report found.");
    }

    private MockHttpServletRequest request(String method, String address) {
        MockHttpServletRequest request = pages.request(method, address);
        request.setSession(session);
        return request;
    }

    private MockHttpServletResponse download(String address, String token) throws Exception {
        MockHttpServletRequest request = request("POST", address);
        if (token != null) {
            request.setParameter("exportToken", token);
        }
        return pages.send(request);
    }

    private MockHttpServletResponse counts(String field, String value) throws Exception {
        MockHttpServletRequest request = request("GET", COUNTS);
        if (field != null) {
            request.setParameter(field, value);
        }
        return pages.send(request);
    }

    private static String keep(HttpSession session, String csv) {
        return ScopedExportDrafts.putClinicalCsv(session, "999998", csv).orElseThrow();
    }

    private void ran(ReportEvaluator... reports) {
        for (ReportEvaluator report : reports) {
            ClinicalReportHistory.add(session, report);
        }
    }

    private static ReportEvaluator report(String key, String name) {
        ReportEvaluator report = mock(ReportEvaluator.class);
        when(report.getKey()).thenReturn(key);
        when(report.getName()).thenReturn(name);
        when(report.getCSV()).thenReturn(REPORT);
        return report;
    }

    /** One line as the page with the report writes it. */
    private static String csv(String... cells) throws Exception {
        StringWriter out = new StringWriter();
        try (CSVPrinter printer = new CSVPrinter(out, CSVFormat.DEFAULT)) {
            for (String cell : cells) {
                printer.print(SpreadsheetCsv.sanitizeCell(cell));
            }
            printer.println();
        }
        return out.toString();
    }

    private static boolean isNumber(String text) {
        try {
            return Double.isFinite(Double.parseDouble(text));
        } catch (NumberFormatException _) {
            return false;
        }
    }

    private static List<List<String>> rows(MockHttpServletResponse response) throws Exception {
        DataFormatter shown = new DataFormatter();
        List<List<String>> rows = new ArrayList<>();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            workbook.getSheetAt(0).forEach(row -> {
                List<String> cells = new ArrayList<>();
                row.forEach(cell -> cells.add(shown.formatCellValue(cell)));
                rows.add(cells);
            });
        }
        return rows;
    }

    private static void assertRefused(MockHttpServletResponse response, int status) {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getHeader("Content-Disposition")).isNull();
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    private static void assertKeptByNobody(MockHttpServletResponse response, String fileName) {
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertAttachment(response, fileName);
    }

    private static void assertAttachment(MockHttpServletResponse response, String fileName) {
        ContentDisposition disposition = ContentDisposition.parse(response.getHeader("Content-Disposition"));
        assertThat(disposition.isAttachment()).isTrue();
        assertThat(disposition.getFilename()).isEqualTo(fileName);
    }
}
