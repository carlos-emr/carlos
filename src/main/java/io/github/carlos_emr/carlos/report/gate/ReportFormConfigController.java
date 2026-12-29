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

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.RptReportConfigData;
import io.github.carlos_emr.carlos.report.data.RptTableFieldNameCaption;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Gate and POST-only write action for {@code /report/ViewReportFormConfig}
 * ({@code reportFormConfig.jsp}, source #6628).
 *
 * <p>GET/HEAD renders the form configuration view with {@code _report r} or
 * {@code _admin.reporting r}. Any GET/HEAD carrying {@code submit} is rejected with HTTP 405.
 * POST mutations require {@code _report w} or {@code _admin.reporting w} and validate
 * table/column identifiers against {@link RptTableFieldNameCaption}.</p>
 *
 * @since 2026-12-06
 */
@PageController
public final class ReportFormConfigController extends PageSupport {

    private static final String SAVE_AS = "default";

    private final SecurityInfoManager securityInfoManager;

    public ReportFormConfigController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Authorizes read vs. write requests and executes Add/Delete field configuration writes on POST.
     *
     * @return {@link #SUCCESS} to render {@code reportFormConfig.jsp}, or {@link #NONE} on HTTP error
     * @throws Exception if configuration persistence fails
     */
    @RequestMapping(path = "/report/ViewReportFormConfig", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportFormConfig.jsp")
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

        // The buttons post these words in every language; only their labels are translated.
        String submit = request.getParameter("submit");
        boolean selectsTable = isPost && "Go".equals(submit);
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String requiredRight = isPost && !selectsTable ? SecurityInfoManager.WRITE : SecurityInfoManager.READ;
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", requiredRight, null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", requiredRight, null))) {
            throw new SecurityException("missing required sec object (_report or _admin.reporting)");
        }

        if (isPost && !selectsTable) {
            String submitAdd = "Add";
            String submitDelete = "Delete";

            if (submitAdd.equals(submit) || submitDelete.equals(submit)) {
                String reportId = request.getParameter("id") != null ? request.getParameter("id") : "0";
                String tableName = request.getParameter("tableName") != null ? request.getParameter("tableName") : "";
                RptTableFieldNameCaption fieldValidator = new RptTableFieldNameCaption();
                if (!fieldValidator.isAllowedTable(tableName)) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report table");
                    return NONE;
                }
                int parsedReportId;
                try {
                    parsedReportId = Integer.parseInt(reportId.trim());
                } catch (NumberFormatException _) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report id");
                    return NONE;
                }
                if (parsedReportId < 0) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report id");
                    return NONE;
                }

                String[] selected = submitAdd.equals(submit)
                        ? request.getParameterValues("selField")
                        : request.getParameterValues("selConfig");
                if (selected != null) {
                    List<String[]> validatedItems = new ArrayList<>(selected.length);
                    for (String item : selected) {
                        if (item == null) {
                            continue;
                        }
                        int sep = item.indexOf('|');
                        if (sep < 0) {
                            continue;
                        }
                        String caption = item.substring(0, sep).trim();
                        String columnName = item.substring(sep + 1).trim();
                        if (!fieldValidator.isAllowedColumn(tableName, columnName)) {
                            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid report column");
                            return NONE;
                        }
                        validatedItems.add(new String[]{caption, columnName});
                    }
                    RptReportConfigData configData = new RptReportConfigData();
                    for (String[] pair : validatedItems) {
                        configData.setReport_id(parsedReportId);
                        configData.setTable_name(tableName);
                        configData.setName(pair[1]);
                        configData.setCaption(pair[0]);
                        configData.setSave(SAVE_AS);
                        if (submitAdd.equals(submit)) {
                            configData.insertRecordWithOrder();
                        } else {
                            configData.deleteRecord();
                        }
                    }
                }
            }
        }
        return SUCCESS;
    }
}
