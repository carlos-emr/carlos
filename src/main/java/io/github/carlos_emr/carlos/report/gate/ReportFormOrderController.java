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
import io.github.carlos_emr.carlos.report.data.RptReportConfigData;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Gate and POST-only write action for {@code /report/ViewReportFormOrder}
 * ({@code reportFormOrder.jsp}, source #6628).
 *
 * @since 2026-12-06
 */
@PageController
public final class ReportFormOrderController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ReportFormOrderController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Authorizes read vs. write requests and executes Move Here order updates on POST.
     *
     * @return {@link #SUCCESS} to render {@code reportFormOrder.jsp}, or {@link #NONE} on HTTP error
     * @throws Exception if order persistence fails
     */
    @RequestMapping(path = "/report/ViewReportFormOrder", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportFormOrder.jsp")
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
            String submitMoveHere = bundle.getString("report.reportFormOrder.button.moveHere");
            if (submitMoveHere.equals(submit)) {
                String reportId = request.getParameter("id") != null ? request.getParameter("id").trim() : "0";
                try {
                    if (Integer.parseInt(reportId) < 0) {
                        response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid order parameters");
                        return NONE;
                    }
                } catch (NumberFormatException _) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid order parameters");
                    return NONE;
                }
                String saveAs = request.getParameter("save") != null ? request.getParameter("save") : "default";
                String itemId = request.getParameter("nameSelected") != null ? request.getParameter("nameSelected") : "";
                String newPos = request.getParameter("position") != null ? request.getParameter("position") : "";
                String targetId = request.getParameter("target");
                RptReportConfigData tableObj = new RptReportConfigData();
                try {
                    if (targetId == null || targetId.isEmpty()) {
                        tableObj.updateRecordOrder(saveAs, reportId, itemId, newPos);
                    } else {
                        tableObj.updateRecordOrder(saveAs, reportId, itemId, newPos, targetId);
                    }
                } catch (NumberFormatException _) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid order parameters");
                    return NONE;
                }
            }
        }
        return SUCCESS;
    }
}
