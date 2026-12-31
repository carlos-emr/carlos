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

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkException;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The page for accounts that cannot use ONE ID as usual: an administrator confirms another person's first link,
 * removes a link, ends all links after a restored database, or has a security notice sent that was given up.
 * Every change shows the page again with its outcome.
 *
 * <p>Removing one link and ending all of them need the reason first. It is one of a few codes, never a text, because
 * it is stored in the history and in the audit.</p>
 *
 * @since 2026-12-05
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OneIdAdminRecoveryController {

    private static final Set<String> REASON_CODES = Set.of(
            "CREDENTIAL_LOST", "ACCOUNT_COMPROMISE", "STAFF_DEPARTURE", "POST_CDS_RECONCILE", "ADMIN_RECOVERY");
    private static final String REASON_REQUIRED = "A valid operational recovery reason code must be selected.";
    private static final String ERROR = "oneIdRecoveryError";
    private static final String ERROR_KEY = "oneIdRecoveryErrorKey";
    private static final String SUCCESS = "oneIdRecoverySuccess";
    private static final String SUPPORT_REF = "oneIdSupportRef";

    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdAccountLinkService> linkService;
    private final ObjectProvider<OneIdLifecycleInvalidationService> lifecycleService;
    private final ObjectProvider<OneIdSupervisedLinkService> supervisedLinks;
    private final ObjectProvider<OneIdNotificationOutboxService> notices;
    private final ObjectProvider<OneIdSecurityAuditService> audit;
    private final ObjectProvider<OneIdRecoveryPageLoader> page;

    public OneIdAdminRecoveryController(
            ObjectProvider<OneIdProfileRuntimeLoader> profiles,
            ObjectProvider<OneIdAccountLinkService> linkService,
            ObjectProvider<OneIdLifecycleInvalidationService> lifecycleService,
            ObjectProvider<OneIdSupervisedLinkService> supervisedLinks,
            ObjectProvider<OneIdNotificationOutboxService> notices,
            ObjectProvider<OneIdSecurityAuditService> audit,
            ObjectProvider<OneIdRecoveryPageLoader> page) {
        this.profiles = profiles;
        this.linkService = linkService;
        this.lifecycleService = lifecycleService;
        this.supervisedLinks = supervisedLinks;
        this.notices = notices;
        this.audit = audit;
        this.page = page;
    }

    @GetMapping(value = "/admin/oneId/recovery", params = "!operation")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_RECOVERY, level = SecurityInfoManager.WRITE)
    public String show(LoggedInInfo user, Model model, HttpServletResponse response) {
        return page(user, model, response);
    }

    /** Confirms another person's first link; the page says why when that is refused. */
    @PostMapping("/admin/oneId/recoveryConfirmLink")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_RECOVERY, level = SecurityInfoManager.WRITE)
    public String confirmLink(@ModelAttribute OneIdSupervisedLinkForm form, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        String errorKey = confirm(form, user, model, request.getRemoteAddr());
        if (errorKey != null) {
            model.addAttribute(ERROR_KEY, errorKey);
        }
        return page(user, model, response);
    }

    /** Puts a notice that was given up back in the queue; the next delivery run sends it. */
    @PostMapping("/admin/oneId/recoveryRetryNotification")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_RECOVERY, level = SecurityInfoManager.WRITE)
    public String retryNotification(@RequestParam(required = false) Long outboxId, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        String deploymentId = deploymentId();
        Optional<Integer> account = notices.getObject().requeueExhaustedNotification(deploymentId, outboxId);
        if (account.isEmpty()) {
            model.addAttribute(ERROR_KEY, "oneid.admin.recovery.notices.ended");
        } else {
            String ref = audit.getObject().record(deploymentId, "ONEID_NOTICE_REQUEUED", "SUCCESS", "ADMIN_RETRY",
                    account.get(), securityNo(user), null, request.getRemoteAddr(), null, "outboxId=" + outboxId);
            model.addAttribute("oneIdNoticeQueued", Boolean.TRUE);
            model.addAttribute(SUPPORT_REF, ref);
        }
        return page(user, model, response);
    }

    /** Switches ONE ID off and ends every link, for example after a database was restored. */
    @PostMapping("/admin/oneId/recoveryDisableAndReconcile")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_RECOVERY, level = SecurityInfoManager.WRITE)
    public String disableAndReconcile(@RequestParam(required = false) String reason, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        String reasonCode = reasonCode(reason);
        if (reasonCode == null) {
            model.addAttribute(ERROR, REASON_REQUIRED);
        } else {
            OneIdLifecycleInvalidationService.ReconciliationSummary summary = lifecycleService.getObject()
                    .disableAndReconcileLinks(securityNo(user), reasonCode, request.getRemoteAddr());
            model.addAttribute(SUCCESS, Boolean.TRUE);
            model.addAttribute("oneIdReconcileSummary", summary);
            model.addAttribute(SUPPORT_REF, summary.supportRef());
        }
        return page(user, model, response);
    }

    /** Removes the link of one account; the page says why when that is refused. */
    @PostMapping("/admin/oneId/recoveryEmergencyUnlink")
    @RequiresPrivilege(value = OneIdPrivileges.ADMIN_RECOVERY, level = SecurityInfoManager.WRITE)
    public String emergencyUnlink(@RequestParam(required = false) Integer targetSecurityNo,
            @RequestParam(required = false) String reason, LoggedInInfo user, Model model,
            HttpServletRequest request, HttpServletResponse response) {
        String reasonCode = reasonCode(reason);
        if (reasonCode == null) {
            model.addAttribute(ERROR, REASON_REQUIRED);
        } else if (targetSecurityNo == null || targetSecurityNo <= 0) {
            model.addAttribute(ERROR, "Valid target security_no is required.");
        } else {
            unlink(targetSecurityNo, reasonCode, user, model, request.getRemoteAddr());
        }
        return page(user, model, response);
    }

    private static String reasonCode(String reason) {
        String code = reason == null ? "" : reason.trim().toUpperCase(Locale.ROOT);
        return REASON_CODES.contains(code) ? code : null;
    }

    private void unlink(Integer account, String reasonCode, LoggedInInfo user, Model model, String clientIp) {
        try {
            // The history already names the event an emergency unlink; the reason is the selected code alone.
            String ref = linkService.getObject().unlinkAccount(new OneIdAccountLinkService.UnlinkRequest(
                    deploymentId(), account, securityNo(user), user.getLoggedInProviderNo(), true, null, reasonCode,
                    null, clientIp));
            model.addAttribute(SUCCESS, Boolean.TRUE);
            model.addAttribute(SUPPORT_REF, ref);
        } catch (OneIdAccountLinkException refused) {
            model.addAttribute(ERROR_KEY,
                    refused.getReason() == OneIdAccountLinkException.Reason.LINK_NOT_FOUND
                            ? "oneid.admin.recovery.unlink.noLink"
                            : "oneid.admin.recovery.unlink.refused");
        }
    }

    /** @return the key of the text that says why nothing was confirmed; {@code null} after a confirmation */
    private String confirm(OneIdSupervisedLinkForm form, LoggedInInfo user, Model model, String clientIp) {
        Optional<OneIdProfileConfig> settings = activeSettings();
        Integer administrator = securityNo(user);
        if (settings.isEmpty() || administrator == null) {
            return "oneid.admin.recovery.linkRequest.ended";
        }
        if (!form.ownOneIdSeen()) {
            return "oneid.admin.recovery.linkRequest.tickRequired";
        }
        OneIdSupervisedLinkService.ConfirmationResult result;
        try {
            result = supervisedLinks.getObject().confirm(settings.get(),
                    new OneIdSupervisedLinkService.ConfirmationRequest(form.attemptId(), form.checkCode(),
                            form.notificationEmail(), administrator, user.getLoggedInProviderNo(), clientIp));
        } catch (OneIdAccountLinkException refused) {
            if (refused.getReason() != OneIdAccountLinkException.Reason.VERIFIED_CONTACT_REQUIRED) {
                throw refused;
            }
            return "oneid.admin.recovery.linkRequest.addressRequired";
        }
        return switch (result.outcome()) {
            case CONFIRMED -> {
                model.addAttribute("oneIdLinkRequestConfirmed", Boolean.TRUE);
                model.addAttribute(SUPPORT_REF, result.supportRef());
                yield null;
            }
            case REQUEST_ENDED -> "oneid.admin.recovery.linkRequest.ended";
            case OWN_REQUEST -> "oneid.admin.recovery.linkRequest.ownRequest";
            case WRONG_CHECK_CODE -> "oneid.admin.recovery.linkRequest.wrongCode";
        };
    }

    private String page(LoggedInInfo user, Model model, HttpServletResponse response) {
        OneIdControllerSupport.applySensitiveHeaders(response);
        model.addAllAttributes(page.getObject().load(deploymentId(), this::activeSettings, securityNo(user)));
        return "admin/oneid/recovery";
    }

    private Optional<OneIdProfileConfig> activeSettings() {
        return profiles.getObject().loadActiveProfile().map(OneIdProfileRuntimeLoader.LoadedProfile::config);
    }

    private String deploymentId() {
        return profiles.getObject().getTrustRoots().getDeploymentId();
    }

    private static Integer securityNo(LoggedInInfo user) {
        return user.getLoggedInSecurity() == null ? null : user.getLoggedInSecurity().getSecurityNo();
    }
}
