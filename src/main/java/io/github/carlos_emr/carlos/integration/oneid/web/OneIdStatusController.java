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
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdPrivileges;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdErrorCatalog;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * {@code GET /oneId/status} — Localized read-only failure and recovery view (a bare page, zero
 * third-party subresources).
 *
 * <p>Never reflects arbitrary query text: {@code reason} is mapped strictly against CARLOS's closed
 * internal/Ontario allowlist to an i18n message key, and {@code ref} is accepted only when
 * matching {@code ^ONEID-[0-9A-F]{16}$}.</p>
 *
 * @since 2026-12-05
 */
@Controller
public class OneIdStatusController {

    private static final Pattern SUPPORT_REF_PATTERN = Pattern.compile("^ONEID-[0-9A-F]{16}$");

    private static final String ORGANISATION_NOT_ALLOWED = "oneid.status.uaoNotAuthorized";

    private static final Map<String, String> INTERNAL_CODE_TO_I18N_KEY = Map.ofEntries(
            Map.entry("ACCOUNT_NOT_LINKED", "oneid.status.accountNotLinked"),
            Map.entry("UNKNOWN_REMOTE_OUTCOME", "oneid.status.unknownRemoteOutcome"),
            Map.entry("SUBJECT_MISMATCH", "oneid.status.subjectMismatch"),
            Map.entry("NO_ACTIVE_UAO", "oneid.status.noActiveUao"),
            Map.entry("UAO_NOT_AUTHORIZED", ORGANISATION_NOT_ALLOWED),
            // ONE ID answered a request that named an organisation with a token that names
            // another, none, or two different ones. The user's own assignment is not at fault,
            // so these have a message of their own.
            Map.entry("UAO_SWITCH_MISMATCH", "oneid.status.uaoTokenMismatch"),
            Map.entry("UAO_TOKEN_CLAIMS_DISAGREE", "oneid.status.uaoTokenMismatch"),
            Map.entry("FEDERATION_ENTITLEMENT_DENIED", ORGANISATION_NOT_ALLOWED),
            Map.entry("UAO_OUTSIDE_FEDERATION_ENTITLEMENTS", ORGANISATION_NOT_ALLOWED),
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

    private final OneIdFeatureAvailability availability;
    private final SecurityInfoManager rights;

    public OneIdStatusController(OneIdFeatureAvailability availability, SecurityInfoManager rights) {
        this.availability = availability;
        this.rights = rights;
    }

    @GetMapping("/oneId/status")
    @PublicPage
    @BarePage
    public String show(@RequestParam(required = false) String reason, @RequestParam(required = false) String ref,
            LoggedInInfo user, HttpServletResponse response, Model model) {
        if (!availability.isOntarioBillingRegion()) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdWebReplies.applySensitiveHeaders(response);
        String reference = StringUtils.trimToEmpty(ref);
        model.addAttribute("oneIdStatusMessageKey", resolveMessageKey(reason));
        model.addAttribute("oneIdSupportRef", SUPPORT_REF_PATTERN.matcher(reference).matches() ? reference : null);
        // A refused link or connection leaves the CARLOS session open. The page has to say so: a
        // way to the sign-in form alone looks as if the user had been signed out.
        model.addAttribute("oneIdSessionOpen", user != null);
        model.addAttribute("oneIdAccountPageAllowed", user != null
                && rights.hasPrivilege(user, OneIdPrivileges.USE, SecurityInfoManager.READ, null));
        return "login/oneIdStatus";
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
