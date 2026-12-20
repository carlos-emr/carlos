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
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Locale;
import java.util.Set;

/**
 * Emergency account recovery and bulk-maintenance action ({@code GET|POST /admin/oneId/recovery})
 * gated strictly by {@code _admin.oneid.recovery w} (§7.2): supports emergency admin unlink with
 * mandatory allowlisted non-PHI operational reason code and "Disable &amp; Reconcile Links".
 *
 * @since 2026-12-05
 */
public class OneIdAdminRecovery2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    /** Allowlisted non-PHI operational reason codes for emergency recovery and bulk reconciliation. */
    public static final Set<String> ALLOWED_RECOVERY_REASON_CODES = Set.of(
            "CREDENTIAL_LOST",
            "ACCOUNT_COMPROMISE",
            "STAFF_DEPARTURE",
            "POST_CDS_RECONCILE",
            "ADMIN_RECOVERY");

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdProfileRuntimeLoader runtimeLoader;
    private final transient OneIdAccountLinkDao accountLinkDao;
    private final transient OneIdAccountLinkService accountLinkService;
    private final transient OneIdLifecycleInvalidationService lifecycleService;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminRecovery2Action() {
        this(new OneIdFeatureAvailability(), null, null, null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminRecovery2Action(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdAccountLinkDao accountLinkDao,
            OneIdAccountLinkService accountLinkService,
            OneIdLifecycleInvalidationService lifecycleService) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.accountLinkDao = accountLinkDao;
        this.accountLinkService = accountLinkService;
        this.lifecycleService = lifecycleService;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        SecurityInfoManager sim = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo info = requirePrivilege(sim, req, OneIdPrivileges.ADMIN_RECOVERY, "w");

        applySensitiveHeaders(resp);

        String method = req.getMethod();
        boolean isGet = "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
        boolean isPost = "POST".equalsIgnoreCase(method);
        if (!isGet && !isPost) {
            resp.setHeader("Allow", "GET, HEAD, POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (isGet && (req.getParameter("operation") != null || req.getParameter("targetSecurityNo") != null)) {
            resp.setHeader("Allow", "POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdProfileRuntimeLoader loader = resolveBean(runtimeLoader, OneIdProfileRuntimeLoader.class);
        String deploymentId = loader.getTrustRoots().getDeploymentId();
        Integer actorSecNo = info.getLoggedInSecurity() != null ? info.getLoggedInSecurity().getSecurityNo() : null;

        if (isPost) {
            String op = req.getParameter("operation");
            String rawReason = req.getParameter("reason");
            String normalizedReason = rawReason == null ? null : rawReason.trim().toUpperCase(Locale.ROOT);
            if (normalizedReason == null || !ALLOWED_RECOVERY_REASON_CODES.contains(normalizedReason)) {
                req.setAttribute("oneIdRecoveryError", "A valid operational recovery reason code must be selected.");
            } else if ("disableAndReconcile".equals(op)) {
                OneIdLifecycleInvalidationService lifeSvc =
                        resolveBean(lifecycleService, OneIdLifecycleInvalidationService.class);
                OneIdLifecycleInvalidationService.ReconciliationSummary summary =
                        lifeSvc.disableAndReconcileLinks(actorSecNo, normalizedReason, req.getRemoteAddr());
                req.setAttribute("oneIdRecoverySuccess", Boolean.TRUE);
                req.setAttribute("oneIdReconcileSummary", summary);
                req.setAttribute("oneIdSupportRef", summary.supportRef());
            } else if ("emergencyUnlink".equals(op)) {
                Integer targetSecNo = parsePositiveInt(req.getParameter("targetSecurityNo"));
                if (targetSecNo == null) {
                    req.setAttribute("oneIdRecoveryError", "Valid target security_no is required.");
                } else {
                    OneIdAccountLinkService linkSvc = resolveBean(accountLinkService, OneIdAccountLinkService.class);
                    String ref = linkSvc.unlinkAccount(new OneIdAccountLinkService.UnlinkRequest(
                            deploymentId,
                            targetSecNo,
                            actorSecNo,
                            info.getLoggedInProviderNo(),
                            true,
                            null,
                            "ADMIN_EMERGENCY_UNLINK:" + normalizedReason,
                            null,
                            req.getRemoteAddr()));
                    req.setAttribute("oneIdRecoverySuccess", Boolean.TRUE);
                    req.setAttribute("oneIdSupportRef", ref);
                }
            }
        }

        OneIdAccountLinkDao linkDao = resolveBean(accountLinkDao, OneIdAccountLinkDao.class);
        req.setAttribute("oneIdActiveLinks",
                linkDao.findAllByDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId)));
        return SUCCESS;
    }

    private static Integer parsePositiveInt(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            int val = Integer.parseInt(raw.trim());
            return val > 0 ? val : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
