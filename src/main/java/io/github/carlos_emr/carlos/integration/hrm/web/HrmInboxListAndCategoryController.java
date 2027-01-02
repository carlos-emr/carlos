/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The list of hospital reports in the form that DataTables reads, the search for a category and the category of a
 * report, all as JSON.
 *
 * <p>Who has neither {@code _hrm.administrator} nor {@code _admin.hrm} sees the reports of one provider, their own.</p>
 *
 * @since 2026-12-20
 */
@Controller
public class HrmInboxListAndCategoryController {

    private static final int DEFAULT_PAGE_LENGTH = 25;

    /** The names of the columns in the rows, with the name that the query sorts by. A request may use either. */
    private static final Map<String, String> SORT_COLUMNS = Map.of(
            "patient_dob", "dob",
            "patient_name", "formattedName",
            "report_date", "reportDate",
            "sending_facility", "sourceFacility",
            "received_date", "timeReceived");

    private final SecurityInfoManager rights;
    private final HrmReportListLoader reports;
    private final HRMCategoryDao categories;
    private final HrmReportMutationService mutations;

    public HrmInboxListAndCategoryController(SecurityInfoManager rights, HrmReportListLoader reports,
                                             HRMCategoryDao categories, HrmReportMutationService mutations) {
        this.rights = rights;
        this.reports = reports;
        this.categories = categories;
        this.mutations = mutations;
    }

    @GetOrPostMapping(value = "/hospitalReportManager/hrm", params = "!method")
    @RequiresPrivilege("_hrm")
    public void list(@ModelAttribute HrmReportListForm form, LoggedInInfo user, HttpServletRequest request,
                     HttpServletResponse response) throws IOException {
        int start = form.start() == null ? 0 : form.start();
        int length = form.length() == null ? DEFAULT_PAGE_LENGTH : form.length();
        // DataTables sends the place of the column it sorts by, and the name of each column under its place.
        String place = StringUtils.trimToNull(request.getParameter("order[0][column]"));
        if (start < 0 || length < 0 || place != null && !place.matches("\\d{1,9}")) {
            JsonResponseWriter.write(response, HttpServletResponse.SC_BAD_REQUEST,
                    Map.of("error", "Invalid paging or order"));
            return;
        }
        String column = place == null ? null
                : StringUtils.trimToEmpty(request.getParameter("columns[" + Integer.parseInt(place) + "][data]"));
        boolean ascending = "ASC".equalsIgnoreCase(StringUtils.trim(request.getParameter("order[0][dir]")));

        String providerNo = StringUtils.trimToNull(form.providerNo());
        if (!seesAllProviders(user)) {
            providerNo = StringUtils.trimToNull(user.getLoggedInProviderNo());
            if (providerNo == null) {
                JsonResponseWriter.write(response, HttpServletResponse.SC_FORBIDDEN,
                        Map.of("error", "Provider identity required"));
                return;
            }
        } else if ("ALL".equalsIgnoreCase(providerNo)) {
            providerNo = null;
        }

        HrmReportListLoader.Page page = reports.load(user, new HrmReportListLoader.Filter(
                providerNo, form.providerUnmatched(), form.noSignOff(), form.demographicUnmatched(),
                StringUtils.trimToNull(form.reportClass()), form.eNotificationOnly(),
                start, Math.min(length, HrmReportListLoader.MAX_PAGE_LENGTH),
                column == null ? null : sortColumn(column), ascending ? "ASC" : "DESC"));
        if (!page.rows().isEmpty()) {
            LogAction.addLogSynchronous(user, LogConst.READ, LogConst.CON_HRM);
        }
        JsonResponseWriter.write(response, Map.of(
                "draw", form.draw() == null ? 1 : form.draw(),
                "recordsTotal", page.count(),
                "recordsFiltered", page.count(),
                "data", page.rows()));
    }

    /** @return {@code null} for a column that the list cannot be sorted by */
    private static String sortColumn(String name) {
        return SORT_COLUMNS.containsValue(name) ? name : SORT_COLUMNS.get(name);
    }

    private boolean seesAllProviders(LoggedInInfo user) {
        return rights.hasPrivilege(user, "_hrm.administrator", SecurityInfoManager.READ, null)
                || rights.hasPrivilege(user, "_admin.hrm", SecurityInfoManager.READ, null);
    }

    @GetOrPostMapping("/hospitalReportManager/hrmSearchCategory")
    @RequiresPrivilege("_hrm")
    public void searchCategory(@RequestParam(required = false) String query, HttpServletResponse response)
            throws IOException {
        List<Map<String, Object>> results = categories.search(query).stream().map(category -> Map.<String, Object>of(
                "id", category.getId(),
                "mnemonic", StringUtils.trimToEmpty(category.getSubClassNameMnemonic()),
                "name", StringUtils.trimToEmpty(category.getCategoryName()))).toList();
        JsonResponseWriter.write(response, Map.of("results", results));
    }

    /**
     * Files a report under a category. Whatever stands in the way, the answer is an empty object: a refusal of its own
     * would tell that the report exists and is filed to a patient whose chart is closed to the user.
     */
    @PostMapping("/hospitalReportManager/hrmSaveCategory")
    @RequiresPrivilege(value = "_hrm", level = SecurityInfoManager.WRITE)
    public void saveCategory(@RequestParam(required = false) String hrmDocumentId,
                             @RequestParam(required = false) String categoryId,
                             LoggedInInfo user, HttpServletResponse response) throws IOException {
        if (!mutations.updateCategory(user, hrmDocumentId, categoryId).success()) {
            JsonResponseWriter.write(response, Map.of());
            return;
        }
        HRMCategory category = categories.find(Integer.parseInt(categoryId.trim()));
        JsonResponseWriter.write(response, Map.of("value", StringUtils.trimToEmpty(category.getSubClassNameMnemonic())
                + ":" + StringUtils.trimToEmpty(category.getCategoryName())));
    }
}
