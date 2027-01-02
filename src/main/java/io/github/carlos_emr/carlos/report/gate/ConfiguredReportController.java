/**
 * Copyright (c) 2006-. OSCARservice, OpenSoft System. All Rights Reserved.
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.gate;

import java.io.IOException;
import java.util.Locale;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ReportItemDao;
import io.github.carlos_emr.carlos.commn.model.ReportItem;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportLimitNotice;
import io.github.carlos_emr.carlos.report.pageUtil.RptFormQuery;
import io.github.carlos_emr.carlos.report.service.ConfiguredReportService;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Asks for the filters of a configured report and runs it, as a page or as a file.
 *
 * <p>The conditions of the filters are stored with the report and are never taken from a request.</p>
 */
@Controller
public class ConfiguredReportController {

    private static final Logger logger = MiscUtils.getLogger();

    private final ReportItemDao reports;
    private final ConfiguredReportService configuredReports;

    public ConfiguredReportController(ReportItemDao reports, ConfiguredReportService configuredReports) {
        this.reports = reports;
        this.configuredReports = configuredReports;
    }

    @GetMapping("/report/ViewReportFilter")
    @RequiresPrivilege("_report")
    public String showFilters(@RequestParam int id, Locale locale, Model model) {
        model.addAttribute("report", report(id));
        model.addAttribute("filters", configuredReports.filters(id));
        model.addAttribute("calendarLang", ReportCalendarLocale.calendarScript(locale));
        return "report/reportFilter";
    }

    @GetOrPostMapping(value = "/report/ViewReportResult", params = "submit!=Report in CSV")
    @RequiresPrivilege("_report")
    public String showResult(@RequestParam int id, HttpServletRequest request, LoggedInInfo user, Model model)
            throws Exception {
        model.addAttribute("report", report(id));
        ConfiguredReportService.Table result = run(id, request);
        audit(user, LogConst.READ, id, result);
        model.addAttribute("result", result);
        return "report/reportResult";
    }

    @PostMapping("/report/ReportResultExportCsv")
    @RequiresPrivilege("_report")
    public void exportCsv(@RequestParam int id, HttpServletRequest request, LoggedInInfo user, HttpServletResponse response)
            throws Exception {
        String name = ContentDispositionHeader.sanitizeStrictFilename(report(id).getReportName(), "report");
        ConfiguredReportService.Table result = run(id, request);
        byte[] file = configuredReports.csv(result);
        audit(user, LogConst.EXPORT, id, result);
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(name + ".csv", "report.csv"));
        response.setHeader("X-Content-Type-Options", "nosniff");
        response.setContentLength(file.length);
        response.getOutputStream().write(file); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- bounded UTF-8 CSV attachment with text/csv and nosniff headers; not HTML
    }

    private ConfiguredReportService.Table run(int id, HttpServletRequest request) throws Exception {
        ReportFilterForm form = ReportFilterForm.read(request);
        return configuredReports.run(id, form.ticked(), form.values());
    }

    /** The page with the filters is older than the filters: the user is told to open it again. */
    @ExceptionHandler(RptFormQuery.UnknownReportFilterException.class)
    public void filterUnknown(HttpServletRequest request, HttpServletResponse response) throws IOException {
        logger.warn("Report refused: the selected filters are not this report's active filters");
        RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                "error.refusal.reportFilterSelection",
                "The report filter selection does not match this report's filters; reload the report filter page.");
    }

    /**
     * A report that reaches a limit is no fault of the server: the user can narrow it, or ask for the limit to be raised.
     * The error page names the limit and its setting.
     */
    @ExceptionHandler
    public void limitReached(ConfiguredReportQuery.LimitExceededException refusal, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        logger.warn("Report refused by its {} limit of {}", refusal.limit().setting(), refusal.value());
        ReportLimitNotice.publish(request, refusal.limit(), refusal.value());
        response.sendError(refusal.limit() == ConfiguredReportQuery.Limit.CSV
                ? HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE : HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                refusal.limit().english(refusal.value()));
    }

    /** Who got which report, and how much of it: no value of the report itself. */
    private static void audit(LoggedInInfo user, String action, int id, ConfiguredReportService.Table result) {
        LogAction.addLogSynchronous(user, action, "configured_report", String.valueOf(id), null, "rows=" + result.rows().size());
    }

    private ReportItem report(int id) {
        ReportItem report = reports.find(id);
        if (report == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return report;
    }
}
