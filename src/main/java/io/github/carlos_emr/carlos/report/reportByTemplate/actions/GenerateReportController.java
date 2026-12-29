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
//This action generates the report after the user filled in all the params


package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportFactory;
import io.github.carlos_emr.carlos.report.reportByTemplate.Reporter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Runs a Report by Template report and keeps its CSV on the server for export downloads.
 *
 * <p>The reporter implementation is derived strictly from the stored active
 * {@link ReportTemplates} record for {@code templateId}, never from the request's
 * {@code type} parameter (source #6628).</p>
 *
 * @since 2006-12-21
 */
@PageController
public class GenerateReportController extends PageSupport {
    private final ReportTemplatesDao reportTemplatesDao;

    GenerateReportController(ReportTemplatesDao reportTemplatesDao) {
        this.reportTemplatesDao = reportTemplatesDao;
    }

    /**
     * Resolves the stored active report template named by {@code templateId}, dispatches its
     * server-configured reporter, and when it succeeds keeps its CSV on the server for the
     * export buttons ({@link ReportCsvDownloads#offer}).
     *
     * @return {@link #SUCCESS} for the result page, or {@code "fail"} when the template or reporter refused/failed
     * @throws SecurityException when the signed-in provider has neither {@code _admin} nor {@code _report} read
     */
    @GetOrPostMapping("/oscarReport/reportByTemplate/GenerateReportAction")
    @RequiresPrivilege({"_admin", "_report"})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/resultReport.jsp")
    @Outcome(name = "fail", view = "/WEB-INF/jsp/oscarReport/reportByTemplate/reportConfiguration.jsp")
    @Outcome(name = "unavailable", view = "/WEB-INF/jsp/oscarReport/reportByTemplate/resultUnavailable.jsp")
    public String execute(HttpServletRequest request) {

        HttpSession session = request.getSession(false);
        LoggedInInfo loggedInInfo;
        try {
            loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(session);
        } catch (IllegalStateException ended) {
            throw new SecurityException("The report session has ended", ended);
        }

        ReportTemplates storedTemplate = resolveActiveTemplate(request.getParameter("templateId"));
        if (storedTemplate == null) {
            request.setAttribute("errormsg", "Report template not found or inactive.");
            return "unavailable";
        }

        request.setAttribute("templateid", String.valueOf(storedTemplate.getId()));
        Reporter reporter = ReportFactory.getReporter(storedTemplate.getType());
        if (reporter == null) {
            request.setAttribute("errormsg", "Unsupported report template type.");
            return "fail";
        }

        if (reporter.generateReport(request)) {
            // Keep the CSV on the server for the export buttons; the result page carries only a token.
            ReportCsvDownloads.offer(request, loggedInInfo.getLoggedInProviderNo(), session);
            return SUCCESS;
        }

        return "fail";
    }

    private ReportTemplates resolveActiveTemplate(String rawTemplateId) {
        if (rawTemplateId == null || rawTemplateId.isBlank()) {
            return null;
        }
        int templateId;
        try {
            templateId = Integer.parseInt(rawTemplateId.trim());
        } catch (NumberFormatException _) {
            return null;
        }
        if (templateId <= 0) {
            return null;
        }
        ReportTemplates template = reportTemplatesDao.find(templateId);
        return template != null && template.getActive() == 1 ? template : null;
    }
}
