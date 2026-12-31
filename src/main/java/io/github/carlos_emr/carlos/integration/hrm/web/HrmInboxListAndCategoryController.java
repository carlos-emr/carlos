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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportAccess;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMCategoryDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMCategory;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationOutcome;
import io.github.carlos_emr.carlos.hospitalReportManager.service.HrmReportMutationService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Clean-room Struts 7 action replacing {@code /hospitalReportManager/hrm} for HRM inbox
 * DataTables listing, category autocomplete search, inline category assignment, and explicit
 * HTTP 405/410 responses for retired provider confidentiality statements.
 *
 * <p>Enforces strict numeric parameter validation, safe sort-column mapping, non-admin provider
 * scoping, {@link HRMReportAccess} patient-lockout enforcement with non-leaking row counts, and
 * OntarioMD HRM v4.3 eNotification and unmatched-workqueue metadata.</p>
 *
 * @since 2026-12-20
 */
@PageController
public class HrmInboxListAndCategoryController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String JSON_CONTENT_TYPE = "application/json;charset=UTF-8";
    private static final int DEFAULT_PAGE_LENGTH = 25;
    private static final int MAX_PAGE_LENGTH = HrmReportListLoader.MAX_PAGE_LENGTH;

    private static final Map<String, String> DATATABLES_SORT_COLUMNS = Map.of(
            "patient_dob", "dob",
            "dob", "dob",
            "patient_name", "formattedName",
            "formattedName", "formattedName",
            "report_date", "reportDate",
            "reportDate", "reportDate",
            "sending_facility", "sourceFacility",
            "sourceFacility", "sourceFacility",
            "received_date", "timeReceived",
            "timeReceived", "timeReceived");

    private final transient SecurityInfoManager securityInfoManager;
    private final HrmReportListLoader listLoader;
    private final transient HRMCategoryDao hrmCategoryDao;
    private final HrmReportMutationService mutationService;

    public HrmInboxListAndCategoryController(
            SecurityInfoManager securityInfoManager,
            HrmReportListLoader listLoader,
            HRMCategoryDao hrmCategoryDao,
            HrmReportMutationService mutationService) {
        this.securityInfoManager = securityInfoManager;
        this.listLoader = listLoader;
        this.hrmCategoryDao = hrmCategoryDao;
        this.mutationService = mutationService;
    }

    @GetOrPostMapping("/hospitalReportManager/hrm")
    @RequiresSignIn("answers a missing _hrm, _hrm.administrator or _admin.hrm right with JSON")
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String rawMethod = request.getParameter("method");
        String normalizedMethod = rawMethod == null ? "" : rawMethod.trim().toLowerCase(Locale.ROOT);

        return switch (normalizedMethod) {
            case "getconfidentialitystatement" -> handleGetConfidentialityStatement(response);
            case "saveconfidentialitystatement" -> handleSaveConfidentialityStatement(request, response);
            case "searchcategory" -> handleSearchCategory(request, response);
            case "savecategory" -> handleSaveCategory(request, response);
            case "" -> handleListReports(request, response);
            default -> {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Unsupported HRM method");
                yield NONE;
            }
        };
    }

    private String handleGetConfidentialityStatement(HttpServletResponse response) throws IOException {
        writeError(response, HttpServletResponse.SC_GONE, "Confidentiality statements are retired");
        return NONE;
    }

    private String handleSaveConfidentialityStatement(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isPost(request)) {
            response.setHeader("Allow", "POST");
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST method required");
            return NONE;
        }
        writeError(response, HttpServletResponse.SC_GONE, "Confidentiality statements are retired");
        return NONE;
    }

    private String handleSearchCategory(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        String query = request.getParameter("query");
        List<HRMCategory> categories = hrmCategoryDao.search(query);
        ObjectNode root = JSON.createObjectNode();
        ArrayNode results = JSON.createArrayNode();
        if (categories != null) {
            for (HRMCategory cat : categories) {
                if (cat == null) {
                    continue;
                }
                ObjectNode item = JSON.createObjectNode();
                if (cat.getId() != null) {
                    item.put("id", cat.getId().intValue());
                }
                item.put("mnemonic", safe(cat.getSubClassNameMnemonic()));
                item.put("name", safe(cat.getCategoryName()));
                results.add(item);
            }
        }
        root.set("results", results);
        writeJson(response, HttpServletResponse.SC_OK, root);
        return NONE;
    }

    private String handleSaveCategory(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!isPost(request)) {
            response.setHeader("Allow", "POST");
            writeError(response, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST method required");
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.WRITE, null)) {
            writeJson(response, HttpServletResponse.SC_FORBIDDEN, JSON.createObjectNode());
            return NONE;
        }

        Integer hrmDocumentId = parsePositiveInteger(request.getParameter("hrmDocumentId"));
        Integer categoryId = parsePositiveInteger(request.getParameter("categoryId"));
        if (hrmDocumentId == null || categoryId == null) {
            writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
            return NONE;
        }

        HRMCategory category = hrmCategoryDao.find(categoryId.intValue());
        if (category == null) {
            writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
            return NONE;
        }
        HrmReportMutationOutcome outcome =
                mutationService.updateCategory(loggedInInfo, String.valueOf(hrmDocumentId), String.valueOf(categoryId));
        if (outcome == null || !outcome.success()) {
            // Return the same 200 {} response as a missing document to avoid a locked-patient existence oracle.
            writeJson(response, HttpServletResponse.SC_OK, JSON.createObjectNode());
            return NONE;
        }

        LogAction.addLogSynchronous(
                loggedInInfo,
                LogConst.UPDATE,
                LogConst.CON_HRM,
                String.valueOf(hrmDocumentId),
                null,
                "categoryId=" + category.getId());

        ObjectNode result = JSON.createObjectNode();
        result.put("value", safe(category.getSubClassNameMnemonic()) + ":" + safe(category.getCategoryName()));
        writeJson(response, HttpServletResponse.SC_OK, result);
        return NONE;
    }

    private String handleListReports(
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, null)) {
            throw new SecurityException("missing required sec object (_hrm)");
        }

        Integer draw = parseOptionalInteger(request.getParameter("draw"), 1);
        if (draw == null) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid draw parameter");
            return NONE;
        }

        Integer start = parseOptionalInteger(request.getParameter("start"), 0);
        if (start == null || start.intValue() < 0) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid start parameter");
            return NONE;
        }

        Integer rawLength = parseOptionalInteger(request.getParameter("length"), DEFAULT_PAGE_LENGTH);
        if (rawLength == null || rawLength.intValue() < 0) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid length parameter");
            return NONE;
        }
        int effectiveLength = Math.min(rawLength.intValue(), MAX_PAGE_LENGTH);

        String orderColumn = null;
        String rawOrderCol = request.getParameter("order[0][column]");
        if (rawOrderCol != null && !rawOrderCol.isBlank()) {
            Integer colIndex = parseOptionalInteger(rawOrderCol, -1);
            if (colIndex == null || colIndex.intValue() < 0) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "Invalid order column parameter");
                return NONE;
            }
            String submittedColumnKey = request.getParameter("columns[" + colIndex + "][data]");
            if (submittedColumnKey != null && !submittedColumnKey.isBlank()) {
                orderColumn = DATATABLES_SORT_COLUMNS.get(submittedColumnKey.trim());
            }
        }

        String rawOrderDir = request.getParameter("order[0][dir]");
        String orderDirection = "DESC";
        if (rawOrderDir != null && !rawOrderDir.isBlank()) {
            String upperDir = rawOrderDir.trim().toUpperCase(Locale.ROOT);
            if ("ASC".equals(upperDir) || "DESC".equals(upperDir)) {
                orderDirection = upperDir;
            }
        }

        boolean isAdmin = securityInfoManager.hasPrivilege(
                loggedInInfo, "_hrm.administrator", SecurityInfoManager.READ, null)
                || securityInfoManager.hasPrivilege(
                        loggedInInfo, "_admin.hrm", SecurityInfoManager.READ, null);
        String requestedProviderNo = trimToNull(request.getParameter("providerNo"));
        String effectiveProviderNo;
        if (!isAdmin) {
            effectiveProviderNo = trimToNull(loggedInInfo.getLoggedInProviderNo());
            if (effectiveProviderNo == null) {
                writeError(response, HttpServletResponse.SC_FORBIDDEN, "Provider identity required");
                return NONE;
            }
        } else if (requestedProviderNo == null || "ALL".equalsIgnoreCase(requestedProviderNo)) {
            effectiveProviderNo = null;
        } else {
            effectiveProviderNo = requestedProviderNo;
        }

        boolean providerUnmatched = "true".equalsIgnoreCase(safe(request.getParameter("providerUnmatched")));
        boolean noSignOff = "true".equalsIgnoreCase(safe(request.getParameter("noSignOff")));
        boolean demographicUnmatched = "true".equalsIgnoreCase(safe(request.getParameter("demographicUnmatched")));
        String reportClassFilter = trimToNull(request.getParameter("reportClass"));
        boolean eNotificationOnly = "true".equalsIgnoreCase(safe(request.getParameter("eNotificationOnly")));

        HrmReportListLoader.Page page = listLoader.load(loggedInInfo, new HrmReportListLoader.Filter(
                effectiveProviderNo, providerUnmatched, noSignOff, demographicUnmatched, reportClassFilter,
                eNotificationOnly, start.intValue(), effectiveLength, orderColumn, orderDirection));

        if (!page.rows().isEmpty()) {
            LogAction.addLogSynchronous(loggedInInfo, LogConst.READ, LogConst.CON_HRM);
        }

        ObjectNode payload = JSON.createObjectNode();
        payload.put("draw", draw.intValue());
        payload.put("recordsTotal", page.count());
        payload.put("recordsFiltered", page.count());
        payload.set("data", page.rows());
        writeJson(response, HttpServletResponse.SC_OK, payload);
        return NONE;
    }

    private static boolean isPost(HttpServletRequest request) {
        String method = request.getMethod();
        return method != null && "POST".equalsIgnoreCase(method.trim());
    }

    private static Integer parseOptionalInteger(String raw, int defaultValue) {
        if (raw == null || raw.isBlank()) {
            return Integer.valueOf(defaultValue);
        }
        try {
            return Integer.valueOf(Integer.parseInt(raw.trim()));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parsePositiveInteger(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            return parsed > 0 ? Integer.valueOf(parsed) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static void writeError(HttpServletResponse response, int status, String message) throws IOException {
        ObjectNode node = JSON.createObjectNode();
        node.put("error", message);
        writeJson(response, status, node);
    }

    @SuppressFBWarnings(
            value = "XSS_SERVLET",
            justification = "response is application/json serialized by Jackson ObjectMapper, not an HTML XSS sink")
    private static void writeJson(HttpServletResponse response, int status, ObjectNode body) throws IOException {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(JSON_CONTENT_TYPE);
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(body.toString());
    }
}
