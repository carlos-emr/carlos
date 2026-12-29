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
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkException;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountNameResolver;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Emergency account recovery and bulk-maintenance action ({@code GET|POST /admin/oneId/recovery})
 * gated strictly by {@code _admin.oneid.recovery w} (§7.2): supports emergency admin unlink with
 * mandatory allowlisted non-PHI operational reason code and "Disable &amp; Reconcile Links", and lets
 * the operator confirm another person's first ONE ID link ({@link OneIdSupervisedLinkService}) and
 * send again the security notices whose automatic delivery was given up.
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdAdminRecoveryController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();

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
    private final transient OneIdSupervisedLinkService supervisedLinkService;
    private final transient OneIdAccountNameResolver nameResolver;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdAdminRecoveryController() {
        this(new OneIdFeatureAvailability(), null, null, null, null, null, null, null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdAdminRecoveryController(
            OneIdFeatureAvailability availability,
            SecurityInfoManager securityInfoManager,
            OneIdProfileRuntimeLoader runtimeLoader,
            OneIdAccountLinkDao accountLinkDao,
            OneIdAccountLinkService accountLinkService,
            OneIdLifecycleInvalidationService lifecycleService,
            OneIdSupervisedLinkService supervisedLinkService,
            OneIdAccountNameResolver nameResolver) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.securityInfoManager = securityInfoManager;
        this.runtimeLoader = runtimeLoader;
        this.accountLinkDao = accountLinkDao;
        this.accountLinkService = accountLinkService;
        this.lifecycleService = lifecycleService;
        this.supervisedLinkService = supervisedLinkService;
        this.nameResolver = nameResolver;
    }

    @RequestMapping(path = "/admin/oneId/recovery", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/admin/oneid/recovery.jsp")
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

        if (isPost && "confirmLink".equals(req.getParameter("operation"))) {
            confirmLink(req, info, actorSecNo, activeConfig(loader));
        } else if (isPost && "retryNotification".equals(req.getParameter("operation"))) {
            retryNotification(req, deploymentId, actorSecNo);
        } else if (isPost) {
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
                    emergencyUnlink(req, info, deploymentId, targetSecNo, normalizedReason);
                }
            }
        }

        OneIdAccountLinkDao linkDao = resolveBean(accountLinkDao, OneIdAccountLinkDao.class);
        List<OneIdAccountLink> links = linkDao.findAllByDeploymentId(OneIdExactBytes.toUtf8Bytes(deploymentId));
        req.setAttribute("oneIdActiveLinks", links);
        req.setAttribute("oneIdAccountNames", resolveBean(nameResolver, OneIdAccountNameResolver.class)
                .describe(links.stream().map(OneIdAccountLink::getSecurityNo).toList()));
        showWaitingLinks(req, loader, actorSecNo);
        showUnsentNotices(req, deploymentId);
        return SUCCESS;
    }

    /** Cuts the ONE ID link of an account; the page says why when that is refused. */
    private void emergencyUnlink(
            HttpServletRequest req, LoggedInInfo info, String deploymentId, Integer targetSecNo, String reasonCode) {
        try {
            // The history already names the event an emergency unlink; the reason is the selected code alone.
            String ref = resolveBean(accountLinkService, OneIdAccountLinkService.class).unlinkAccount(
                    new OneIdAccountLinkService.UnlinkRequest(
                            deploymentId,
                            targetSecNo,
                            info.getLoggedInSecurity() != null ? info.getLoggedInSecurity().getSecurityNo() : null,
                            info.getLoggedInProviderNo(),
                            true,
                            null,
                            reasonCode,
                            null,
                            req.getRemoteAddr()));
            req.setAttribute("oneIdRecoverySuccess", Boolean.TRUE);
            req.setAttribute("oneIdSupportRef", ref);
        } catch (OneIdAccountLinkException refused) {
            req.setAttribute("oneIdRecoveryErrorKey",
                    refused.getReason() == OneIdAccountLinkException.Reason.LINK_NOT_FOUND
                            ? "oneid.admin.recovery.unlink.noLink"
                            : "oneid.admin.recovery.unlink.refused");
        }
    }

    /** Puts a notice that was given up back in the queue; the next delivery run sends it. */
    private void retryNotification(HttpServletRequest req, String deploymentId, Integer actorSecNo) {
        Long outboxId = parsePositiveLong(req.getParameter("outboxId"));
        Optional<Integer> affectedSecNo = resolveBean(null, OneIdNotificationOutboxService.class)
                .requeueExhaustedNotification(deploymentId, outboxId);
        if (affectedSecNo.isEmpty()) {
            req.setAttribute("oneIdRecoveryErrorKey", "oneid.admin.recovery.notices.ended");
            return;
        }
        String ref = resolveBean(null, OneIdSecurityAuditService.class).record(
                deploymentId, "ONEID_NOTICE_REQUEUED", "SUCCESS", "ADMIN_RETRY", affectedSecNo.get(), actorSecNo,
                null, resolveClientIp(req), null, "outboxId=" + outboxId);
        req.setAttribute("oneIdNoticeQueued", Boolean.TRUE);
        req.setAttribute("oneIdSupportRef", ref);
    }

    private void showUnsentNotices(HttpServletRequest req, String deploymentId) {
        try {
            req.setAttribute("oneIdUnsentNotices",
                    resolveBean(null, OneIdNotificationOutboxService.class).findUnsentNotices(deploymentId));
        } catch (RuntimeException unreadable) {
            // The other functions of the page do not depend on the notices.
            logger.warn("ONE ID recovery page could not read the unsent notices: {}",
                    unreadable.getClass().getSimpleName());
            req.setAttribute("oneIdUnsentNoticesUnreadable", Boolean.TRUE);
        }
    }

    private void showWaitingLinks(HttpServletRequest req, OneIdProfileRuntimeLoader loader, Integer actorSecNo) {
        try {
            Optional<OneIdProfileConfig> activeConfig = activeConfig(loader);
            if (activeConfig.isPresent()) {
                req.setAttribute("oneIdWaitingLinks",
                        resolveBean(supervisedLinkService, OneIdSupervisedLinkService.class)
                                .findWaitingLinks(activeConfig.get(), actorSecNo));
            }
        } catch (RuntimeException unreadable) {
            // An emergency unlink has to work while the ONE ID settings or keys are damaged.
            logger.warn("ONE ID recovery page could not read the waiting link requests: {}",
                    unreadable.getClass().getSimpleName());
            req.setAttribute("oneIdWaitingLinksUnreadable", Boolean.TRUE);
        }
    }

    private static Optional<OneIdProfileConfig> activeConfig(OneIdProfileRuntimeLoader loader) {
        return loader.loadActiveProfile().map(OneIdProfileRuntimeLoader.LoadedProfile::config);
    }

    /** Confirms another person's waiting link request; the page shows why when that is refused. */
    private void confirmLink(
            HttpServletRequest req, LoggedInInfo info, Integer actorSecNo, Optional<OneIdProfileConfig> activeConfig) {
        String errorKey;
        if (activeConfig.isEmpty() || actorSecNo == null) {
            errorKey = "oneid.admin.recovery.linkRequest.ended";
        } else if (!"true".equals(req.getParameter("ownOneIdSeen"))) {
            errorKey = "oneid.admin.recovery.linkRequest.tickRequired";
        } else {
            try {
                OneIdSupervisedLinkService.ConfirmationResult result =
                        resolveBean(supervisedLinkService, OneIdSupervisedLinkService.class).confirm(
                                activeConfig.get(),
                                new OneIdSupervisedLinkService.ConfirmationRequest(
                                        parsePositiveLong(req.getParameter("attemptId")),
                                        req.getParameter("checkCode"),
                                        req.getParameter("notificationEmail"),
                                        actorSecNo,
                                        info.getLoggedInProviderNo(),
                                        resolveClientIp(req)));
                errorKey = switch (result.outcome()) {
                    case CONFIRMED -> null;
                    case REQUEST_ENDED -> "oneid.admin.recovery.linkRequest.ended";
                    case OWN_REQUEST -> "oneid.admin.recovery.linkRequest.ownRequest";
                    case WRONG_CHECK_CODE -> "oneid.admin.recovery.linkRequest.wrongCode";
                };
                if (errorKey == null) {
                    req.setAttribute("oneIdLinkRequestConfirmed", Boolean.TRUE);
                    req.setAttribute("oneIdSupportRef", result.supportRef());
                }
            } catch (OneIdAccountLinkException refused) {
                if (refused.getReason() != OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED) {
                    throw refused;
                }
                errorKey = "oneid.admin.recovery.linkRequest.addressRequired";
            }
        }
        if (errorKey != null) {
            req.setAttribute("oneIdRecoveryErrorKey", errorKey);
        }
    }

    private static Long parsePositiveLong(String raw) {
        try {
            long value = raw == null ? 0 : Long.parseLong(raw.trim());
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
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
