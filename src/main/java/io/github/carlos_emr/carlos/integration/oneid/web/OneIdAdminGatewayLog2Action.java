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
import java.time.format.DateTimeParseException;
import java.util.List;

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
 * @since 2026-12-05
 */
public class OneIdAdminGatewayLog2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE = 10_000;
    private static final int DEFAULT_LOOKBACK_DAYS = 7;
    private static final int MAX_WINDOW_DAYS = 90;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;
    private final transient OneIdGatewayTransactionLogDao gatewayLogDao;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminGatewayLog2Action() {
        this(new OneIdFeatureAvailability(), null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminGatewayLog2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdGatewayTransactionLogDao gatewayLogDao) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.gatewayLogDao = gatewayLogDao;
    }

    @Override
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
        Integer demographicNo = parseOptionalInt(req.getParameter("demographicNo"));
        String serviceCode = blankToNull(req.getParameter("serviceCode"));
        String outcomeCategory = blankToNull(req.getParameter("outcomeCategory"));
        String ref = blankToNull(req.getParameter("ref"));

        // Constrain queries to an indexed started_at range (idx_oneid_gw_tx_started) so service/outcome
        // filters never full-table scan growing transaction logs when exact-index filters are absent.
        LocalDate parsedFrom = parseLocalDate(req.getParameter("fromDate"));
        LocalDate parsedTo = parseLocalDate(req.getParameter("toDate"));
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

    private static Integer parseOptionalInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int parseIntOrDefault(String raw, int fallback) {
        Integer v = parseOptionalInt(raw);
        return v != null ? v : fallback;
    }

    private static LocalDate parseLocalDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
