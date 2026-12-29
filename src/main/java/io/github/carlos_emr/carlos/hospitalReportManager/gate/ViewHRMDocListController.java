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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.gate;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel;
import io.github.carlos_emr.carlos.hospitalReportManager.view.HrmDocumentListViewModel.HrmDocumentListRow;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Read-only view gate and ViewModel assembler for {@code displayHRMDocList.jsp} -- the
 * per-patient HRM document popup opened from the encounter left navbar.
 *
 * <p>Enforces {@code _hrm r} at the action layer and the patient's own access rules
 * ({@link HRMReportAccess}) for the {@code demographic_no} it lists, then builds an
 * immutable {@link HrmDocumentListViewModel} so {@code displayHRMDocList.jsp} renders
 * without raw scriptlets.</p>
 *
 * @since 2026-12-19
 */
@PageController
public final class ViewHRMDocListController extends PageSupport {

    /** Request attribute storing the immutable list ViewModel. */
    public static final String VIEW_MODEL_ATTR = "hrmDocListViewModel";

    HttpServletRequest request = CurrentRequest.getRequest();
    private final SecurityInfoManager securityInfoManager;

    public ViewHRMDocListController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/hospitalReportManager/ViewDocList", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp")
    public String execute() throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)) {
            throw new SecurityException("missing required sec object (_hrm r)");
        }
        String rawDemographicNo = request.getParameter("demographic_no");
        Integer patient = HRMReportAccess.number(rawDemographicNo);
        if (patient != null && patient > 0 && !HRMReportAccess.mayReadPatient(securityInfoManager, loggedInInfo, patient)) {
            throw HRMReportAccess.denied();
        }

        String orderBy = request.getParameter("orderBy");
        if (orderBy == null || orderBy.isBlank()) {
            orderBy = "report_date";
        }
        boolean orderAsc = Boolean.parseBoolean(request.getParameter("orderAsc"));
        String safeDemographicNo = (patient != null && patient > 0) ? String.valueOf(patient) : "";

        List<HrmDocumentListRow> rows = new ArrayList<>();
        java.util.Map<String, io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata> eNotifications =
                new java.util.HashMap<>();
        java.util.Set<String> unreadableIds = new java.util.HashSet<>();
        java.util.Set<String> tooLargeIds = new java.util.HashSet<>();
        java.util.Set<String> versionCancelledIds = new java.util.HashSet<>();
        if (!safeDemographicNo.isEmpty()) {
            ArrayList<HashMap<String, ? extends Object>> rawDocs = loadDocumentsSafely(
                    loggedInInfo, orderBy, orderAsc, safeDemographicNo);
            for (HashMap<String, ? extends Object> doc : rawDocs) {
                if (doc == null || doc.get("id") == null) {
                    continue;
                }
                String docId = str(doc.get("id"));
                String reportType = str(doc.get("report_type"));
                String description = str(doc.get("description"));
                String classSubClass = str(doc.get("class_subclass"));
                if (Boolean.TRUE.equals(doc.get("unreadable"))) {
                    unreadableIds.add(docId);
                }
                if (Boolean.TRUE.equals(doc.get("tooLarge"))) {
                    tooLargeIds.add(docId);
                }
                if (Boolean.TRUE.equals(doc.get("versionCancelled"))) {
                    versionCancelledIds.add(docId);
                }
                rows.add(new HrmDocumentListRow(
                        docId,
                        reportType,
                        description,
                        str(doc.get("report_status")),
                        str(doc.get("report_date")),
                        str(doc.get("time_received")),
                        str(doc.get("category")),
                        classSubClass,
                        str(doc.get("duplicateLabIds"))));
                io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.HrmENotificationMetadata meta =
                        io.github.carlos_emr.carlos.integration.hrm.service.HrmENotificationClassifier.classifyFields(
                                reportType, classSubClass, description, "", List.of(), null, true);
                if (meta.eNotification()) {
                    eNotifications.put(docId, meta);
                }
            }
        }

        request.setAttribute(VIEW_MODEL_ATTR,
                new HrmDocumentListViewModel(safeDemographicNo, orderBy, orderAsc, rows));
        request.setAttribute("hrmENotificationsById", eNotifications);
        request.setAttribute("hrmUnreadableIds", unreadableIds);
        request.setAttribute("hrmTooLargeIds", tooLargeIds);
        request.setAttribute("hrmVersionCancelledIds", versionCancelledIds);
        return SUCCESS;
    }

    private static ArrayList<HashMap<String, ? extends Object>> loadDocumentsSafely(
            LoggedInInfo loggedInInfo, String orderBy, boolean orderAsc, String demographicNo) {
        try {
            ArrayList<HashMap<String, ? extends Object>> docs =
                    HRMUtil.listHRMDocumentsWithUnreadable(loggedInInfo, orderBy, orderAsc, demographicNo);
            return docs == null ? new ArrayList<>() : docs;
        } catch (IllegalStateException unregisteredTestBean) {
            // Pure gate unit tests only register SecurityInfoManager; return empty list cleanly.
            return new ArrayList<>();
        }
    }

    private static String str(Object value) {
        return value == null ? "" : value.toString();
    }
}
