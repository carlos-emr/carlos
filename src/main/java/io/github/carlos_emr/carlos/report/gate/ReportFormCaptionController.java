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
import io.github.carlos_emr.carlos.report.data.RptTableFieldNameCaption;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Gate and POST-only write action for {@code /report/ViewReportFormCaption}
 * ({@code reportFormCaption.jsp}, source #6628).
 *
 * @since 2026-12-06
 */
@PageController
public final class ReportFormCaptionController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ReportFormCaptionController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Authorizes read vs. write requests and executes Add/Update field caption writes on POST.
     *
     * @return {@link #SUCCESS} to render {@code reportFormCaption.jsp}, or {@link #NONE} on HTTP error
     * @throws Exception if caption persistence fails
     */
    @RequestMapping(path = "/report/ViewReportFormCaption", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportFormCaption.jsp")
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
            String submitAdd = bundle.getString("global.btnAdd");
            String submitUpdate = bundle.getString("report.reportFormCaption.button.update");
            if (submitAdd.equals(submit) || submitUpdate.equals(submit)) {
                String tableName = request.getParameter("tableName") != null ? request.getParameter("tableName") : "";
                String name = request.getParameter("name") != null ? request.getParameter("name") : "";
                String caption = request.getParameter("caption") != null ? request.getParameter("caption") : "";

                RptTableFieldNameCaption tableObj = new RptTableFieldNameCaption();
                if (!tableObj.isAllowedTable(tableName) || !tableObj.isAllowedColumn(tableName, name)) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report table or column");
                    return NONE;
                }
                tableObj.setTable_name(tableName);
                tableObj.setName(name);
                tableObj.setCaption(caption);
                if (submitAdd.equals(submit)) {
                    tableObj.insertRecord();
                } else {
                    tableObj.updateRecord();
                }
            }
        }
        return SUCCESS;
    }
}
