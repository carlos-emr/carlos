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
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountNameResolver;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;
import java.util.stream.Stream;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Read-only paginated audit and secret-free operational counters viewer ({@code GET /admin/oneId/audit})
 * gated strictly by {@code _admin.oneid.audit r} (§8.2).
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdAdminAuditController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;
    private static final int DEFAULT_PAGE_SIZE = 50;
    private static final int MAX_PAGE = 10_000;

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;
    private final transient OneIdSecurityAuditDao auditDao;
    private final transient OneIdTokenCleanupQueueDao cleanupQueueDao;
    private final transient OneIdNotificationOutboxDao outboxDao;
    private final transient OneIdFederatedDenyLatch denyLatch;
    private final transient OneIdAccountNameResolver nameResolver;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminAuditController() {
        this(new OneIdFeatureAvailability(), null, null, null, null, null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminAuditController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdSecurityAuditDao auditDao,
            OneIdTokenCleanupQueueDao cleanupQueueDao,
            OneIdNotificationOutboxDao outboxDao,
            OneIdFederatedDenyLatch denyLatch,
            OneIdAccountNameResolver nameResolver) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.auditDao = auditDao;
        this.cleanupQueueDao = cleanupQueueDao;
        this.outboxDao = outboxDao;
        this.denyLatch = denyLatch;
        this.nameResolver = nameResolver;
    }

    @RequestMapping(path = "/admin/oneId/audit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/oneid/audit.jsp")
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

        OneIdAccountNameResolver names = resolveBean(nameResolver, OneIdAccountNameResolver.class);
        String account = blankToNull(req.getParameter("securityNo"));
        Integer secNoFilter = account != null ? names.findSecurityNo(account).orElse(null) : null;
        String eventType = blankToNull(req.getParameter("eventType"));
        String supportRef = blankToNull(req.getParameter("supportRef"));
        int page = Math.min(Math.max(1, parseIntOrDefault(req.getParameter("page"), 1)), MAX_PAGE);
        int offset = (page - 1) * DEFAULT_PAGE_SIZE;

        List<OneIdSecurityAudit> rows = List.of();
        long total = 0;
        if (account != null && secNoFilter == null) {
            // Searching without the filter would show the events of every account instead.
            req.setAttribute("oneIdAuditAccountUnknown", Boolean.TRUE);
        } else {
            OneIdSecurityAuditDao dao = resolveBean(auditDao, OneIdSecurityAuditDao.class);
            rows = dao.findFiltered(deployBytes, secNoFilter, eventType, supportRef, offset, DEFAULT_PAGE_SIZE);
            total = dao.countFiltered(deployBytes, secNoFilter, eventType, supportRef);
        }

        OneIdTokenCleanupQueueDao queueDao = resolveBean(cleanupQueueDao, OneIdTokenCleanupQueueDao.class);
        OneIdNotificationOutboxDao notifDao = resolveBean(outboxDao, OneIdNotificationOutboxDao.class);
        OneIdFederatedDenyLatch latch = resolveBean(denyLatch, OneIdFederatedDenyLatch.class);

        req.setAttribute("oneIdAuditRows", rows);
        req.setAttribute("oneIdAccountNames", names.describe(rows.stream()
                .flatMap(row -> Stream.of(row.getSecurityNo(), row.getActorSecurityNo())).toList()));
        req.setAttribute("oneIdAuditTotal", total);
        req.setAttribute("oneIdAuditPage", page);
        req.setAttribute("oneIdAuditTotalPages",
                (int) Math.min(MAX_PAGE, Math.max(1L, (total + DEFAULT_PAGE_SIZE - 1) / DEFAULT_PAGE_SIZE)));
        req.setAttribute("oneIdPendingRevocations", queueDao.countPendingRevocations(deployBytes));
        req.setAttribute("oneIdExhaustedNotifications", notifDao.countByDeploymentAndStatus(deployBytes, "EXHAUSTED"));
        req.setAttribute("oneIdPendingLatchCount", latch.pendingReconciliationCount());
        return SUCCESS;
    }

    private static String blankToNull(String raw) {
        return (raw == null || raw.isBlank()) ? null : raw.trim();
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
