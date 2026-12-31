/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator;
import io.github.carlos_emr.carlos.report.SpreadsheetExport;
import io.github.carlos_emr.carlos.report.export.ScopedExportDrafts;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpreadsheetCsv;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sends the files of the clinical reports: the patients of one report as the page listed them, and the counts of the
 * reports that were run in the session.
 *
 * <p>The page keeps its list of patients in {@link ScopedExportDrafts} and holds only a token for it. A file is always the
 * list that this user has seen in this session, whatever another window has run since.</p>
 */
@Controller
@RequiresPrivilege("_report")
public class ClinicalReportExportController {

    @PostMapping("/report/ClinicalReportExportCsv")
    public void exportCsv(@RequestParam(required = false) String exportToken, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        byte[] csv = patients(exportToken, user, request).getBytes(StandardCharsets.UTF_8);
        sendPatients("oscarReport.csv", "text/csv; charset=UTF-8", csv, response);
    }

    @PostMapping("/report/ClinicalReportExportSpreadsheet")
    public void exportSpreadsheet(@RequestParam(required = false) String exportToken, LoggedInInfo user,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        ByteArrayOutputStream workbook = new ByteArrayOutputStream();
        SpreadsheetExport.write(workbook, cells(patients(exportToken, user, request)));
        sendPatients("oscarReport.xlsx", SpreadsheetExport.CONTENT_TYPE, workbook.toByteArray(), response);
    }

    /** The counts of one report, or of all. A page that was drawn before the reports had keys sends the place as id. */
    @GetMapping("/report/ViewReportExport")
    public void exportCounts(@RequestParam(required = false) String key, @RequestParam(required = false) String id,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        List<ReportEvaluator> reports = ClinicalReportHistory.of(request.getSession());
        if (key != null || id != null) {
            ReportEvaluator report = reports.stream().filter(item -> item.getKey().equals(key)).findFirst().orElse(null);
            if (report == null) {
                response.setStatus(HttpServletResponse.SC_NOT_FOUND);
                response.setContentType("text/plain; charset=UTF-8");
                response.getWriter().write("This report is no longer available.");
                return;
            }
            sendCounts(ContentDisposition.attachment().filename(fileName(report) + ".csv", StandardCharsets.UTF_8),
                    report.getCSV(), response);
        } else if (reports.isEmpty()) {
            sendCounts(ContentDisposition.attachment().filename("error.csv"), "ERROR:No report found.", response);
        } else {
            sendCounts(ContentDisposition.attachment().filename("report.csv"), reports.stream()
                    .map(report -> "\"" + SpreadsheetCsv.sanitizeCell(fileName(report)).replace("\"", "\"\"") + "\","
                            + report.getCSV() + '\n')
                    .collect(Collectors.joining()), response);
        }
    }

    private static String patients(String token, LoggedInInfo user, HttpServletRequest request) {
        if (!ScopedExportDrafts.isValidTokenFormat(token)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing or invalid export token");
        }
        return ScopedExportDrafts.getClinicalCsv(request.getSession(), user.getLoggedInProviderNo(), token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.GONE,
                        "Report export has expired; please run the report again"));
    }

    private static Object[][] cells(String csv) throws IOException {
        List<Object[]> rows = new ArrayList<>();
        try (CSVParser lines = CSVParser.parse(csv, CSVFormat.DEFAULT)) {
            for (CSVRecord line : lines) {
                rows.add(line.stream().map(ClinicalReportExportController::cell).toArray());
            }
        }
        return rows.toArray(Object[][]::new);
    }

    /**
     * The CSV carries one tab before text that a spreadsheet would take for a formula, and before text that begins with a
     * tab itself. A workbook stores text as text, so the tab goes again.
     */
    private static Object cell(String value) {
        String text = value.startsWith("\t") ? value.substring(1) : value;
        try {
            double number = Double.parseDouble(text);
            return Double.isFinite(number) ? number : text;
        } catch (NumberFormatException noNumber) {
            return text;
        }
    }

    /** Patient data: no browser or proxy keeps a copy. The file is complete before the first header is set. */
    private static void sendPatients(String fileName, String type, byte[] file, HttpServletResponse response)
            throws IOException {
        response.setContentType(type);
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("Content-Disposition", ContentDisposition.attachment().filename(fileName).build().toString());
        response.setContentLength(file.length);
        response.getOutputStream().write(file); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- attachment with a CSV or XLSX type and nosniff, built from what the server kept; not an HTML response
    }

    private static void sendCounts(ContentDisposition.Builder file, String csv, HttpServletResponse response)
            throws IOException {
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", file.build().toString());
        response.getWriter().write(csv); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- attachment with a CSV type; not an HTML response
    }

    private static String fileName(ReportEvaluator report) {
        return report.getName().replace("/", "---").replace(" ", "_");
    }
}
