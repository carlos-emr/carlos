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

import io.github.carlos_emr.carlos.PMmodule.web.utils.UserRoleUtils;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLocalProofReservation;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

import java.util.Optional;

/**
 * {@code GET|POST /oneId/directChallenge} — Pre-authentication local proof (forced password reset,
 * MFA/TOTP, LAN/WAN PIN, shared-workstation password fallback) and Acceptable Use Agreement
 * verification for Direct ONE ID Login (§6.2).
 *
 * <p>{@code GET}/{@code HEAD} is strictly read-only and rejects any mutation-intent proof parameter
 * with {@code 405 Method Not Allowed}. {@code POST} is CSRF-protected and only activates a primary
 * session through {@link PrimarySessionCompletionService} after all native local proofs pass.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdDirectChallenge2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdProfileRuntimeLoader profileLoader;
    private final transient OneIdDirectLoginService directLoginService;
    private final transient PrimarySessionCompletionService completionService;

    private String localPassword;
    private String newPassword;
    private String confirmNewPassword;
    private String pin;
    private String mfaCode;
    private String auaAccepted;
    private String submitType;
    private boolean mobileOptimized;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdDirectChallenge2Action() {
        this(null, null, null, null);
    }

    OneIdDirectChallenge2Action(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdDirectLoginService directLoginService,
            PrimarySessionCompletionService completionService) {
        this.availability = availability;
        this.profileLoader = profileLoader;
        this.directLoginService = directLoginService;
        this.completionService = completionService;
    }

    @StrutsParameter
    public void setLocalPassword(String localPassword) {
        this.localPassword = localPassword;
    }

    @StrutsParameter
    public void setNewPassword(String newPassword) {
        this.newPassword = newPassword;
    }

    @StrutsParameter
    public void setConfirmNewPassword(String confirmNewPassword) {
        this.confirmNewPassword = confirmNewPassword;
    }

    @StrutsParameter
    public void setPin(String pin) {
        this.pin = pin;
    }

    @StrutsParameter
    public void setMfaCode(String mfaCode) {
        this.mfaCode = mfaCode;
    }

    @StrutsParameter
    public void setAuaAccepted(String auaAccepted) {
        this.auaAccepted = auaAccepted;
    }

    @StrutsParameter
    public void setSubmitType(String submitType) {
        this.submitType = submitType;
    }

    @StrutsParameter
    public void setMobileOptimized(boolean mobileOptimized) {
        this.mobileOptimized = mobileOptimized;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();

        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            if (hasMutationIntentParam(req)) {
                return rejectMethod(resp, "POST");
            }
            return handleGet(req, resp);
        }
        if (!"POST".equalsIgnoreCase(method)) {
            return rejectMethod(resp, "GET, HEAD, POST");
        }
        return handlePost(req, resp);
    }

    private String handleGet(HttpServletRequest req, HttpServletResponse resp) {
        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }
        applySensitiveHeaders(resp);

        OneIdProfileRuntimeLoader loader = resolveBean(profileLoader, OneIdProfileRuntimeLoader.class);
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = loader.loadActiveProfile();
        if (loadedOpt.isEmpty() || !loadedOpt.get().config().isDirectLoginEnabled()) {
            return sendUnavailable(resp, avail);
        }

        OneIdDirectLoginService directSvc = resolveBean(directLoginService, OneIdDirectLoginService.class);
        OneIdDirectLoginService.ChallengeViewState view = directSvc.inspectPendingChallenge(
                req, loadedOpt.get().config(), loadedOpt.get().profile(), resolveClientIp(req));
        if (!view.valid()) {
            return redirectToStatus(req, resp, view.reasonCode(), null);
        }

        req.setAttribute("oneIdChallenge", view);
        return SUCCESS;
    }

    private String handlePost(HttpServletRequest req, HttpServletResponse resp) throws Exception {
        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }
        applySensitiveHeaders(resp);

        OneIdProfileRuntimeLoader loader = resolveBean(profileLoader, OneIdProfileRuntimeLoader.class);
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = loader.loadActiveProfile();
        if (loadedOpt.isEmpty() || !loadedOpt.get().config().isDirectLoginEnabled()) {
            return sendUnavailable(resp, avail);
        }

        OneIdDirectLoginService directSvc = resolveBean(directLoginService, OneIdDirectLoginService.class);
        boolean acceptedAua = "true".equalsIgnoreCase(auaAccepted)
                || "on".equalsIgnoreCase(auaAccepted)
                || "1".equals(auaAccepted);

        // Held until the answer has been counted and committed, and the page for another try is made.
        try (OneIdLocalProofReservation reservation =
                directSvc.reserveLocalProof(req, loadedOpt.get().config(), resolveClientIp(req))) {
            OneIdDirectLoginService.DirectLoginOutcome outcome = directSvc.submitLocalProof(
                    req,
                    resp,
                    loadedOpt.get().config(),
                    loadedOpt.get().profile(),
                    new OneIdDirectLoginService.ChallengeSubmission(
                            localPassword, newPassword, confirmNewPassword, pin, mfaCode,
                            acceptedAua, mobileOptimized, submitType),
                    resolveClientIp(req),
                    reservation);
            return routeDirectOutcome(req, resp, loadedOpt.get(), outcome, directSvc);
        }
    }

    private String routeDirectOutcome(
            HttpServletRequest req,
            HttpServletResponse resp,
            OneIdProfileRuntimeLoader.LoadedProfile loaded,
            OneIdDirectLoginService.DirectLoginOutcome outcome,
            OneIdDirectLoginService directSvc) throws Exception {
        switch (outcome.status()) {
            case RETRYABLE_PROOF_ERROR:
                OneIdDirectLoginService.ChallengeViewState view = directSvc.inspectPendingChallenge(
                        req, loaded.config(), loaded.profile(), resolveClientIp(req));
                req.setAttribute("oneIdChallenge", view);
                req.setAttribute("oneIdChallengeError", outcome.reasonCode());
                return SUCCESS;
            case UAO_PICKER_REQUIRED:
                return redirectSeeOther(resp, OneIdReturnDestination.ONEID_UAO_SELECT.resolvePath(req.getContextPath()));
            case PENDING_FACILITY:
                PrimarySessionCompletionOutcome pendingOut = outcome.sessionOutcome();
                String target = pendingOut != null && pendingOut.getLandingTarget() != null
                        ? pendingOut.getLandingTarget() : "provider";
                String facUrl = req.getContextPath() + "/select_facility?nextPage=" + SafeEncode.forUriComponent(target);
                PrimarySessionCompletionService comp = resolveBean(completionService, PrimarySessionCompletionService.class);
                comp.deliverPostCommitRedirect(resp, facUrl, null);
                return NONE;
            case COMPLETED:
                PrimarySessionCompletionOutcome done = outcome.sessionOutcome();
                if (UserRoleUtils.hasRole(req, "Patient Intake")) {
                    return "patientIntake";
                }
                String where = done != null && done.getLandingTarget() != null ? done.getLandingTarget() : "provider";
                if ("provider".equals(where)) {
                    PrimarySessionCompletionService compSvc =
                            resolveBean(completionService, PrimarySessionCompletionService.class);
                    compSvc.deliverPostCommitRedirect(
                            resp, PrimarySessionCompletionService.buildDefaultProviderSchedulePath(req), null);
                    return NONE;
                }
                return where;
            default:
                return redirectToStatus(req, resp, outcome.reasonCode(), outcome.supportRef());
        }
    }

    private static boolean hasMutationIntentParam(HttpServletRequest req) {
        return req.getParameter("localPassword") != null
                || req.getParameter("newPassword") != null
                || req.getParameter("pin") != null
                || req.getParameter("mfaCode") != null
                || req.getParameter("auaAccepted") != null;
    }
}
