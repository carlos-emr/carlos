/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.PMmodule.web.utils.UserRoleUtils;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdUaoService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdPickerReturn;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * {@code GET|POST /oneId/uaoSelect} — Read-only {@code GET} UAO picker and CSRF-protected
 * {@code POST} UAO binding / mid-session UAO switch endpoint (§6.4).
 *
 * <p>Enforces the OIDC Spec §3.3.1 / Gateway Spec §4.0 mid-session UAO switch rule: whenever UAO
 * is cryptographically carried in broker tokens ({@code BROKER}, {@code FEDERATION_ENTITLEMENT},
 * or {@code gatewayEnabled == true}), switching UAO mid-session launches a fresh OIDC authorization
 * carrying {@code uao=<OID:UPI>} rather than mutating {@code selected_uao_upi} onto an existing
 * bearer token. Authenticated grant operations enforce {@code _oneid.use r} and dual-proof Step-Up
 * verification.</p>
 *
 * <p>A "Connect ONE ID" that had to stop here ends where it asked to end, when the callback kept
 * that destination for this grant ({@link OneIdPickerReturn}); otherwise on the ONE ID account
 * page. Every outcome of a submission discards the kept destination.</p>
 *
 * <p>With the gateway enabled this page is how the organisation is chosen: OntarioMD requires the
 * EMR's own prompt, over the organisations the EMR holds for the user, and does not accept
 * Ontario Health's picker (SSO03.01, SSO03.03). The sign-in that leads here therefore asks ONE ID
 * for identity only, and a choice made here is followed at once by a request for the gateway's
 * token that names it.</p>
 *
 * @since 2026-12-05
 */
public final class OneIdUaoSelect2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdProfileRuntimeLoader profileLoader;
    private final transient OneIdBrowserGrantDao browserGrantDao;
    private final transient OneIdUaoAuthorityDao uaoAuthorityDao;
    private final transient OneIdUaoService uaoService;
    private final transient OneIdDirectLoginService directLoginService;
    private final transient OneIdStepUpService stepUpService;
    private final transient OneIdAuthorizationFlowService authFlowService;
    private final transient PrimarySessionCompletionService completionService;

    private String selectedUaoUpi;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdUaoSelect2Action() {
        this(null, null, null, null, null, null, null, null, null, null);
    }

    OneIdUaoSelect2Action(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdUaoService uaoService,
            OneIdDirectLoginService directLoginService,
            OneIdAuthorizationFlowService authFlowService,
            PrimarySessionCompletionService completionService) {
        this(null, availability, profileLoader, browserGrantDao, uaoAuthorityDao,
                uaoService, directLoginService, null, authFlowService, completionService);
    }

    OneIdUaoSelect2Action(
            SecurityInfoManager securityInfoManager,
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdBrowserGrantDao browserGrantDao,
            OneIdUaoAuthorityDao uaoAuthorityDao,
            OneIdUaoService uaoService,
            OneIdDirectLoginService directLoginService,
            OneIdStepUpService stepUpService,
            OneIdAuthorizationFlowService authFlowService,
            PrimarySessionCompletionService completionService) {
        this.securityInfoManager = securityInfoManager;
        this.availability = availability;
        this.profileLoader = profileLoader;
        this.browserGrantDao = browserGrantDao;
        this.uaoAuthorityDao = uaoAuthorityDao;
        this.uaoService = uaoService;
        this.directLoginService = directLoginService;
        this.stepUpService = stepUpService;
        this.authFlowService = authFlowService;
        this.completionService = completionService;
    }

    @StrutsParameter
    public void setSelectedUaoUpi(String selectedUaoUpi) {
        this.selectedUaoUpi = selectedUaoUpi;
    }

    @Override
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();

        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            if (req.getParameter("selectedUaoUpi") != null) {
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
        if (loadedOpt.isEmpty()) {
            return sendUnavailable(resp, avail);
        }

        Optional<GrantBinding> bindingOpt = resolveTargetGrant(req, loadedOpt.get().config(), loadedOpt.get().profile());
        if (bindingOpt.isEmpty()) {
            return redirectToStatus(req, resp, "NO_ACTIVE_ONEID_GRANT", null);
        }
        GrantBinding binding = bindingOpt.get();
        if (!binding.pendingDirectLogin()) {
            SecurityInfoManager secMgr = resolveBean(securityInfoManager, SecurityInfoManager.class);
            requirePrivilege(secMgr, req, OneIdPrivileges.USE, "r");
        }
        OneIdBrowserGrant grant = binding.grant();
        List<OneIdUaoService.UaoOption> options = loadEligibleOptions(loadedOpt.get().profile(), grant);
        if (options.isEmpty()) {
            return redirectToStatus(req, resp, "NO_ACTIVE_UAO", null);
        }

        OneIdUaoService uaoSvc = resolveBean(uaoService, OneIdUaoService.class);
        boolean midSession = PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus());
        req.setAttribute("oneIdUaoOptions", options);
        req.setAttribute("oneIdCurrentUaoUpi", grant.getSelectedUaoUpi());
        // Only a signed-in user can have another CARLOS window to tell about the change.
        req.setAttribute("oneIdAnnounceSwitch", !binding.pendingDirectLogin());
        req.setAttribute("oneIdRequiresReauthSwitch",
                midSession && uaoSvc.requiresReauthForMidSessionUaoSwitch(
                        loadedOpt.get().profile(), loadedOpt.get().config()));
        return SUCCESS;
    }

    private String handlePost(HttpServletRequest req, HttpServletResponse resp) throws Exception {
        try {
            return submitSelection(req, resp);
        } finally {
            // A destination kept for this picker is used at most once. Whatever this submission
            // came to (the redirect, an error, a fresh sign-in for a switch, an exception), it
            // must not be left behind to redirect a later, unrelated use of the picker.
            OneIdPickerReturn.discard(req.getSession(false));
        }
    }

    private String submitSelection(HttpServletRequest req, HttpServletResponse resp) throws Exception {
        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }
        applySensitiveHeaders(resp);

        OneIdProfileRuntimeLoader loader = resolveBean(profileLoader, OneIdProfileRuntimeLoader.class);
        Optional<OneIdProfileRuntimeLoader.LoadedProfile> loadedOpt = loader.loadActiveProfile();
        if (loadedOpt.isEmpty()) {
            return sendUnavailable(resp, avail);
        }
        OneIdProfileConfig config = loadedOpt.get().config();
        OneIdRegistrationProfile profile = loadedOpt.get().profile();

        Optional<GrantBinding> bindingOpt = resolveTargetGrant(req, config, profile);
        if (bindingOpt.isEmpty()) {
            return redirectToStatus(req, resp, "NO_ACTIVE_ONEID_GRANT", null);
        }
        GrantBinding binding = bindingOpt.get();
        if (!binding.pendingDirectLogin()) {
            // Re-enforce _oneid.use r for every authenticated grant operation (mid-session or Step-Up).
            SecurityInfoManager secMgr = resolveBean(securityInfoManager, SecurityInfoManager.class);
            requirePrivilege(secMgr, req, OneIdPrivileges.USE, "r");
        }
        OneIdBrowserGrant grant = binding.grant();
        boolean midSession = PrimarySessionCompletionService.GRANT_STATUS_ACTIVE.equals(grant.getStatus());

        OneIdUaoService uaoSvc = resolveBean(uaoService, OneIdUaoService.class);
        if (midSession && uaoSvc.requiresReauthForMidSessionUaoSwitch(profile, config)) {
            // A switch names the organisation switched to. Without one there is nothing to ask
            // ONE ID for, and the launch would treat the request as a connect.
            if (selectedUaoUpi == null || selectedUaoUpi.isBlank()) {
                return redirectToStatus(req, resp, "UAO_NOT_AUTHORIZED", null);
            }
            // OIDC Spec §3.3.1 / Gateway Spec §4.0: MUST launch fresh OIDC authorization with uao=<OID:UPI>.
            OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
            OneIdAuthorizationFlowService.LaunchOutcome launch = flow.launchAuthorization(
                    req,
                    resp,
                    OneIdAuthorizationFlowService.FLOW_UAO_SWITCH,
                    grant.getSecurityNo(),
                    grant.getExpectedProviderNo(),
                    OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT,
                    selectedUaoUpi,
                    resolveClientIp(req));
            if (!launch.launched()) {
                return redirectToStatus(req, resp, launch.reasonCode(), launch.supportRef());
            }
            return redirectSeeOther(resp, launch.authorizeRedirectUrl());
        }

        try {
            uaoSvc.bindSelectedUao(
                    grant, profile, config, selectedUaoUpi, grant.getExpectedProviderNo(),
                    midSession, resolveClientIp(req));
        } catch (IllegalArgumentException | IllegalStateException invalidSelection) {
            return redirectToStatus(req, resp, "UAO_NOT_AUTHORIZED", null);
        }

        // If this was a pending Direct ONE ID Login awaiting UAO selection, now complete primary session!
        if (binding.pendingDirectLogin()) {
            OneIdDirectLoginService directSvc = resolveBean(directLoginService, OneIdDirectLoginService.class);
            OneIdDirectLoginService.DirectLoginOutcome outcome = directSvc.completeAfterUaoSelection(
                    req, resp, config, false, null, resolveClientIp(req));
            if (outcome.status() == OneIdDirectLoginService.OutcomeStatus.PENDING_FACILITY) {
                PrimarySessionCompletionOutcome pendingOut = outcome.sessionOutcome();
                String target = pendingOut != null && pendingOut.getLandingTarget() != null
                        ? pendingOut.getLandingTarget() : "provider";
                String facUrl = req.getContextPath() + "/select_facility?nextPage=" + SafeEncode.forUriComponent(target);
                PrimarySessionCompletionService comp =
                        resolveBean(completionService, PrimarySessionCompletionService.class);
                comp.deliverPostCommitRedirect(resp, facUrl, null);
                return NONE;
            }
            if (outcome.status() == OneIdDirectLoginService.OutcomeStatus.COMPLETED) {
                if (UserRoleUtils.hasRole(req, "Patient Intake")) {
                    return "patientIntake";
                }
                PrimarySessionCompletionOutcome done = outcome.sessionOutcome();
                String where = done != null && done.getLandingTarget() != null ? done.getLandingTarget() : "provider";
                if ("provider".equals(where)) {
                    PrimarySessionCompletionService comp =
                            resolveBean(completionService, PrimarySessionCompletionService.class);
                    comp.deliverPostCommitRedirect(
                            resp, PrimarySessionCompletionService.buildDefaultProviderSchedulePath(req), null);
                    return NONE;
                }
                return where;
            }
            return redirectToStatus(req, resp, outcome.reasonCode(), outcome.supportRef());
        }

        // Step-up pending UAO grant now transitions atomically PENDING_UAO -> ACTIVE.
        boolean settledByThisPicker = false;
        if (OneIdStepUpService.GRANT_STATUS_PENDING_UAO.equals(grant.getStatus())) {
            settledByThisPicker = true;
            OneIdBrowserGrantDao dao = resolveBean(browserGrantDao, OneIdBrowserGrantDao.class);
            Instant now = Instant.now();
            if (grant.getId() != null) {
                int updated = dao.transitionStatusConditionally(
                        grant.getId(),
                        OneIdStepUpService.GRANT_STATUS_PENDING_UAO,
                        PrimarySessionCompletionService.GRANT_STATUS_ACTIVE,
                        now);
                if (updated != 1) {
                    return redirectToStatus(req, resp, "CONCURRENT_GRANT_TRANSITION", null);
                }
                grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
                grant.setUpdatedAt(now);
            } else {
                grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
                grant.setUpdatedAt(now);
                dao.merge(grant);
            }
        }
        // Back to where the reconnect started, when the callback kept that for this grant;
        // otherwise the ONE ID account page, as before.
        OneIdReturnDestination destination = OneIdPickerReturn.resolve(
                req.getSession(false), grant.getGrantHandleSha256(), Instant.now());
        if (settledByThisPicker && config.isGatewayEnabled()) {
            // With the gateway on, the sign-in that led here asked for identity only, so that
            // this picker and not ONE ID's would make the choice (OntarioMD SSO03.01, SSO03.03).
            // Now ask ONE ID for the gateway's token, naming the organisation just chosen; the
            // user is already signed in there, and the request ends where the connect asked to.
            OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
            OneIdAuthorizationFlowService.LaunchOutcome launch = flow.launchGatewayTokenRequest(
                    req,
                    resp,
                    grant.getSecurityNo(),
                    grant.getExpectedProviderNo(),
                    destination,
                    grant.getSelectedUaoUpi(),
                    resolveClientIp(req));
            if (!launch.launched()) {
                // The grant keeps the organisation; a later connect names it.
                return redirectToStatus(req, resp, launch.reasonCode(), launch.supportRef());
            }
            return redirectSeeOther(resp, launch.authorizeRedirectUrl());
        }
        return redirectSeeOther(resp, destination.resolvePath(req.getContextPath()));
    }

    private List<OneIdUaoService.UaoOption> loadEligibleOptions(
            OneIdRegistrationProfile profile, OneIdBrowserGrant grant) {
        if (profile.getAuthorityMode() == OneIdAuthorityMode.FEDERATION_ENTITLEMENT) {
            return resolveBean(uaoService, OneIdUaoService.class).decryptGrantEntitlements(grant);
        }
        List<OneIdUaoAuthority> rows =
                resolveBean(uaoAuthorityDao, OneIdUaoAuthorityDao.class)
                        .findActiveByProviderNo(grant.getExpectedProviderNo());
        return rows == null ? List.of() : rows.stream()
                .map(r -> new OneIdUaoService.UaoOption(
                        r.getUaoUpiAsString(), r.getFriendlyName(), "LOCAL", r.isDefaultAuthority()))
                .toList();
    }

    private Optional<GrantBinding> resolveTargetGrant(
            HttpServletRequest req, OneIdProfileConfig config, OneIdRegistrationProfile profile) {
        HttpSession session = req.getSession(false);
        if (session == null) {
            return Optional.empty();
        }
        OneIdBrowserGrantDao dao = resolveBean(browserGrantDao, OneIdBrowserGrantDao.class);
        Object pendingDirect = session.getAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE);
        if (pendingDirect instanceof String h && !h.isBlank()) {
            String sha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(h));
            return dao.findByGrantHandleSha256(sha).map(g -> new GrantBinding(g, true));
        }
        // For already-ACTIVE authenticated grants, verify dual-proof session + assurance cookie + link/epoch.
        OneIdStepUpService stepUpSvc = resolveBean(stepUpService, OneIdStepUpService.class);
        if (stepUpSvc != null) {
            Optional<OneIdStepUpService.VerifiedStepUpGrant> verified =
                    stepUpSvc.verifyDualProofGrant(req, config, profile, false);
            if (verified.isPresent()) {
                return Optional.of(new GrantBinding(verified.get().grant(), false));
            }
        }
        // Support initial PENDING_UAO Step-Up completion (before status becomes ACTIVE).
        Object stepUp = session.getAttribute(OneIdStepUpService.SESSION_STEPUP_GRANT_HANDLE);
        if (stepUp instanceof String h && !h.isBlank()) {
            String sha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(h));
            return dao.findByGrantHandleSha256(sha)
                    .filter(g -> OneIdStepUpService.GRANT_STATUS_PENDING_UAO.equals(g.getStatus())
                            || stepUpSvc == null)
                    .map(g -> new GrantBinding(g, false));
        }
        if (stepUpSvc == null) {
            Object primary = session.getAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);
            if (primary instanceof String h && !h.isBlank()) {
                String sha = OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(h));
                return dao.findByGrantHandleSha256(sha).map(g -> new GrantBinding(g, false));
            }
        }
        return Optional.empty();
    }

    private record GrantBinding(OneIdBrowserGrant grant, boolean pendingDirectLogin) {
    }
}
