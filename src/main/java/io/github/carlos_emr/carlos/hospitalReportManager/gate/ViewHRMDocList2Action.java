/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.gate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.viewmodel.HrmDocListViewModel;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Read-only view gate for {@code displayHRMDocList.jsp} -- the per-patient
 * HRM document popup opened from the encounter left navbar. Enforces {@code _hrm r}
 * and per-patient {@link HRMReportAccess} rules before assembling an immutable
 * {@link HrmDocListViewModel} for scriptlet-free rendering.
 */
public final class ViewHRMDocList2Action extends ActionSupport {

    public static final String VIEW_MODEL_ATTRIBUTE = "hrmDocListViewModel";

    HttpServletRequest request = ServletActionContext.getRequest();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            throw new SecurityException("missing required sec object (_hrm r)");
        }
        String rawDemoNo = request.getParameter("demographic_no");
        Integer patient = HRMReportAccess.number(rawDemoNo);
        if (patient != null && patient > 0 && !HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, patient)) {
            throw HRMReportAccess.denied();
        }

        String orderBy = request.getParameter("orderBy");
        if (orderBy == null || orderBy.isBlank()) {
            orderBy = "report_date";
        }
        boolean orderAsc = Boolean.parseBoolean(request.getParameter("orderAsc"));
        String normalizedDemoNo = (patient != null && patient > 0) ? String.valueOf(patient) : "";

        List<HrmDocListViewModel.HrmDocListRow> rows = loadRowsSafely(
                loggedInInfo, orderBy, orderAsc, normalizedDemoNo);
        request.setAttribute(
                VIEW_MODEL_ATTRIBUTE,
                new HrmDocListViewModel(normalizedDemoNo, orderBy, orderAsc, rows));
        return SUCCESS;
    }

    private static List<HrmDocListViewModel.HrmDocListRow> loadRowsSafely(
            LoggedInInfo loggedInInfo,
            String orderBy,
            boolean orderAsc,
            String demographicNo) {
        if (demographicNo.isEmpty()) {
            return List.of();
        }
        ArrayList<HashMap<String, ? extends Object>> rawDocs;
        try {
            rawDocs = HRMUtil.listHRMDocuments(loggedInInfo, orderBy, orderAsc, demographicNo, true);
        } catch (RuntimeException ignored) {
            return List.of();
        }
        if (rawDocs == null || rawDocs.isEmpty()) {
            return List.of();
        }
        List<HrmDocListViewModel.HrmDocListRow> rows = new ArrayList<>(rawDocs.size());
        for (HashMap<String, ? extends Object> entry : rawDocs) {
            if (entry == null || entry.get("id") == null) {
                continue;
            }
            rows.add(new HrmDocListViewModel.HrmDocListRow(
                    str(entry.get("id")),
                    str(entry.get("report_type")),
                    str(entry.get("description")),
                    str(entry.get("report_status")),
                    str(entry.get("report_date")),
                    str(entry.get("time_received")),
                    str(entry.get("category")),
                    str(entry.get("class_subclass")),
                    str(entry.get("duplicateLabIds"))));
        }
        return rows;
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
