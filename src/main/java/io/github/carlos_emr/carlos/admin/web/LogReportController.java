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
package io.github.carlos_emr.carlos.admin.web;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;

import jakarta.persistence.PersistenceException;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.core.NestedRuntimeException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.admin.service.LogReportLoader;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.Question;
import io.github.carlos_emr.carlos.admin.service.LogReportLoader.ReportProvider;
import io.github.carlos_emr.carlos.admin.service.ServerLogLoader;
import io.github.carlos_emr.carlos.admin.service.ServerLogLoader.ServerLog;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Administration &gt; Security Log Report, which lists the audit log, and the log files of the server.
 *
 * @since 2026-04-05
 */
@Controller
@RequiresPrivilege({"_admin", "_admin.reporting"})
public class LogReportController {

    private static final String PAGE = "admin/logReport";

    private static final Pattern DAY = Pattern.compile("[0-9]{4}-[0-9]{2}-[0-9]{2}");

    private final LogReportLoader reports;
    private final ServerLogLoader serverLogs;

    public LogReportController(LogReportLoader reports, ServerLogLoader serverLogs) {
        this.reports = reports;
        this.serverLogs = serverLogs;
    }

    @GetMapping(value = "/admin/LogReport", params = "!submit")
    public String show(LoggedInInfo user, Model model) {
        model.addAttribute("form", LogReportForm.EMPTY);
        model.addAttribute("providers", reports.providersFor(user));
        return PAGE;
    }

    /**
     * Lists the log. A log that cannot be read is said on the page, with status 500: an empty table would say that nobody
     * did anything in the period.
     */
    @GetOrPostMapping("/admin/LogReportRun")
    public String run(@ModelAttribute("form") LogReportForm form, LoggedInInfo user, HttpServletResponse response,
                      Model model) {
        try {
            List<ReportProvider> providers = reports.providersFor(user);
            model.addAttribute("providers", providers);
            Date from = form.from();
            Date until = form.until();
            if (from == null || until == null) {
                model.addAttribute("dateError", "Invalid date format. Please use YYYY-MM-DD.");
                return PAGE;
            }
            String provider = form.forAllProviders() ? null : form.providerNo();
            model.addAttribute("rows", reports.rows(user, providers, new Question(provider, form.forLogins(), from, until)));
        } catch (NestedRuntimeException | PersistenceException failure) {
            MiscUtils.getLogger().error("The log report failed: {}", LogSafe.exceptionTrace(failure));
            model.addAttribute("reportFailed", true);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
        return PAGE;
    }

    @GetMapping("/admin/ViewOscarLogging")
    public String showServerLog(@RequestParam(required = false) String reportDate,
                                @RequestParam(defaultValue = "general") String reportType, Model model) {
        model.addAttribute("reportDate", reportDate == null ? LocalDate.now().toString() : reportDate);
        model.addAttribute("reportType", reportType);
        if (reportDate != null) {
            if (!DAY.matcher(reportDate).matches()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid date format");
            }
            ServerLog log = serverLogs.load(reportType, reportDate);
            model.addAttribute("logText", log.text());
            model.addAttribute("problem", log.problem());
        }
        return "admin/oscarLogging";
    }
}
