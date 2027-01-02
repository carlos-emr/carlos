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
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkException;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService.LaunchOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService.StagedLinkIdentity;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLinkProofService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.security.AccountLivenessResolver;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard.Scope;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Links the user's CARLOS account to a ONE ID: the password again, the sign-in at ONE ID, and then a page on which the
 * user confirms or cancels. While the link still needs another person's confirmation (see
 * {@code OneIdSupervisedLinkService}), that page says so instead of offering Confirm. A refusal is recorded in the
 * ONE ID security audit, and the status page shows the reference of that record.
 *
 * @since 2026-12-05
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
@RequiresPrivilege(value = OneIdPrivileges.USE, level = SecurityInfoManager.WRITE)
public class OneIdLinkController {

    /** Session attribute: the {@link Instant} at which the user last proved the CARLOS password for a link. */
    static final String SESSION_LOCAL_REAUTH_AT = "oneIdLocalReauthAt";

    private static final Set<String> NOT_IN_USE = Set.of("ONEID_UNAVAILABLE", "IDENTITY_FLOWS_DISABLED");
    private static final String STAGE_EXPIRED = "LINK_STAGE_EXPIRED";

    private final OneIdFeatureAvailability availability;
    private final SecurityDao accounts;
    private final OneIdLinkProofService proofs;
    private final Clock clock;
    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdAuthorizationFlowService> flows;
    private final ObjectProvider<OneIdAccountLinkService> links;
    private final ObjectProvider<OneIdSecurityAuditService> audit;

    public OneIdLinkController(OneIdFeatureAvailability availability, SecurityDao accounts,
            OneIdLinkProofService proofs, @Qualifier("oneIdClock") Clock clock, ObjectProvider<OneIdProfileRuntimeLoader> profiles,
            ObjectProvider<OneIdAuthorizationFlowService> flows, ObjectProvider<OneIdAccountLinkService> links,
            ObjectProvider<OneIdSecurityAuditService> audit) {
        this.availability = availability;
        this.accounts = accounts;
        this.proofs = proofs;
        this.clock = clock;
        this.profiles = profiles;
        this.flows = flows;
        this.links = links;
        this.audit = audit;
    }

    @PostMapping("/oneId/linkStart")
    public String start(@RequestParam(required = false) String localPassword,
            @RequestParam(required = false) String pin, @RequestParam(required = false) String mfaCode,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        Integer accountNo = accountNo(user);
        Security account = accountNo == null ? null : accounts.find(accountNo);
        if (account == null || !AccountLivenessResolver.isSecurityLive(account)) {
            return OneIdWebReplies.status(request, response, "SESSION_NOT_READY", null);
        }
        String remoteIp = OneIdWebReplies.clientIp(request);
        Instant now = clock.instant();
        String refusal = proofs.refusal(
                account, new OneIdLinkProofService.LocalProof(localPassword, pin, mfaCode), remoteIp, now);
        if (refusal != null) {
            String reference = audit.getObject().record(
                    profiles.getObject().getTrustRoots().getDeploymentId(), "ONEID_LINK_PROOF_FAILED", "DENIED",
                    refusal, accountNo, accountNo, null, remoteIp, null,
                    "local proof before linking ONE ID was refused");
            return OneIdWebReplies.status(request, response, refusal, reference);
        }
        request.getSession().setAttribute(SESSION_LOCAL_REAUTH_AT, now);
        LaunchOutcome outcome = flows.getObject().launchAuthorization(request, response,
                OneIdAuthorizationFlowService.FLOW_LINK, accountNo, user.getLoggedInProviderNo(),
                OneIdReturnDestination.ONEID_LINK_CONFIRM, null, remoteIp);
        if (!outcome.launched() && NOT_IN_USE.contains(StringUtils.defaultString(outcome.reasonCode()))) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        return OneIdWebReplies.launch(request, response, outcome);
    }

    @GetMapping(value = "/oneId/linkConfirm", params = "!decision")
    public String show(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) {
        OneIdWebReplies.applySensitiveHeaders(response);
        OneIdProfileRuntimeLoader.LoadedProfile profile = profiles.getObject().loadActiveProfile().orElse(null);
        if (profile == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        StagedLinkIdentity staged = staged(user, request, profile).orElse(null);
        if (staged == null) {
            return OneIdWebReplies.status(request, response, STAGE_EXPIRED, null);
        }
        boolean needsOperator = links.getObject()
                .findMissingVerification(confirmationRequest(request, profile, accountNo(user), staged)).isPresent();
        model.addAttribute("oneIdLocalUserName", user.getLoggedInSecurity().getUserName());
        model.addAttribute("oneIdLocalProviderName", user.getLoggedInProvider().getFormattedName());
        model.addAttribute("oneIdSubjectFingerprint", staged.subjectFingerprint());
        model.addAttribute("oneIdUpstreamIdp", staged.upstreamIdp());
        model.addAttribute("oneIdFormSubmissionToken", FormSubmissionGuard.issue(
                request.getSession(), Scope.ONEID_LINK_CONFIRM, String.valueOf(staged.attemptId())));
        model.addAttribute("oneIdLinkNeedsOperator", needsOperator);
        model.addAttribute("oneIdLinkCheckCode", staged.checkCode());
        model.addAttribute("oneIdLinkEndsAt", Date.from(staged.expiresAt()));
        return "provider/oneIdLinkConfirm";
    }

    @PostMapping(value = "/oneId/linkConfirm", params = "!decision")
    public String confirm(@RequestParam(name = FormSubmissionGuard.PARAMETER, required = false) String submission,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        OneIdWebReplies.applySensitiveHeaders(response);
        OneIdProfileRuntimeLoader.LoadedProfile profile = profiles.getObject().loadActiveProfile().orElse(null);
        if (profile == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        StagedLinkIdentity staged = staged(user, request, profile).orElse(null);
        if (staged == null) {
            return expired(request, response);
        }
        FormSubmissionGuard.Attempt attempt = FormSubmissionGuard.attempt(request.getSession(), submission,
                Scope.ONEID_LINK_CONFIRM, String.valueOf(staged.attemptId()), FormSubmissionGuard.DEFAULT_WAIT_MILLIS);
        switch (attempt.verdict()) {
            case STALE, UNCONFIRMED, IN_PROGRESS -> {
                FormSubmissionGuard.refuse(request, response, attempt.verdict());
                return "common/formSubmissionRefused";
            }
            case ALREADY_SAVED -> {
                return toAccount(request, response);
            }
            default -> {
                // This request is the one that links.
            }
        }
        try (FormSubmissionGuard.Claim claim = attempt.claim()) {
            links.getObject()
                    .confirmAndCreateLink(confirmationRequest(request, profile, accountNo(user), staged));
            flows.getObject().eraseStagedLinkAttempt(staged.attemptId(), true);
            forgetStage(request);
            if (claim != null) {
                claim.saved(OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.name());
            }
            return toAccount(request, response);
        } catch (OneIdAccountLinkException refused) {
            return OneIdWebReplies.status(request, response, refused.getReason().name(), recordRefusal(
                    request, profile.config().getDeploymentIdAsString(), accountNo(user), refused));
        }
    }

    @PostMapping("/oneId/linkCancel")
    public String cancel(LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        OneIdWebReplies.applySensitiveHeaders(response);
        OneIdProfileRuntimeLoader.LoadedProfile profile = profiles.getObject().loadActiveProfile().orElse(null);
        if (profile == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        StagedLinkIdentity staged = staged(user, request, profile).orElse(null);
        if (staged == null) {
            return expired(request, response);
        }
        flows.getObject().eraseStagedLinkAttempt(staged.attemptId(), false);
        forgetStage(request);
        return toAccount(request, response);
    }

    /** The ONE ID that this session has signed in with and that waits to be linked, while it may still be. */
    private Optional<StagedLinkIdentity> staged(LoggedInInfo user, HttpServletRequest request,
            OneIdProfileRuntimeLoader.LoadedProfile profile) {
        Integer accountNo = accountNo(user);
        if (accountNo == null) {
            return Optional.empty();
        }
        Object attemptId =
                request.getSession().getAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID);
        return flows.getObject().loadStagedLinkIdentity(
                attemptId instanceof Long id ? id : null, accountNo, profile.config());
    }

    private static Integer accountNo(LoggedInInfo user) {
        Security account = user.getLoggedInSecurity();
        return account == null ? null : account.getSecurityNo();
    }

    private static String expired(HttpServletRequest request, HttpServletResponse response) {
        forgetStage(request);
        return OneIdWebReplies.status(request, response, STAGE_EXPIRED, null);
    }

    private static void forgetStage(HttpServletRequest request) {
        HttpSession session = request.getSession();
        session.removeAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID);
        session.removeAttribute(SESSION_LOCAL_REAUTH_AT);
    }

    private static String toAccount(HttpServletRequest request, HttpServletResponse response) {
        return OneIdWebReplies.seeOther(response,
                OneIdReturnDestination.PROVIDER_ONEID_ACCOUNT.resolvePath(request.getContextPath()));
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
            return audit.getObject().record(
                    deploymentId, "ACCOUNT_LINK_REFUSED", "DENIED", refusal.getReason().name(),
                    securityNo, securityNo, null, OneIdWebReplies.clientIp(req), null,
                    "The user confirmed the link, and it was refused");
        } catch (RuntimeException notRecorded) {
            MiscUtils.getLogger().warn("Refused ONE ID account link not recorded: {}",
                    LogSafe.exceptionTrace(notRecorded));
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
        Instant localReauthAt = session != null
                && session.getAttribute(SESSION_LOCAL_REAUTH_AT) instanceof Instant inst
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
                OneIdWebReplies.clientIp(req));
    }
}
