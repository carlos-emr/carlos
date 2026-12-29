/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdGatewayTransactionLogDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdGatewayTransactionLog;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Read-only paginated viewer for {@code oneid_gateway_transaction_log}
 * ({@code GET /admin/oneId/gatewayLog}), gated strictly by Ontario billing region and
 * {@code _admin.oneid.audit r} (§9.3).
 *
 * <p>Supports filtering by date range ({@code fromDate}/{@code toDate} ISO-8601 {@code YYYY-MM-DD}),
 * {@code serviceCode}, {@code outcomeCategory}, {@code ref} (exact match on {@code x_request_id} or
 * {@code support_ref}), {@code providerNo}, and numeric {@code demographicNo}, ordered newest first
 * ({@code ORDER BY started_at DESC, id DESC}).</p>
 *
 * <p>A date or patient number that cannot be read is never left out of the search: the list would
 * then hold other patients' calls while the box still shows the one that was asked for. Nothing is
 * searched, and {@code oneIdGatewayFilterErrors} holds the text key for each such field.</p>
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdAdminGatewayLogController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE = 10_000;
    private static final int DEFAULT_LOOKBACK_DAYS = 7;
    private static final int MAX_WINDOW_DAYS = 90;
    private static final String FILTER_INVALID = "oneid.admin.gatewayLog.filterInvalid";
    private static final String FILTER_FROM_AFTER_TO = "oneid.admin.gatewayLog.filterFromAfterTo";
    private static final DateTimeFormatter DAY =
            DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT);
    /** Days outside these limits do not fit the search bounds a DATETIME column can be compared with. */
    private static final LocalDate FIRST_DAY = LocalDate.of(1900, 1, 1);
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 30);

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;
    private final transient OneIdGatewayTransactionLogDao gatewayLogDao;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminGatewayLogController() {
        this(new OneIdFeatureAvailability(), null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminGatewayLogController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdGatewayTransactionLogDao gatewayLogDao) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.gatewayLogDao = gatewayLogDao;
    }

    @RequestMapping(path = "/admin/oneId/gatewayLog", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/oneid/gatewayLog.jsp")
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        SecurityInfoManager sim = resolveBean(securityInfoManager, SecurityInfoManager.class);
        requirePrivilege(sim, req, OneIdPrivileges.ADMIN_AUDIT, "r");

        applySensitiveHeaders(resp);

        if (!"GET".equalsIgnoreCase(req.getMethod()) && !"HEAD".equalsIgnoreCase(req.getMethod())) {
            resp.setHeader("Allow", "GET, HEAD");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdProfileRuntimeLoader loader = resolveBean(runtimeLoader, OneIdProfileRuntimeLoader.class);
        byte[] deployBytes = OneIdExactBytes.toUtf8Bytes(loader.getTrustRoots().getDeploymentId());

        String providerNo = blankToNull(req.getParameter("providerNo"));
        Map<String, String> filterErrors = new LinkedHashMap<>();
        Integer demographicNo = readPatientNumber(req, filterErrors);
        String serviceCode = blankToNull(req.getParameter("serviceCode"));
        String outcomeCategory = blankToNull(req.getParameter("outcomeCategory"));
        String ref = blankToNull(req.getParameter("ref"));

        // Constrain queries to an indexed started_at range (idx_oneid_gw_tx_started) so service/outcome
        // filters never full-table scan growing transaction logs when exact-index filters are absent.
        LocalDate parsedFrom = readDay(req, "fromDate", filterErrors);
        LocalDate parsedTo = readDay(req, "toDate", filterErrors);
        if (parsedFrom != null && parsedTo != null && parsedFrom.isAfter(parsedTo)) {
            filterErrors.put("fromDate", FILTER_FROM_AFTER_TO);
        }
        req.setAttribute("oneIdGatewayFilterErrors", filterErrors);
        if (!filterErrors.isEmpty()) {
            req.setAttribute("oneIdGatewayRows", List.of());
            req.setAttribute("oneIdGatewayTotal", 0L);
            req.setAttribute("oneIdGatewayPage", 1);
            req.setAttribute("oneIdGatewayTotalPages", 1);
            return SUCCESS;
        }
        boolean hasExactIndexFilter = ref != null || providerNo != null || demographicNo != null;
        if (!hasExactIndexFilter) {
            LocalDate todayUtc = LocalDate.now(ZoneOffset.UTC);
            if (parsedTo == null) {
                parsedTo = todayUtc;
            }
            if (parsedFrom == null) {
                parsedFrom = parsedTo.minusDays(DEFAULT_LOOKBACK_DAYS);
            }
            if (parsedFrom.isBefore(parsedTo.minusDays(MAX_WINDOW_DAYS))) {
                parsedFrom = parsedTo.minusDays(MAX_WINDOW_DAYS);
            }
        }
        Instant fromInstant = parsedFrom != null ? parsedFrom.atStartOfDay(ZoneOffset.UTC).toInstant() : null;
        Instant toInstant = parsedTo != null
                ? parsedTo.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().minusNanos(1)
                : null;

        int page = Math.min(Math.max(1, parseIntOrDefault(req.getParameter("page"), 1)), MAX_PAGE);
        int offset = (page - 1) * DEFAULT_PAGE_SIZE;

        OneIdGatewayTransactionLogDao dao = resolveBean(gatewayLogDao, OneIdGatewayTransactionLogDao.class);
        List<OneIdGatewayTransactionLog> rows = dao.findFiltered(
                deployBytes, providerNo, demographicNo, serviceCode, outcomeCategory,
                ref, fromInstant, toInstant, offset, DEFAULT_PAGE_SIZE);
        long total = dao.countFiltered(
                deployBytes, providerNo, demographicNo, serviceCode, outcomeCategory,
                ref, fromInstant, toInstant);
        int totalPages = (int) Math.min(MAX_PAGE, Math.max(1L, (total + DEFAULT_PAGE_SIZE - 1) / DEFAULT_PAGE_SIZE));

        req.setAttribute("oneIdGatewayRows", rows);
        req.setAttribute("oneIdGatewayTotal", total);
        req.setAttribute("oneIdGatewayPage", page);
        req.setAttribute("oneIdGatewayTotalPages", totalPages);
        req.setAttribute("oneIdFromDate", parsedFrom != null ? parsedFrom.toString() : "");
        req.setAttribute("oneIdToDate", parsedTo != null ? parsedTo.toString() : "");
        return SUCCESS;
    }

    private static String blankToNull(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
    }

    private static Integer readPatientNumber(HttpServletRequest req, Map<String, String> errors) {
        String raw = blankToNull(req.getParameter("demographicNo"));
        if (raw == null) {
            return null;
        }
        int number = parseIntOrDefault(raw, 0);
        if (number < 1) {
            errors.put("demographicNo", FILTER_INVALID);
            return null;
        }
        return number;
    }

    private static LocalDate readDay(HttpServletRequest req, String field, Map<String, String> errors) {
        String raw = blankToNull(req.getParameter(field));
        if (raw == null) {
            return null;
        }
        try {
            LocalDate day = LocalDate.parse(raw, DAY);
            if (!day.isBefore(FIRST_DAY) && !day.isAfter(LAST_DAY)) {
                return day;
            }
        } catch (DateTimeParseException e) {
            // Named below, like a day outside the limits.
        }
        errors.put(field, FILTER_INVALID);
        return null;
    }

    private static int parseIntOrDefault(String raw, int fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
