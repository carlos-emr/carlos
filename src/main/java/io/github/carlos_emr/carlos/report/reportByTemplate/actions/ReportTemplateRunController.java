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
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.util.Optional;

import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.CsvSpreadsheet;
import io.github.carlos_emr.carlos.report.SpreadsheetExport;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportFactory;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.Reporter;
import io.github.carlos_emr.carlos.util.ConversionUtils;
import io.github.carlos_emr.carlos.utility.ClientAbort;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Runs a report template and sends its result as a CSV or XLSX file.
 *
 * <p>The files are built from what {@link ReportCsvDownloads} kept of the run for this session and this user. The page
 * with the result holds only a token for it, so a file is always what the query returned and never what a browser sends.
 * A result that is no longer kept is answered with 410 and a page that offers to run the report again. Neither file is
 * ever copied whole: the CSV is written as it is kept, the workbook row by row.</p>
 *
 * @since 2006-12-21
 */
@Controller
@RequiresPrivilege({"_admin", "_report"})
public class ReportTemplateRunController {

    private static final Logger logger = MiscUtils.getLogger();

    private static final String CONFIGURATION = "oscarReport/reportByTemplate/reportConfiguration";
    private static final String RESULT = "oscarReport/reportByTemplate/resultReport";
    private static final String UNAVAILABLE = "oscarReport/reportByTemplate/resultUnavailable";

    private final ReportTemplatesDao templates;
    private final ReportFactory reportFactory;
    private final SecurityInfoManager securityInfoManager;
    private final ReportManager reportManager;

    public ReportTemplateRunController(
            ReportTemplatesDao templates,
            ReportFactory reportFactory,
            SecurityInfoManager securityInfoManager,
            ReportManager reportManager) {
        this.templates = templates;
        this.reportFactory = reportFactory;
        this.securityInfoManager = securityInfoManager;
        this.reportManager = reportManager;
    }

    /**
     * The author of a template names its parameters, so the reporter reads them from the request itself. Which reporter
     * runs is stored with the template; the {@code type} that the page sends decides nothing.
     */
    @GetOrPostMapping("/oscarReport/reportByTemplate/GenerateReportAction")
    public String run(@RequestParam(required = false) String templateId, HttpServletRequest request, Model model) {
        // The session that asked, also if it ends or another one begins while the report runs.
        HttpSession session = request.getSession(false);
        LoggedInInfo user;
        String providerNo;
        try {
            user = LoggedInInfo.getLoggedInInfoFromSession(session);
            providerNo = user.getLoggedInProviderNo();
        } catch (IllegalStateException ended) {
            throw new SecurityException("The report session has ended", ended);
        }

        ReportTemplates template = activeTemplate(templateId);
        if (template == null) {
            model.addAttribute("errormsg", "Report template not found or inactive.");
            return UNAVAILABLE;
        }
        String resolvedId = String.valueOf(template.getId());
        model.addAttribute("templateid", resolvedId);
        Reporter reporter = reportFactory.createReporter(template.getType());
        if (reporter == null) {
            model.addAttribute("errormsg", "Unsupported report template type.");
            populateConfiguration(resolvedId, user, model);
            return CONFIGURATION;
        }
        if (!reporter.generateReport(request)) {
            populateConfiguration(resolvedId, user, model);
            return CONFIGURATION;
        }
        ReportCsvDownloads.offer(request, providerNo, session);
        ReportTemplateAccess.resolve(securityInfoManager, user).applyTo(model);
        model.addAttribute("reportResult", ReportTemplateResultViewModel.from(request));
        return RESULT;
    }

    private void populateConfiguration(String templateId, LoggedInInfo user, Model model) {
        ReportTemplateAccess.resolve(securityInfoManager, user).applyTo(model);
        if (reportManager != null) {
            model.addAttribute("reportConfig", ReportTemplateConfigViewModel.from(reportManager.getReportTemplate(templateId)));
        }
    }

    @PostMapping("/oscarReport/reportByTemplate/ReportResultExportCsv")
    public String exportCsv(@ModelAttribute ReportResultForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        Optional<ReportCsvDownloads.Csv> kept = kept(form, user, request);
        if (kept.isEmpty()) {
            return runAgain(form, response, model);
        }
        response.setContentType("text/csv;charset=UTF-8");
        response.setContentLength(kept.get().byteLength());
        response.setHeader("Content-Disposition", "attachment; filename=\"oscarReport.csv\"");
        send(request, response, kept.get()::writeTo);
        return null;
    }

    @PostMapping("/oscarReport/reportByTemplate/ReportResultExportSpreadsheet")
    public String exportSpreadsheet(@ModelAttribute ReportResultForm form, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response, Model model) throws IOException {
        Optional<ReportCsvDownloads.Csv> kept = kept(form, user, request);
        if (kept.isEmpty()) {
            return runAgain(form, response, model);
        }
        // Every row is checked before the first byte goes out: afterwards an error could only cut the file.
        try {
            CsvSpreadsheet.check(kept.get()::reader);
        } catch (IOException | UncheckedIOException unreadable) {
            return failed(unreadable, HttpServletResponse.SC_BAD_REQUEST, request, response);
        } catch (IllegalArgumentException tooLarge) {
            return failed(tooLarge, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, request, response);
        }
        response.setContentType(SpreadsheetExport.CONTENT_TYPE);
        response.setHeader("Content-Disposition", "attachment; filename=\"oscarReport.xlsx\"");
        send(request, response, output -> CsvSpreadsheet.write(kept.get()::reader, output));
        return null;
    }

    /**
     * The page with the result says that it is being left. Its files stay: another tab may still offer them, and
     * {@link ReportCsvDownloads} drops them by age and number.
     */
    @PostMapping("/oscarReport/reportByTemplate/ViewClearSession")
    @RequiresPrivilege("_report")
    public void resultLeft(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_NO_CONTENT);
    }

    private ReportTemplates activeTemplate(String templateId) {
        int id = ConversionUtils.fromIntString(StringUtils.trim(templateId));
        ReportTemplates template = id > 0 ? templates.find(id) : null;
        return template != null && template.getActive() == 1 ? template : null;
    }

    private static Optional<ReportCsvDownloads.Csv> kept(ReportResultForm form, LoggedInInfo user, HttpServletRequest request) {
        return ReportCsvDownloads.find(request.getSession(false), user.getLoggedInProviderNo(), form.resultToken(),
                form.resultIndex());
    }

    private static String runAgain(ReportResultForm form, HttpServletResponse response, Model model) {
        // The token is a secret, so the log names no value.
        logger.info("Report by Template download refused: the result is no longer available to this session");
        response.setStatus(HttpServletResponse.SC_GONE);
        response.setHeader("Cache-Control", "no-store");
        int id = ConversionUtils.fromIntString(form.templateid());
        if (id > 0) {
            model.addAttribute("templateid", id);
        }
        return UNAVAILABLE;
    }

    /** What writes a file to the browser. */
    @FunctionalInterface
    private interface FileWriter {
        void writeTo(OutputStream output) throws IOException;
    }

    /** Patient data: no browser or proxy keeps a copy. */
    private static void send(HttpServletRequest request, HttpServletResponse response, FileWriter file) throws IOException {
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setHeader("Cache-Control", "no-store");
        try {
            file.writeTo(response.getOutputStream()); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- attachment with a CSV or XLSX type and nosniff, built from the server-kept report result; not an HTML response
        } catch (IOException | RuntimeException failure) {
            // The rest of a file that has begun cannot be replaced by a message: the connection is cut instead.
            if (ClientAbort.isClientAbort(failure) || response.isCommitted()) {
                throw failure;
            }
            response.reset();
            failed(failure, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, request, response);
        }
    }

    private static String failed(Exception failure, int status, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        logger.error("Report by Template download failed: {}", LogSafe.exceptionTrace(failure));
        response.setStatus(status);
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(LocaleUtils.getMessage(request, "report.byTemplate.downloadFailed"));
        return null;
    }
}
