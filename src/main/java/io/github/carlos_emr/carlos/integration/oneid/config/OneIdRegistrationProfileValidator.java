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
package io.github.carlos_emr.carlos.integration.oneid.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Validates an {@link OneIdRegistrationProfile} against immutable {@link OneIdDeploymentTrustRoots}
 * and Ontario Health OIDC / ONE Access Provider Gateway normative invariants before transitioning
 * a draft profile to {@link OneIdProfileStatus#VALIDATED} or {@link OneIdProfileStatus#ACTIVE}.
 *
 * @since 2026-12-05
 */
public final class OneIdRegistrationProfileValidator {

    /** Maximum bounded key-overlap aliases retained during routine rotation. */
    public static final int MAX_OVERLAP_KEY_ALIASES = 4;

    /** Maximum permitted Provider Gateway read timeout in seconds (Gateway Spec §9 / plan Stage 9). */
    public static final int MAX_GATEWAY_READ_TIMEOUT_SECONDS = 65;

    /** Least idle limit a connection is given, in seconds; a smaller value would be raised to it unseen. */
    public static final int MIN_IDLE_SECONDS = 60;

    /** Least longest connection, in seconds; a smaller value would be raised to it unseen. */
    public static final int MIN_GRANT_LIFETIME_SECONDS = 300;

    /** The settings page translates it: the idle limit or the longest connection is out of range. */
    static final String ERROR_CONNECTION_LIMITS = "oneid.admin.settings.error.connectionLimits";

    /** The settings page translates it: the wait for a gateway answer is out of range. */
    static final String ERROR_GATEWAY_READ_TIMEOUT = "oneid.admin.settings.error.gatewayReadTimeout";

    /** Maximum permitted Provider Gateway connect timeout in seconds. */
    public static final int MAX_GATEWAY_CONNECT_TIMEOUT_SECONDS = 15;

    /** Four-part Gateway API product version pattern ({@code <Major>.<minor>.<revision>.<build>}). */
    private static final Pattern FOUR_PART_VERSION = Pattern.compile("^\\d+\\.\\d+\\.\\d+\\.\\d+$");

    /** Most subscribed gateway products one registration can list. */
    public static final int MAX_SUBSCRIBED_PRODUCTS = 32;

    /** A gateway product name: the service code a gateway request is checked against. */
    private static final Pattern PRODUCT_NAME = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$");

    /** Most resource profile addresses one registration can request as {@code _profile}. */
    public static final int MAX_RESOURCE_PROFILES = 8;

    /** Longest resource profile address accepted. */
    public static final int MAX_RESOURCE_PROFILE_LENGTH = 512;

    /** Most permitted {@code acr} or {@code amr} assurance values one registration can list. */
    public static final int MAX_ASSURANCE_VALUES = 16;

    /** Longest permitted {@code acr} or {@code amr} assurance value accepted. */
    public static final int MAX_ASSURANCE_VALUE_LENGTH = 256;

    /**
     * An absolute {@code http} or {@code https} address made only of characters a URI may hold
     * unescaped: no white space, quote, angle bracket or control character.
     */
    private static final Pattern RESOURCE_PROFILE_ADDRESS = resourceProfileAddressPattern();

    // FindSecBugs REDOS: linear by construction. The host holds neither a colon nor a slash, and the port and the
    // path each occur at most once, so nothing is repeated around a group; the address is at most 512 characters.
    @SuppressFBWarnings(value = "REDOS", justification = "linear by construction: the host holds neither a colon nor a slash, and the port and the path each occur at most once, so nothing is repeated around a group; the address is at most 512 characters")
    private static Pattern resourceProfileAddressPattern() {
        return Pattern.compile("^https?://[A-Za-z0-9.-]+(?::\\d{1,5})?(?:/[A-Za-z0-9._~!$&'()*+,;=:@%/-]*)?$");
    }

    /** Message key: the gateway address holds a path, query or fragment. */
    static final String ERROR_GATEWAY_ORIGIN_PATH = "oneid.admin.settings.error.gatewayOriginPath";

    /** Provisional field names specific to ONE Access Provider Gateway activation. */
    public static final Set<String> GATEWAY_PROVISIONAL_FIELDS = Set.of(
            "gatewayBaseOrigin",
            "gatewayClientId",
            "gatewayClientSecret",
            "gatewayMtlsKeystorePath",
            "gatewayMtlsKeyAlias",
            "approvedGatewayScopes",
            "gatewaySubscribedProductVersions"
    );

    /**
     * Immutable validation result listing every violation found.
     *
     * @param errors List&lt;String&gt; human-readable, non-secret validation errors (empty when valid)
     */
    public record ValidationResult(List<String> errors) {
        public ValidationResult {
            errors = errors == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(errors));
        }

        /**
         * Returns whether validation passed with zero errors.
         *
         * @return boolean {@code true} if no errors exist
         */
        public boolean isValid() {
            return errors.isEmpty();
        }
    }

    /**
     * Validates a profile for ONE ID Identity activation (Direct Login and/or Step-Up).
     *
     * <p>Gateway-only provisional fields do not block Identity-only validation unless
     * {@link #validateForGatewayActivation} is also invoked.</p>
     *
     * @param profile    OneIdRegistrationProfile candidate registration profile
     * @param trustRoots OneIdDeploymentTrustRoots immutable server-owned trust roots
     * @return ValidationResult structured list of validation errors
     */
    public ValidationResult validateForIdentityActivation(
            OneIdRegistrationProfile profile,
            OneIdDeploymentTrustRoots trustRoots) {
        Objects.requireNonNull(trustRoots, "trustRoots");
        List<String> errors = new ArrayList<>();
        if (profile == null) {
            errors.add("Registration profile must not be null");
            return new ValidationResult(errors);
        }

        if (!trustRoots.getDeploymentId().equals(profile.getDeploymentId())) {
            errors.add("Profile deploymentId must match server-owned oneid.deployment.id");
        }
        if (isBlank(profile.getClientId())) {
            errors.add("clientId is required");
        }
        if (profile.getEnvironment() == null) {
            errors.add("environment is required");
        }

        validatePinnedOidcUrl(profile.getIssuer(), "issuer", trustRoots, errors);
        validatePinnedOidcUrl(profile.getAuthorizeUrl(), "authorizeUrl", trustRoots, errors);
        validatePinnedOidcUrl(profile.getTokenUrl(), "tokenUrl", trustRoots, errors);
        validatePinnedOidcUrl(profile.getRevocationUrl(), "revocationUrl", trustRoots, errors);
        validatePinnedOidcUrl(profile.getJwksUrl(), "jwksUrl", trustRoots, errors);
        validatePinnedOidcUrl(profile.getEndSessionUrl(), "endSessionUrl", trustRoots, errors);
        if (!isBlank(profile.getDiscoveryUrl())) {
            validatePinnedOidcUrl(profile.getDiscoveryUrl(), "discoveryUrl", trustRoots, errors);
        }
        validatePinnedOidcUrl(
                profile.getCanonicalAssertionAudience(), "canonicalAssertionAudience", trustRoots, errors);
        validatePinnedOidcUrl(
                profile.getRevocationAssertionAudience(), "revocationAssertionAudience", trustRoots, errors);

        validateCallbackUrl(profile.getCallbackUri(), "callbackUri", trustRoots, errors);
        validateCallbackUrl(profile.getPostLogoutRedirectUri(), "postLogoutRedirectUri", trustRoots, errors);

        boolean targetsProdEndpoint = holdsAddressOf(OneIdEnvironment.PROD, profile);
        if (holdsAddressOfAnotherEnvironment(profile)) {
            errors.add(profile.getEnvironment() == OneIdEnvironment.PROD
                    ? "PROD environment cannot reference addresses of another Ontario Health environment;"
                            + " save the draft again to fill in the PROD addresses"
                    : "Non-PROD environment cannot reference Ontario Health PROD OIDC or Gateway endpoints");
        }
        if ((profile.getEnvironment() == OneIdEnvironment.PROD || targetsProdEndpoint)
                && !trustRoots.isDedicatedOriginConfirmed()) {
            errors.add("PROD activation requires server-owned oneid.public.dedicatedOriginConfirmed=true (RFC 6265 §8.5)");
        }

        if (profile.getResponseMode() == null) {
            errors.add("responseMode is required");
        }
        if (profile.getAuthorityMode() == null) {
            errors.add("authorityMode is required");
        }
        if (profile.getUaoSelectionSource() == null) {
            errors.add("uaoSelectionSource is required");
        }
        if (profile.getUpstreamIdpPolicy() == null) {
            errors.add("upstreamIdpPolicy is required");
        } else if (profile.getUpstreamIdpPolicy() == OneIdUpstreamIdpPolicy.ALLOWLISTED_IDPS
                && profile.getAllowedUpstreamIdps().isEmpty()) {
            errors.add("allowedUpstreamIdps must not be empty when upstreamIdpPolicy is ALLOWLISTED_IDPS");
        }

        validateScopes(profile.getApprovedIdentityScopes(), true, "approvedIdentityScopes", errors);
        validateScopes(profile.getApprovedGatewayScopes(), false, "approvedGatewayScopes", errors);
        validateResourceProfiles(profile.getApprovedResourceProfiles(), errors);
        validateAssuranceValues(profile.getPermittedAcrValues(), "permittedAcrValues", errors);
        validateAssuranceValues(profile.getPermittedAmrValues(), "permittedAmrValues", errors);

        if (profile.getAccessTokenReplayMode() != OneIdAccessTokenReplayMode.JWT_JTI) {
            errors.add("accessTokenReplayMode must be JWT_JTI; OPAQUE activation is refused");
        }

        if (profile.getClockSkewSeconds() < 0
                || profile.getClockSkewSeconds() > OneIdRegistrationProfile.MAX_CLOCK_SKEW_SECONDS) {
            errors.add("clockSkewSeconds must be between 0 and "
                    + OneIdRegistrationProfile.MAX_CLOCK_SKEW_SECONDS);
        }
        if (profile.getMaxGrantLifetimeSeconds() < MIN_GRANT_LIFETIME_SECONDS
                || profile.getMaxIdleSeconds() < MIN_IDLE_SECONDS
                || profile.getMaxIdleSeconds() > profile.getMaxGrantLifetimeSeconds()) {
            errors.add(ERROR_CONNECTION_LIMITS);
        }
        if (profile.getMaxFreshAuthAgeSeconds() <= 0) {
            errors.add("maxFreshAuthAgeSeconds must be positive");
        }

        if (isBlank(profile.getActiveSigningKeyAlias())) {
            errors.add("activeSigningKeyAlias is required");
        }
        if (profile.getPreviousPublicKeyAliases().size() > MAX_OVERLAP_KEY_ALIASES) {
            errors.add("previousPublicKeyAliases cannot exceed " + MAX_OVERLAP_KEY_ALIASES + " entries");
        }
        if (!isBlank(profile.getActiveSigningKeyAlias())
                && profile.getPreviousPublicKeyAliases().contains(profile.getActiveSigningKeyAlias())) {
            errors.add("previousPublicKeyAliases must not duplicate activeSigningKeyAlias");
        }

        if (profile.getJweMode() == null) {
            errors.add("jweMode is required");
        } else if (profile.getJweMode() == OneIdJweMode.REQUIRED) {
            if (isBlank(profile.getActiveDecryptionKeyAlias())) {
                errors.add("activeDecryptionKeyAlias is required when jweMode is REQUIRED");
            }
            if (profile.getPreviousDecryptionKeyAliases().size() > MAX_OVERLAP_KEY_ALIASES) {
                errors.add("previousDecryptionKeyAliases cannot exceed " + MAX_OVERLAP_KEY_ALIASES + " entries");
            }
            if (profile.getAllowedJweAlgs().isEmpty()
                    || !OneIdRegistrationProfile.APPROVED_JWE_ALGS.containsAll(profile.getAllowedJweAlgs())) {
                errors.add("allowedJweAlgs must be a non-empty subset of "
                        + OneIdRegistrationProfile.APPROVED_JWE_ALGS);
            }
            if (profile.getAllowedJweEncs().isEmpty()
                    || !OneIdRegistrationProfile.APPROVED_JWE_ENCS.containsAll(profile.getAllowedJweEncs())) {
                errors.add("allowedJweEncs must be a non-empty subset of "
                        + OneIdRegistrationProfile.APPROVED_JWE_ENCS);
            }
        }

        if (profile.isOidcMtlsEnabled()) {
            if (isBlank(profile.getOidcMtlsKeystorePath()) || isBlank(profile.getOidcMtlsKeyAlias())) {
                errors.add("oidcMtlsKeystorePath and oidcMtlsKeyAlias are required when oidcMtlsEnabled is true");
            }
        }

        for (String provisional : profile.getProvisionalFields()) {
            if (!GATEWAY_PROVISIONAL_FIELDS.contains(provisional)) {
                errors.add("Unresolved onboarding provisional field blocks Identity activation: " + provisional);
            }
        }

        return new ValidationResult(errors);
    }

    /**
     * Validates additional ONE Access Provider Gateway prerequisites required to enable
     * {@code gatewayEnabled = true}. A client secret is not one of them: a registration under the
     * Gateway Transport Specification v1.1.0 (section 3.0) gives out a client id only.
     *
     * @param profile                  OneIdRegistrationProfile candidate registration profile
     * @param trustRoots               OneIdDeploymentTrustRoots immutable server-owned trust roots
     * @return ValidationResult structured list of validation errors
     */
    public ValidationResult validateForGatewayActivation(
            OneIdRegistrationProfile profile,
            OneIdDeploymentTrustRoots trustRoots) {
        ValidationResult base = validateForIdentityActivation(profile, trustRoots);
        List<String> errors = new ArrayList<>(base.errors());
        if (profile == null) {
            return new ValidationResult(errors);
        }

        if (isBlank(profile.getGatewayBaseOrigin())
                || !trustRoots.isAllowedGatewayUrl(profile.getGatewayBaseOrigin())) {
            errors.add("gatewayBaseOrigin must be an HTTPS origin permitted by server-owned oneid.gateway.allowedOrigins");
        } else if (!OneIdDeploymentTrustRoots.isHttpsOrigin(profile.getGatewayBaseOrigin())) {
            // Calls and token checks use the origin only, so what follows it would be dropped unnoticed.
            errors.add(ERROR_GATEWAY_ORIGIN_PATH);
        }
        if (isBlank(profile.getGatewayClientId())) {
            errors.add("gatewayClientId is required to enable ONE Access Provider Gateway");
        }
        if (isBlank(profile.getGatewayMtlsKeystorePath()) || isBlank(profile.getGatewayMtlsKeyAlias())) {
            errors.add("Dedicated gatewayMtlsKeystorePath and gatewayMtlsKeyAlias are required for Gateway mTLS");
        }
        // With the gateway on CARLOS always makes the choice of organisation itself (OntarioMD
        // SSO03.01 does not accept Ontario Health's picker), so a profile that registers the
        // broker as the selection source would say one thing while CARLOS did another.
        if (profile.getUaoSelectionSource() == OneIdUaoSelectionSource.BROKER) {
            errors.add("uaoSelectionSource must be RP_PICKER to enable ONE Access Provider Gateway:"
                    + " the organisation is chosen in CARLOS, not by the ONE ID picker");
        }
        if (profile.getGatewayConnectTimeoutSeconds() < 1
                || profile.getGatewayConnectTimeoutSeconds() > MAX_GATEWAY_CONNECT_TIMEOUT_SECONDS) {
            errors.add("gatewayConnectTimeoutSeconds must be between 1 and "
                    + MAX_GATEWAY_CONNECT_TIMEOUT_SECONDS);
        }
        if (profile.getGatewayReadTimeoutSeconds() < 5
                || profile.getGatewayReadTimeoutSeconds() > MAX_GATEWAY_READ_TIMEOUT_SECONDS) {
            errors.add(ERROR_GATEWAY_READ_TIMEOUT);
        }
        if (profile.getGatewaySubscribedProductVersions().size() > MAX_SUBSCRIBED_PRODUCTS) {
            errors.add("gatewaySubscribedProductVersions cannot exceed " + MAX_SUBSCRIBED_PRODUCTS + " entries");
        }
        for (Map.Entry<String, String> entry : profile.getGatewaySubscribedProductVersions().entrySet()) {
            if (isBlank(entry.getKey()) || !PRODUCT_NAME.matcher(entry.getKey()).matches()) {
                // The name is not echoed: it is whatever was typed, and may be long.
                errors.add("Gateway API product names must be 1 to 64 letters, digits, dots, hyphens"
                        + " or underscores, starting with a letter or digit");
                continue;
            }
            if (entry.getValue() == null
                    || !FOUR_PART_VERSION.matcher(entry.getValue().trim()).matches()) {
                errors.add("Gateway API product version must match <Major>.<minor>.<revision>.<build> for "
                        + entry.getKey());
            }
        }
        for (String provisional : profile.getProvisionalFields()) {
            if (GATEWAY_PROVISIONAL_FIELDS.contains(provisional)) {
                errors.add("Unresolved Gateway provisional field blocks Gateway activation: " + provisional);
            }
        }

        return new ValidationResult(errors);
    }

    private static void validatePinnedOidcUrl(
            String url,
            String fieldName,
            OneIdDeploymentTrustRoots trustRoots,
            List<String> errors) {
        if (isBlank(url)) {
            errors.add(fieldName + " is required");
            return;
        }
        if (!trustRoots.isAllowedOidcUrl(url)) {
            errors.add(fieldName + " must use HTTPS within server-pinned oneid.trust.allowedOrigins");
        }
    }

    private static void validateCallbackUrl(
            String url,
            String fieldName,
            OneIdDeploymentTrustRoots trustRoots,
            List<String> errors) {
        if (isBlank(url)) {
            errors.add(fieldName + " is required");
            return;
        }
        String origin;
        try {
            origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(url);
        } catch (IllegalArgumentException e) {
            errors.add(fieldName + " must be a valid HTTPS URL");
            return;
        }
        if (trustRoots.getCanonicalPublicBaseUrl().isPresent()) {
            String expectedOrigin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(
                    trustRoots.getCanonicalPublicBaseUrl().get());
            if (!expectedOrigin.equals(origin)) {
                errors.add(fieldName + " origin must match server-owned oneid.public.baseUrl");
            }
        }
    }

    private static void validateScopes(
            List<String> scopes,
            boolean requireOpenId,
            String fieldName,
            List<String> errors) {
        if (requireOpenId && !scopes.contains("openid")) {
            errors.add(fieldName + " must include mandatory 'openid' scope");
        }
        for (String scope : scopes) {
            if (scope == null || scope.isBlank()) {
                errors.add(fieldName + " must not contain blank scopes");
            } else if ("offline_access".equals(scope.trim().toLowerCase(java.util.Locale.ROOT))) {
                errors.add(fieldName + " must not request 'offline_access' (refresh tokens forbidden)");
            }
        }
    }

    /**
     * Checks the resource profile addresses sent as {@code _profile}. Each travels in the
     * authorisation request's query string, so each must be one absolute {@code http} or
     * {@code https} address with no white space, which is also what keeps several of them
     * separable by a space.
     */
    private static void validateResourceProfiles(List<String> resourceProfiles, List<String> errors) {
        if (resourceProfiles.size() > MAX_RESOURCE_PROFILES) {
            errors.add("approvedResourceProfiles cannot exceed " + MAX_RESOURCE_PROFILES + " entries");
        }
        Set<String> seen = new HashSet<>();
        for (String resourceProfile : resourceProfiles) {
            if (resourceProfile == null || resourceProfile.isBlank()) {
                errors.add("approvedResourceProfiles must not contain blank entries");
                continue;
            }
            if (resourceProfile.length() > MAX_RESOURCE_PROFILE_LENGTH
                    || !RESOURCE_PROFILE_ADDRESS.matcher(resourceProfile).matches()) {
                errors.add("approvedResourceProfiles entries must be absolute http or https addresses"
                        + " without white space, at most " + MAX_RESOURCE_PROFILE_LENGTH + " characters");
                continue;
            }
            if (!seen.add(resourceProfile)) {
                errors.add("approvedResourceProfiles must not repeat an entry");
            }
        }
    }

    /**
     * Checks {@code permittedAcrValues} and {@code permittedAmrValues} allowlists against bounded
     * entry count, length, and printable non-control ASCII characters.
     */
    private static void validateAssuranceValues(List<String> values, String fieldName, List<String> errors) {
        if (values.size() > MAX_ASSURANCE_VALUES) {
            errors.add(fieldName + " cannot exceed " + MAX_ASSURANCE_VALUES + " entries");
        }
        for (String value : values) {
            if (value == null || value.isBlank()) {
                errors.add(fieldName + " must not contain blank entries");
                continue;
            }
            String trimmed = value.trim();
            if (trimmed.length() > MAX_ASSURANCE_VALUE_LENGTH || !isPrintableAscii(trimmed)) {
                errors.add(fieldName + " entries must be at most " + MAX_ASSURANCE_VALUE_LENGTH
                        + " printable ASCII characters");
            }
        }
    }

    private static boolean isPrintableAscii(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }

    /**
     * Tells whether a profile names one Ontario Health environment and holds an address or audience
     * of another: a PROD profile with any address of a test environment, or another profile with one
     * of PROD. Addresses that belong to no Ontario Health environment (a simulator the server file
     * allows) do not count.
     *
     * @param profile OneIdRegistrationProfile profile to check
     * @return boolean {@code true} when the environment and an address contradict each other
     */
    public static boolean holdsAddressOfAnotherEnvironment(OneIdRegistrationProfile profile) {
        if (profile.getEnvironment() == null) {
            return false;
        }
        if (profile.getEnvironment() != OneIdEnvironment.PROD) {
            return holdsAddressOf(OneIdEnvironment.PROD, profile);
        }
        for (OneIdEnvironment other : OneIdEnvironment.values()) {
            if (other != OneIdEnvironment.PROD && holdsAddressOf(other, profile)) {
                return true;
            }
        }
        return false;
    }

    private static boolean holdsAddressOf(OneIdEnvironment environment, OneIdRegistrationProfile profile) {
        String oidcOrigin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(environment.getOidcOrigin());
        List<String> candidates = new ArrayList<>(List.of(
                profile.getIssuer() != null ? profile.getIssuer() : "",
                profile.getAuthorizeUrl() != null ? profile.getAuthorizeUrl() : "",
                profile.getTokenUrl() != null ? profile.getTokenUrl() : "",
                profile.getRevocationUrl() != null ? profile.getRevocationUrl() : "",
                profile.getJwksUrl() != null ? profile.getJwksUrl() : "",
                profile.getEndSessionUrl() != null ? profile.getEndSessionUrl() : "",
                profile.getDiscoveryUrl() != null ? profile.getDiscoveryUrl() : "",
                profile.getCanonicalAssertionAudience() != null ? profile.getCanonicalAssertionAudience() : "",
                profile.getRevocationAssertionAudience() != null ? profile.getRevocationAssertionAudience() : "",
                profile.getGatewayBaseOrigin() != null ? profile.getGatewayBaseOrigin() : ""));
        candidates.addAll(profile.getAllowedCoAudiences());
        for (String candidate : candidates) {
            if (isBlank(candidate)) {
                continue;
            }
            try {
                String origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(candidate);
                if (oidcOrigin.equals(origin) || environment.getGatewayOrigins().contains(origin)) {
                    return true;
                }
            } catch (IllegalArgumentException ignored) {
                // Invalid URLs are already reported by endpoint validation above.
            }
        }
        return false;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
