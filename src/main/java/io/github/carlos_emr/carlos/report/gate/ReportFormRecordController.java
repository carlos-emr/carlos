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
package io.github.carlos_emr.carlos.report.gate;

import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.RptReportItem;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Gate and POST-only write action for {@code /report/ViewReportFormRecord}
 * ({@code reportFormRecord.jsp}, source #6628).
 *
 * @since 2026-12-06
 */
@PageController
public final class ReportFormRecordController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ReportFormRecordController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Authorizes read vs. write requests and executes Add/Delete/Restore report-item mutations on POST.
     *
     * @return {@link #SUCCESS} to render {@code reportFormRecord.jsp}, or {@link #NONE} on HTTP error
     * @throws Exception if report item persistence fails
     */
    @RequestMapping(path = "/report/ViewReportFormRecord", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportFormRecord.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        String method = request.getMethod();
        boolean isGetOrHead = "GET".equals(method) || "HEAD".equals(method);
        boolean isPost = "POST".equals(method);
        if (!isGetOrHead && !isPost) {
            response.setHeader("Allow", "GET, HEAD, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "GET, HEAD, or POST required");
            return NONE;
        }
        if (isGetOrHead && request.getParameter("submit") != null) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String requiredRight = isPost ? SecurityInfoManager.WRITE : SecurityInfoManager.READ;
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", requiredRight, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", requiredRight, null))) {
            throw new SecurityException("missing required sec object (_report or _admin.reporting)");
        }

        if (isPost) {
            String submit = request.getParameter("submit");
            Locale locale = request.getLocale() != null ? request.getLocale() : Locale.getDefault();
            ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", locale);
            String submitAdd = bundle.getString("report.reportList.btnAdd");
            String submitDelete = bundle.getString("report.reportList.btnDelete");
            String submitRestore = bundle.getString("report.reportList.btnRestore");
            String msg = "";
            if (submitAdd.equals(submit)) {
                String strReportName = request.getParameter("name") != null ? request.getParameter("name") : "";
                RptReportItem reportItem = new RptReportItem();
                reportItem.setReport_name(strReportName);
                if (!reportItem.insertRecord()) {
                    msg = bundle.getString("report.reportList.msgReportNotAdded");
                }
            } else if (submitDelete.equals(submit) || submitRestore.equals(submit)) {
                String strReportId = request.getParameter("id") != null ? request.getParameter("id").trim() : "";
                int reportId;
                try {
                    reportId = Integer.parseInt(strReportId);
                } catch (NumberFormatException _) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report id");
                    return NONE;
                }
                if (reportId < 0) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report id");
                    return NONE;
                }
                RptReportItem reportItem = new RptReportItem();
                if (submitDelete.equals(submit)) {
                    if (!reportItem.deleteRecord(reportId)) {
                        msg = bundle.getString("report.reportList.msgReportNotDeleted");
                    }
                } else {
                    if (!reportItem.unDeleteRecord(reportId)) {
                        msg = bundle.getString("report.reportList.msgReportNotUndeleted");
                    }
                }
            }
            if (!msg.isEmpty()) {
                request.setAttribute("reportFormRecordMsg", msg);
            }
        }
        return SUCCESS;
    }
}
