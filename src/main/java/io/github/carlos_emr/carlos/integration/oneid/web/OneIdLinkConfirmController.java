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
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkException;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.util.Date;
import java.util.Optional;
import java.util.Set;

/**
 * {@code GET|POST /oneId/linkConfirm} — Renders the explicit Confirm / Cancel view for a staged
 * Ontario ONE ID account link and commits or cancels the binding on {@code POST} using OWASP
 * CSRFGuard + {@link FormSubmissionGuard} + {@link OneIdAccountLinkService} (§6.1). While the link
 * still needs another person's confirmation (see {@code OneIdSupervisedLinkService}), the view says
 * so instead of offering Confirm. A refused link is recorded in the ONE ID security audit, and the
 * status page shows the reference of that record.
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdLinkConfirmController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;
    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdProfileRuntimeLoader profileLoader;
    private final transient OneIdAuthorizationFlowService authFlowService;
    private final transient OneIdAccountLinkService accountLinkService;
    private final transient OneIdSecurityAuditService auditService;

    @FormField
    private String decision;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdLinkConfirmController() {
        this(null, null, null, null, null, null);
    }

    OneIdLinkConfirmController(
            SecurityInfoManager securityInfoManager,
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdAuthorizationFlowService authFlowService,
            OneIdAccountLinkService accountLinkService,
            OneIdSecurityAuditService auditService) {
        this.securityInfoManager = securityInfoManager;
        this.availability = availability;
        this.profileLoader = profileLoader;
        this.authFlowService = authFlowService;
        this.accountLinkService = accountLinkService;
        this.auditService = auditService;
    }

    public void setDecision(String decision) {
        this.decision = decision;
    }

    @RequestMapping(path = "/oneId/linkConfirm", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/oneIdLinkConfirm.jsp")
    @Outcome(name = "submissionRefused", view = "/WEB-INF/jsp/common/formSubmissionRefused.jsp")
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();

        if ("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method)) {
            if (req.getParameter("decision") != null) {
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
        SecurityInfoManager secMgr = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = requirePrivilege(secMgr, req, OneIdPrivileges.USE, "w");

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

        HttpSession session = req.getSession(false);
        Long attemptId = readStagedAttemptId(session);
        Security security = loggedInInfo.getLoggedInSecurity();
        OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
        Optional<OneIdAuthorizationFlowService.StagedLinkIdentity> stagedOpt =
                (security != null)
                        ? flow.loadStagedLinkIdentity(attemptId, security.getSecurityNo(), loadedOpt.get().config())
                        : Optional.empty();
        if (stagedOpt.isEmpty()) {
            return redirectToStatus(req, resp, "LINK_STAGE_EXPIRED", null);
        }

        OneIdAuthorizationFlowService.StagedLinkIdentity staged = stagedOpt.get();
        OneIdAccountLinkService linkSvc = resolveBean(accountLinkService, OneIdAccountLinkService.class);
        boolean needsOperator = linkSvc
                .findMissingVerification(confirmationRequest(req, loadedOpt.get(), security.getSecurityNo(), staged))
                .isPresent();
        String submissionToken = session != null
                ? FormSubmissionGuard.issue(
                        session, FormSubmissionGuard.Scope.ONEID_LINK_CONFIRM, String.valueOf(staged.attemptId()))
                : "";

        req.setAttribute("oneIdLocalUserName", security.getUserName());
        req.setAttribute("oneIdLocalProviderName", loggedInInfo.getLoggedInProvider() != null
                ? loggedInInfo.getLoggedInProvider().getFormattedName() : loggedInInfo.getLoggedInProviderNo());
        req.setAttribute("oneIdSubjectFingerprint", staged.subjectFingerprint());
        req.setAttribute("oneIdUpstreamIdp", staged.upstreamIdp());
        req.setAttribute("oneIdFormSubmissionToken", submissionToken);
        req.setAttribute("oneIdLinkNeedsOperator", needsOperator);
        req.setAttribute("oneIdLinkCheckCode", staged.checkCode());
        req.setAttribute("oneIdLinkEndsAt", Date.from(staged.expiresAt()));
        return SUCCESS;
    }

    private String handlePost(HttpServletRequest req, HttpServletResponse resp) {
        SecurityInfoManager secMgr = resolveBean(securityInfoManager, SecurityInfoManager.class);
        LoggedInInfo loggedInInfo = requirePrivilege(secMgr, req, OneIdPrivileges.USE, "w");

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

        HttpSession session = req.getSession(false);
        Long attemptId = readStagedAttemptId(session);
        Security security = loggedInInfo.getLoggedInSecurity();
        OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
        Optional<OneIdAuthorizationFlowService.StagedLinkIdentity> stagedOpt =
                (security != null)
                        ? flow.loadStagedLinkIdentity(attemptId, security.getSecurityNo(), loadedOpt.get().config())
                        : Optional.empty();
        if (stagedOpt.isEmpty()) {
            clearStagedLinkSession(session);
            return redirectToStatus(req, resp, "LINK_STAGE_EXPIRED", null);
        }

        OneIdAuthorizationFlowService.StagedLinkIdentity staged = stagedOpt.get();
        if ("cancel".equalsIgnoreCase(decision)) {
            flow.eraseStagedLinkAttempt(staged.attemptId(), false);
            clearStagedLinkSession(session);
            return redirectSeeOther(resp, OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(req.getContextPath()));
        }

        if (!"confirm".equalsIgnoreCase(decision)) {
            return redirectToStatus(req, resp, "INVALID_DECISION", null);
        }

        String submittedToken = req.getParameter(FormSubmissionGuard.PARAMETER);
        FormSubmissionGuard.Attempt guardAttempt = session != null
                ? FormSubmissionGuard.attempt(
                        session,
                        submittedToken,
                        FormSubmissionGuard.Scope.ONEID_LINK_CONFIRM,
                        String.valueOf(staged.attemptId()),
                        FormSubmissionGuard.DEFAULT_WAIT_MILLIS)
                : new FormSubmissionGuard.Attempt(FormSubmissionGuard.Verdict.ABSENT, null, null);
        if (guardAttempt.verdict() == FormSubmissionGuard.Verdict.STALE
                || guardAttempt.verdict() == FormSubmissionGuard.Verdict.UNCONFIRMED
                || guardAttempt.verdict() == FormSubmissionGuard.Verdict.IN_PROGRESS) {
            return FormSubmissionGuard.refuse(req, resp, guardAttempt.verdict());
        }
        if (guardAttempt.verdict() == FormSubmissionGuard.Verdict.ALREADY_SAVED) {
            return redirectSeeOther(resp, OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(req.getContextPath()));
        }

        OneIdAccountLinkService linkSvc = resolveBean(accountLinkService, OneIdAccountLinkService.class);
        try (FormSubmissionGuard.Claim claim = guardAttempt.claim()) {
            linkSvc.confirmAndCreateLink(confirmationRequest(req, loadedOpt.get(), security.getSecurityNo(), staged));
            flow.eraseStagedLinkAttempt(staged.attemptId(), true);
            clearStagedLinkSession(session);
            if (claim != null) {
                claim.saved(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.name());
            }
            return redirectSeeOther(resp, OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(req.getContextPath()));
        } catch (OneIdAccountLinkException linkFailure) {
            if (linkFailure.getHttpStatus() == HttpServletResponse.SC_CONFLICT) {
                resp.setStatus(HttpServletResponse.SC_CONFLICT);
            }
            String supportRef = recordRefusal(
                    req, loadedOpt.get().config().getDeploymentIdAsString(), security.getSecurityNo(), linkFailure);
            return redirectToStatus(req, resp, linkFailure.getReason().name(), supportRef);
        }
    }

    /**
     * Records the refusal in a transaction of its own, because the link's was rolled back.
     *
     * @return String the reference of the record, or {@code null} when it could not be written: the
     *         user is then still told why the link was refused
     */
    private String recordRefusal(
            HttpServletRequest req, String deploymentId, Integer securityNo, OneIdAccountLinkException refusal) {
        try {
            return resolveBean(auditService, OneIdSecurityAuditService.class).record(
                    deploymentId, "ACCOUNT_LINK_REFUSED", "DENIED", refusal.getReason().name(),
                    securityNo, securityNo, null, resolveClientIp(req), null,
                    "The user confirmed the link, and it was refused");
        } catch (RuntimeException notRecorded) {
            logger.warn("Refused ONE ID account link not recorded: {}", notRecorded.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * The link of the signed-in user's own account. Who confirmed the sign-in on the recovery page
     * comes from the sealed attempt; a recovery right of the user's own does not count here.
     */
    private static OneIdAccountLinkService.LinkConfirmationRequest confirmationRequest(
            HttpServletRequest req,
            OneIdProfileRuntimeLoader.LoadedProfile loaded,
            Integer securityNo,
            OneIdAuthorizationFlowService.StagedLinkIdentity staged) {
        HttpSession session = req.getSession(false);
        java.time.Instant localReauthAt = session != null
                && session.getAttribute(OneIdLinkStartController.SESSION_LOCAL_REAUTH_AT) instanceof java.time.Instant inst
                ? inst : null;
        OneIdVerifiedTokens stagedTokens = new OneIdVerifiedTokens(
                staged.issuerExact(),
                staged.subjectExact(),
                staged.subjectFingerprint(),
                null,
                staged.upstreamIdp(),
                staged.acrValue(),
                staged.amrValues(),
                staged.brokerIat(),
                staged.brokerAuthTime(),
                staged.expiresAt(),
                staged.expiresAt(),
                staged.expiresAt(),
                null,
                null,
                null,
                null,
                null,
                null,
                Set.of("openid"));
        return new OneIdAccountLinkService.LinkConfirmationRequest(
                loaded.config().getDeploymentIdAsString(),
                securityNo,
                securityNo,
                localReauthAt,
                staged.verifiedByOperatorSecurityNo() != null,
                staged.verifiedByOperatorSecurityNo(),
                loaded.profile(),
                stagedTokens,
                resolveClientIp(req));
    }

    private static Long readStagedAttemptId(HttpSession session) {
        if (session == null) {
            return null;
        }
        Object attr = session.getAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID);
        return attr instanceof Long id ? id : null;
    }

    private static void clearStagedLinkSession(HttpSession session) {
        if (session != null) {
            session.removeAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID);
            session.removeAttribute(OneIdLinkStartController.SESSION_LOCAL_REAUTH_AT);
        }
    }
}
