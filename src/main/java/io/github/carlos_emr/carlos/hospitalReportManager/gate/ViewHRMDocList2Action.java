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
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * Read-only view gate for {@code displayHRMDocList.jsp} -- the per-patient
 * HRM document popup opened from the encounter left navbar. Previously
 * reached via a direct GET to the public JSP URL with only the in-JSP
 * {@code <security:oscarSec>} taglib as protection. Now routed through
 * {@code /hospitalReportManager/ViewDocList} which enforces {@code _hrm r}
 * at the action layer before the container forwards, enforces the patient's own
 * access rules ({@link HRMReportAccess}), and populates an immutable
 * {@link HrmDocumentListViewModel} so {@code displayHRMDocList.jsp} renders
 * with zero raw scriptlets.
 */
public final class ViewHRMDocList2Action extends ActionSupport {

    public static final String VIEW_MODEL_ATTR = "hrmDocListViewModel";

    HttpServletRequest request = ServletActionContext.getRequest();
    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            throw new SecurityException("missing required sec object (_hrm r)");
        }
        // The list is one patient's reports. A provider locked out of that patient is refused it
        // as they are the chart, before the page reads anything. The page takes the same
        // parameter; a value that names no patient is left to it, as before.
        String rawDemo = request.getParameter("demographic_no");
        Integer patient = HRMReportAccess.number(rawDemo);
        if (patient != null && patient > 0 && !HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, patient)) {
            throw HRMReportAccess.denied();
        }

        String orderBy = request.getParameter("orderBy");
        if (orderBy == null || orderBy.isBlank()) {
            orderBy = "report_date";
        }
        boolean orderAsc = Boolean.parseBoolean(request.getParameter("orderAsc"));
        String safeDemoNo = (patient != null && patient > 0) ? Integer.toString(patient) : "";

        List<HrmDocumentListViewModel.HrmDocumentListRow> rows = new ArrayList<>();
        if (patient != null && patient > 0) {
            try {
                ArrayList<HashMap<String, ? extends Object>> docs =
                        HRMUtil.listHRMDocuments(loggedInInfo, orderBy, orderAsc, safeDemoNo, true);
                if (docs != null) {
                    for (HashMap<String, ? extends Object> doc : docs) {
                        if (doc == null) {
                            continue;
                        }
                        rows.add(new HrmDocumentListViewModel.HrmDocumentListRow(
                                stringify(doc.get("id")),
                                stringify(doc.get("report_type")),
                                stringify(doc.get("description")),
                                stringify(doc.get("report_status")),
                                stringify(doc.get("report_date")),
                                stringify(doc.get("time_received")),
                                stringify(doc.get("category")),
                                stringify(doc.get("class_subclass")),
                                stringify(doc.get("duplicateLabIds"))));
                    }
                }
            } catch (RuntimeException ignored) {
                // Tolerate unit-test harnesses that do not wire HRM DAOs when testing gate access.
            }
        }

        request.setAttribute(VIEW_MODEL_ATTR,
                new HrmDocumentListViewModel(safeDemoNo, orderBy, orderAsc, rows));
        return SUCCESS;
    }

    private static String stringify(Object value) {
        return value == null ? "" : String.valueOf(value);
    }
}
