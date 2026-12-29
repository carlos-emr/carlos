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

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLocalProofReservation;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.login.NativeLocalAuthBridge;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.time.Clock;
import java.time.Instant;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST /oneId/linkStart} — Starts first-time Ontario ONE ID account linking from a fully
 * authenticated local CARLOS session after fresh local credential re-authentication (password +
 * MFA/PIN if enabled), stamping the session's re-authentication timestamp for the 5-minute
 * {@code /oneId/linkConfirm} confirmation window (§6.1).
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdLinkStartController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    /** Session attribute holding the UTC instant when local re-authentication succeeded. */
    public static final String SESSION_LOCAL_REAUTH_AT = "oneIdLocalReauthAt";

    private final SecurityInfoManager securityInfoManager;
    private final SecurityManager securityManager;
    private final io.github.carlos_emr.carlos.commn.dao.SecurityDao securityDao;
    private final MfaManager mfaManager;
    private final OneIdFeatureAvailability availability;
    private final ObjectProvider<OneIdAuthorizationFlowService> authFlowService;
    private final ObjectProvider<OneIdRateLimiter> rateLimiter;
    private final Clock clock;
    private final ObjectProvider<OneIdProfileRuntimeLoader> profileLoader;
    private final ObjectProvider<OneIdSecurityAuditService> auditService;

    @FormField
    private String localPassword;
    @FormField
    private String pin;
    @FormField
    private String mfaCode;

    OneIdLinkStartController(
            SecurityInfoManager securityInfoManager,
            SecurityManager securityManager,
            io.github.carlos_emr.carlos.commn.dao.SecurityDao securityDao,
            MfaManager mfaManager,
            OneIdFeatureAvailability availability,
            ObjectProvider<OneIdAuthorizationFlowService> authFlowService,
            ObjectProvider<OneIdRateLimiter> rateLimiter,
            Clock clock,
            ObjectProvider<OneIdProfileRuntimeLoader> profileLoader,
            ObjectProvider<OneIdSecurityAuditService> auditService) {
        this.securityInfoManager = securityInfoManager;
        this.securityManager = securityManager;
        this.securityDao = securityDao;
        this.mfaManager = mfaManager;
        this.availability = availability;
        this.authFlowService = authFlowService;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
        this.profileLoader = profileLoader;
        this.auditService = auditService;
    }

    public void setLocalPassword(String localPassword) {
        this.localPassword = localPassword;
    }

    public void setPin(String pin) {
        this.pin = pin;
    }

    public void setMfaCode(String mfaCode) {
        this.mfaCode = mfaCode;
    }

    @RequestMapping(path = "/oneId/linkStart", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        if (!"POST".equalsIgnoreCase(req.getMethod())) {
            return rejectMethod(resp, "POST");
        }

        LoggedInInfo loggedInInfo = requirePrivilege(securityInfoManager, req, OneIdPrivileges.USE, "w");

        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        HttpSession session = req.getSession(false);
        Security sessionSecurity = loggedInInfo.getLoggedInSecurity();
        if (session == null
                || sessionSecurity == null
                || sessionSecurity.getSecurityNo() == null) {
            return redirectToStatus(req, resp, "SESSION_NOT_READY", null);
        }

        Security security = securityDao.find(sessionSecurity.getSecurityNo());
        if (security == null || !io.github.carlos_emr.carlos.security.AccountLivenessResolver.isSecurityLive(security)) {
            return redirectToStatus(req, resp, "SESSION_NOT_READY", null);
        }

        // Enforce native + ONE ID lockout tracking on repeated link-start credential guesses.
        OneIdRateLimiter limiter = rateLimiter.getObject();
        String remoteIp = resolveClientIp(req);
        Instant now = clock.instant();

        String refusal;
        try (OneIdLocalProofReservation reservation =
                OneIdLocalProofReservation.reserve(limiter, security, remoteIp)) {
            refusal = reservation.refusalCode() != null
                    ? reservation.refusalCode()
                    : checkLocalProof(securityDao, securityManager, mfaManager, limiter, security, remoteIp, now, reservation);
        }
        if (refusal != null) {
            return refuseProof(req, resp, security, remoteIp, refusal);
        }

        session.setAttribute(SESSION_LOCAL_REAUTH_AT, now);

        OneIdAuthorizationFlowService flow = authFlowService.getIfAvailable();
        if (flow == null) {
            return sendUnavailable(resp, availability);
        }

        OneIdAuthorizationFlowService.LaunchOutcome outcome = flow.launchAuthorization(
                req,
                resp,
                OneIdAuthorizationFlowService.FLOW_LINK,
                security.getSecurityNo(),
                loggedInInfo.getLoggedInProviderNo(),
                OneIdReturnDestination.ONEID_LINK_CONFIRM,
                null,
                remoteIp);

        if (!outcome.launched()) {
            if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())
                    || "IDENTITY_FLOWS_DISABLED".equals(outcome.reasonCode())) {
                return sendUnavailable(resp, availability);
            }
            return redirectToStatus(req, resp, outcome.reasonCode(), outcome.supportRef());
        }
        return redirectExternalNavigation(resp, outcome.authorizeRedirectUrl());
    }

    /** Checks the password, the PIN and the authenticator code; the refusal code, or {@code null} when all are right. */
    private String checkLocalProof(
            io.github.carlos_emr.carlos.commn.dao.SecurityDao secDao,
            SecurityManager pwdMgr,
            MfaManager mfa,
            OneIdRateLimiter limiter,
            Security security,
            String remoteIp,
            Instant now,
            OneIdLocalProofReservation reservation) {
        if (!NativeLocalAuthBridge.verifyLocalPassword(pwdMgr, security, localPassword)) {
            return recordReauthFailure(limiter, security, remoteIp, reservation);
        }
        if (NativeLocalAuthBridge.requiresPin(security, remoteIp)
                && !NativeLocalAuthBridge.verifyLocalPin(pwdMgr, security, pin)) {
            return recordReauthFailure(limiter, security, remoteIp, reservation);
        }
        if (mfa != null && MfaManager.isOscarMfaEnabled() && Boolean.TRUE.equals(security.isUsingMfa())) {
            String secret;
            try {
                secret = mfa.getMfaSecret(security);
            } catch (Exception e) {
                // Stored with an encryption key this server no longer has, or damaged: no code can
                // be checked, and only an administrator's MFA reset helps.
                MiscUtils.getLogger().warn("ONE ID link start: the stored MFA secret could not be read: {}",
                        e.getClass().getSimpleName());
                return OneIdDirectLoginService.MFA_SECRET_UNREADABLE;
            }
            io.github.carlos_emr.carlos.commn.dao.SecurityDao.MfaAttempt attempt =
                    NativeLocalAuthBridge.verifyTotpWithReplayGuard(secDao, security, secret, mfaCode, now);
            if (attempt == io.github.carlos_emr.carlos.commn.dao.SecurityDao.MfaAttempt.BLOCKED) {
                recordReauthFailure(limiter, security, remoteIp, reservation);
                return OneIdLocalProofReservation.LOCKED_OUT;
            }
            if (attempt != io.github.carlos_emr.carlos.commn.dao.SecurityDao.MfaAttempt.ACCEPTED) {
                return recordReauthFailure(limiter, security, remoteIp, reservation);
            }
        }
        if (limiter != null) {
            limiter.clearLocalProofFailures(security.getSecurityNo());
        }
        return null;
    }

    private static String recordReauthFailure(
            OneIdRateLimiter limiter,
            Security security,
            String remoteIp,
            OneIdLocalProofReservation reservation) {
        reservation.recordFailedAttempt();
        int failures = limiter != null ? limiter.recordLocalProofFailure(security.getSecurityNo()) : 0;
        boolean locked = failures >= OneIdRateLimiter.MAX_LOCAL_PROOF_FAILURES
                || NativeLocalAuthBridge.isIpOrAccountBlocked(remoteIp, security.getUserName());
        return locked ? OneIdLocalProofReservation.LOCKED_OUT : "REAUTH_REQUIRED";
    }

    /** Records a refused local proof in the ONE ID audit and tells the user, with the reference of the row. */
    private String refuseProof(
            HttpServletRequest req,
            HttpServletResponse resp,
            Security security,
            String remoteIp,
            String reasonCode) {
        String deploymentId = profileLoader.getObject().getTrustRoots().getDeploymentId();
        String supportRef = auditService.getObject().record(
                deploymentId, "ONEID_LINK_PROOF_FAILED", "DENIED", reasonCode,
                security.getSecurityNo(), security.getSecurityNo(), null, remoteIp, null,
                "local proof before linking ONE ID was refused");
        return redirectToStatus(req, resp, reasonCode, supportRef);
    }
}
