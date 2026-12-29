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

import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdErrorCatalog;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET /oneId/status} — Localized read-only failure and recovery view (mapped with
 * {@code carlosBasicStack} in {@code struts-integration.xml}, zero third-party subresources).
 *
 * <p>Never reflects arbitrary query text: {@code reason} is mapped strictly against CARLOS's closed
 * internal/Ontario allowlist to an i18n message key, and {@code ref} is accepted only when
 * matching {@code ^ONEID-[0-9A-F]{16}$}.</p>
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdStatusController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private static final Pattern SUPPORT_REF_PATTERN = Pattern.compile("^ONEID-[0-9A-F]{16}$");

    private static final Map<String, String> INTERNAL_CODE_TO_I18N_KEY = Map.ofEntries(
            Map.entry("ACCOUNT_NOT_LINKED", "oneid.status.accountNotLinked"),
            Map.entry("UNKNOWN_REMOTE_OUTCOME", "oneid.status.unknownRemoteOutcome"),
            Map.entry("SUBJECT_MISMATCH", "oneid.status.subjectMismatch"),
            Map.entry("NO_ACTIVE_UAO", "oneid.status.noActiveUao"),
            Map.entry("UAO_NOT_AUTHORIZED", "oneid.status.uaoNotAuthorized"),
            // ONE ID answered a request that named an organisation with a token that names
            // another, none, or two different ones. The user's own assignment is not at fault,
            // so these have a message of their own.
            Map.entry("UAO_SWITCH_MISMATCH", "oneid.status.uaoTokenMismatch"),
            Map.entry("UAO_TOKEN_CLAIMS_DISAGREE", "oneid.status.uaoTokenMismatch"),
            Map.entry("FEDERATION_ENTITLEMENT_DENIED", "oneid.status.uaoNotAuthorized"),
            Map.entry("UAO_OUTSIDE_FEDERATION_ENTITLEMENTS", "oneid.status.uaoNotAuthorized"),
            Map.entry("CONCURRENT_GRANT_TRANSITION", "oneid.status.unknownRemoteOutcome"),
            Map.entry("PROOF_ATTEMPTS_EXCEEDED", "oneid.status.proofLocked"),
            Map.entry("ACCOUNT_OR_IP_LOCKED", "oneid.status.accountLocked"),
            Map.entry("SIGN_IN_BUSY", "login.errorSignInBusy"),
            Map.entry("ACCOUNT_EXPIRED", "oneid.status.accountExpired"),
            Map.entry("PROVIDER_INACTIVE", "oneid.status.accountInactive"),
            Map.entry("MFA_ENROLLMENT_REQUIRED", "oneid.status.mfaEnrollmentRequired"),
            Map.entry("MFA_ENROLLMENT_FAILED", "oneid.status.mfaEnrollmentRequired"),
            Map.entry("MFA_SECRET_UNREADABLE", "oneid.status.mfaSecretUnreadable"),
            Map.entry("REAUTH_REQUIRED", "oneid.status.reauthRequired"),
            // A forced password reset was saved during Direct ONE ID sign-in, which then ends.
            Map.entry("PASSWORD_UPDATED", "login.passwordUpdatedLoginAgain"),
            Map.entry("LINK_CONFLICT", "oneid.status.linkConflict"),
            Map.entry("LINK_STAGE_EXPIRED", "oneid.status.linkExpired"),
            Map.entry("RECENT_LOCAL_REAUTH_REQUIRED", "oneid.status.linkExpired"),
            Map.entry("AMBIENT_SSO_VERIFICATION_REQUIRED", "oneid.status.linkNeedsOperator"),
            Map.entry("VERIFIED_CONTACT_REQUIRED", "oneid.status.linkNeedsOperator"),
            Map.entry("SECURITY_ACCOUNT_INELIGIBLE", "oneid.status.linkNotPossible"),
            Map.entry("RATE_LIMITED", "oneid.status.rateLimited"),
            Map.entry("ALREADY_AUTHENTICATED", "oneid.status.alreadyAuthenticated"),
            Map.entry("SESSION_NOT_READY", "oneid.status.sessionNotReady")
    );

    private final transient OneIdFeatureAvailability availability;
    private final transient SecurityInfoManager securityInfoManager;

    @FormField
    private String reason;
    @FormField
    private String ref;

    /**
     * Default Struts constructor.
     */
    public OneIdStatusController() {
        this(null, null);
    }

    OneIdStatusController(OneIdFeatureAvailability availability, SecurityInfoManager securityInfoManager) {
        this.availability = availability;
        this.securityInfoManager = securityInfoManager;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public void setRef(String ref) {
        this.ref = ref;
    }

    @RequestMapping(path = "/oneId/status", method = {RequestMethod.GET, RequestMethod.POST})
    @BarePage
    @Outcome(view = "/WEB-INF/jsp/login/oneIdStatus.jsp")
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();

        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            return rejectMethod(resp, "GET, HEAD");
        }

        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }
        applySensitiveHeaders(resp);

        String effectiveCode = (reason != null && !reason.isBlank()) ? reason.trim() : req.getParameter("reason");
        String effectiveRef = (ref != null && !ref.isBlank()) ? ref.trim() : req.getParameter("ref");

        String messageKey = resolveMessageKey(effectiveCode);
        String validatedRef = (effectiveRef != null && SUPPORT_REF_PATTERN.matcher(effectiveRef).matches())
                ? effectiveRef : null;

        req.setAttribute("oneIdStatusMessageKey", messageKey);
        req.setAttribute("oneIdSupportRef", validatedRef);

        // A refused link or connection leaves the CARLOS session open. The page has to say so: a
        // way to the sign-in form alone looks as if the user had been signed out.
        LoggedInInfo signedIn = LoggedInInfo.getLoggedInInfoFromSession(req);
        req.setAttribute("oneIdSessionOpen", signedIn != null);
        req.setAttribute("oneIdAccountPageAllowed", signedIn != null
                && resolveBean(securityInfoManager, SecurityInfoManager.class)
                        .hasPrivilege(signedIn, OneIdPrivileges.USE, "r", null));
        return SUCCESS;
    }

    /**
     * Resolves an internal reason or allowlisted Ontario broker error code strictly to a CARLOS
     * i18n message key without echoing raw input.
     *
     * @param rawCode String submitted status code
     * @return String CARLOS i18n bundle key
     */
    public static String resolveMessageKey(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            return OneIdErrorCatalog.GENERIC_ERROR_KEY;
        }
        String trimmed = rawCode.trim();
        if (INTERNAL_CODE_TO_I18N_KEY.containsKey(trimmed)) {
            return INTERNAL_CODE_TO_I18N_KEY.get(trimmed);
        }
        return OneIdErrorCatalog.mapBrokerError(trimmed).messageKey();
    }
}
