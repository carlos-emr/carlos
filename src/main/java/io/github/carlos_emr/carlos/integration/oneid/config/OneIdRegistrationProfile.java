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

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Versioned Ontario ONE ID &amp; ONE Access Provider Gateway registration profile serialized as
 * non-secret JSON in {@code oneid_profile_config.active_profile_json} / {@code draft_profile_json}.
 *
 * <p>All secret material (keystore passwords, {@code gatewayClientSecret}) is stored exclusively
 * in {@code oneid_profile_config.encrypted_secrets_json} using {@code {ONEID1}} envelopes and is
 * never present in this class.</p>
 *
 * @since 2026-12-05
 */
@JsonIgnoreProperties(ignoreUnknown = false)
public class OneIdRegistrationProfile {

    /** Maximum permitted clock skew in seconds (enforced by validator). */
    public static final int MAX_CLOCK_SKEW_SECONDS = 60;

    /** Default JWE key-encryption algorithms permitted when {@link OneIdJweMode#REQUIRED}. */
    public static final Set<String> APPROVED_JWE_ALGS = Set.of("RSA-OAEP", "RSA-OAEP-256");

    /** Default JWE content-encryption algorithms permitted when {@link OneIdJweMode#REQUIRED}. */
    public static final Set<String> APPROVED_JWE_ENCS = Set.of("A256GCM", "A128CBC-HS256");

    private String clientId;
    private String deploymentId;
    private OneIdEnvironment environment = OneIdEnvironment.PST;
    private String issuer;
    private String discoveryUrl;
    private String jwksUrl;
    private String authorizeUrl;
    private String tokenUrl;
    private String revocationUrl;
    private String endSessionUrl;
    private String callbackUri;
    private String postLogoutRedirectUri;
    private boolean inboundBackchannelLogoutEnabled;
    private boolean includeStateInEndSession = true;
    private String canonicalAssertionAudience;
    private String revocationAssertionAudience;
    private OneIdResponseMode responseMode = OneIdResponseMode.QUERY;
    private List<String> approvedIdentityScopes = new ArrayList<>(List.of("openid"));
    private List<String> approvedGatewayScopes = new ArrayList<>();
    private List<String> approvedResourceProfiles = new ArrayList<>();
    private List<String> allowedCoAudiences = new ArrayList<>();
    private OneIdUpstreamIdpPolicy upstreamIdpPolicy = OneIdUpstreamIdpPolicy.ANY_FEDERATION_IDP;
    private List<String> allowedUpstreamIdps = new ArrayList<>();
    private String signingKeystorePath;
    private String activeSigningKeyAlias;
    private List<String> previousPublicKeyAliases = new ArrayList<>();
    private boolean publishClientJwks = true;
    private OneIdJweMode jweMode = OneIdJweMode.NONE;
    private List<String> allowedJweAlgs = new ArrayList<>(List.of("RSA-OAEP-256", "RSA-OAEP"));
    private List<String> allowedJweEncs = new ArrayList<>(List.of("A256GCM", "A128CBC-HS256"));
    private String decryptionKeystorePath;
    private String activeDecryptionKeyAlias;
    private List<String> previousDecryptionKeyAliases = new ArrayList<>();
    private boolean oidcMtlsEnabled;
    private String oidcMtlsKeystorePath;
    private String oidcMtlsKeyAlias;
    private String gatewayBaseOrigin;
    private String gatewayClientId;
    private String gatewayMtlsKeystorePath;
    private String gatewayMtlsKeyAlias;
    private Map<String, String> gatewaySubscribedProductVersions = new LinkedHashMap<>();
    private int gatewayConnectTimeoutSeconds = 5;
    private int gatewayReadTimeoutSeconds = 60;
    private OneIdAuthorityMode authorityMode = OneIdAuthorityMode.LOCAL_AUTHORIZATION;
    private OneIdUaoSelectionSource uaoSelectionSource = OneIdUaoSelectionSource.RP_PICKER;
    private boolean authTimeTrusted;
    private int maxFreshAuthAgeSeconds = 300;
    private List<String> permittedAcrValues = new ArrayList<>();
    private List<String> permittedAmrValues = new ArrayList<>();
    private OneIdAccessTokenReplayMode accessTokenReplayMode = OneIdAccessTokenReplayMode.JWT_JTI;
    private int maxGrantLifetimeSeconds = 3600;
    private int maxIdleSeconds = 900;
    private int clockSkewSeconds = 60;
    private Set<String> provisionalFields = new LinkedHashSet<>();
    private String clinicSupportContact;
    private String ontarioHealthServiceDeskContact;

    /**
     * Default no-arg constructor for Jackson deserialization and draft initialization.
     */
    public OneIdRegistrationProfile() {
    }

    /**
     * Creates a new default draft profile pre-populated with official Ontario Health environment URLs
     * and conservative provisional onboarding markers.
     *
     * @param deploymentId String server-owned deployment id
     * @param environment  OneIdEnvironment Ontario Health target environment
     * @return OneIdRegistrationProfile pre-populated draft profile
     */
    public static OneIdRegistrationProfile defaultDraft(String deploymentId, OneIdEnvironment environment) {
        OneIdEnvironment env = environment != null ? environment : OneIdEnvironment.PST;
        OneIdRegistrationProfile profile = new OneIdRegistrationProfile();
        profile.setDeploymentId(deploymentId);
        profile.useEnvironment(env);
        profile.setProvisionalFields(new LinkedHashSet<>(List.of(
                "clientId",
                "issuer",
                "callbackUri",
                "postLogoutRedirectUri",
                "revocationAssertionAudience",
                "activeSigningKeyAlias"
        )));
        return profile;
    }

    /**
     * Moves this profile to an Ontario Health environment: the environment itself and every broker
     * address, assertion audience, gateway origin and co-audience that belongs to it. They change
     * together because a profile that names one environment and holds an address of another sends
     * its users, or its client assertions, to the wrong system.
     *
     * @param target OneIdEnvironment environment whose published addresses replace the present ones
     */
    public void useEnvironment(OneIdEnvironment target) {
        setEnvironment(target);
        setIssuer(target.getPublishedIssuer());
        // Left empty, the address that the environment publishes is read.
        setDiscoveryUrl(null);
        setAuthorizeUrl(target.getDefaultAuthorizeUrl());
        setTokenUrl(target.getDefaultTokenUrl());
        setCanonicalAssertionAudience(target.getCanonicalAssertionAudience());
        setRevocationUrl(target.getDefaultRevocationUrl());
        setRevocationAssertionAudience(target.getCanonicalAssertionAudience());
        setEndSessionUrl(target.getDefaultEndSessionUrl());
        setJwksUrl(target.getDefaultJwksUrl());
        setGatewayBaseOrigin(target.getDefaultGatewayOrigin().orElse(null));
        setAllowedCoAudiences(target.getGatewayOrigins());
    }

    /**
     * Every key alias the profile holds, in use or earlier. Named without {@code get}, because the profile is
     * stored as JSON and this is not a field of it.
     *
     * @return Set&lt;String&gt; aliases, in the order of the settings page
     */
    public Set<String> keyAliases() {
        Set<String> aliases = new LinkedHashSet<>();
        aliases.add(activeSigningKeyAlias);
        aliases.addAll(previousPublicKeyAliases);
        aliases.add(activeDecryptionKeyAlias);
        aliases.addAll(previousDecryptionKeyAliases);
        aliases.add(oidcMtlsKeyAlias);
        aliases.add(gatewayMtlsKeyAlias);
        aliases.removeIf(alias -> alias == null || alias.isBlank());
        return aliases;
    }

    /**
     * Returns an immutable view of a revoked/withdrawn alias purge across signing, decryption, and
     * mTLS key slots. Calling code must advance {@code profile_generation} in the same transaction.
     *
     * @param compromisedAlias String alias to purge immediately from active and overlap key lists
     * @return boolean {@code true} if the alias was present in any key slot and removed
     */
    public boolean withdrawCompromisedKeyAlias(String compromisedAlias) {
        if (compromisedAlias == null || compromisedAlias.isBlank()) {
            return false;
        }
        String target = compromisedAlias.trim();
        boolean removed = false;
        if (target.equals(activeSigningKeyAlias)) {
            activeSigningKeyAlias = null;
            removed = true;
        }
        if (previousPublicKeyAliases.remove(target)) {
            removed = true;
        }
        if (target.equals(activeDecryptionKeyAlias)) {
            activeDecryptionKeyAlias = null;
            removed = true;
        }
        if (previousDecryptionKeyAliases.remove(target)) {
            removed = true;
        }
        if (target.equals(oidcMtlsKeyAlias)) {
            oidcMtlsKeyAlias = null;
            removed = true;
        }
        if (target.equals(gatewayMtlsKeyAlias)) {
            gatewayMtlsKeyAlias = null;
            removed = true;
        }
        return removed;
    }

    public String getClientId() {
        return clientId;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public String getDeploymentId() {
        return deploymentId;
    }

    public void setDeploymentId(String deploymentId) {
        this.deploymentId = deploymentId;
    }

    public OneIdEnvironment getEnvironment() {
        return environment;
    }

    public void setEnvironment(OneIdEnvironment environment) {
        this.environment = environment;
    }

    public String getIssuer() {
        return issuer;
    }

    public void setIssuer(String issuer) {
        this.issuer = issuer;
    }

    public String getDiscoveryUrl() {
        return discoveryUrl;
    }

    public void setDiscoveryUrl(String discoveryUrl) {
        this.discoveryUrl = discoveryUrl;
    }

    public String getJwksUrl() {
        return jwksUrl;
    }

    public void setJwksUrl(String jwksUrl) {
        this.jwksUrl = jwksUrl;
    }

    public String getAuthorizeUrl() {
        return authorizeUrl;
    }

    public void setAuthorizeUrl(String authorizeUrl) {
        this.authorizeUrl = authorizeUrl;
    }

    public String getTokenUrl() {
        return tokenUrl;
    }

    public void setTokenUrl(String tokenUrl) {
        this.tokenUrl = tokenUrl;
    }

    public String getRevocationUrl() {
        return revocationUrl;
    }

    public void setRevocationUrl(String revocationUrl) {
        this.revocationUrl = revocationUrl;
    }

    public String getEndSessionUrl() {
        return endSessionUrl;
    }

    public void setEndSessionUrl(String endSessionUrl) {
        this.endSessionUrl = endSessionUrl;
    }

    public String getCallbackUri() {
        return callbackUri;
    }

    public void setCallbackUri(String callbackUri) {
        this.callbackUri = callbackUri;
    }

    public String getPostLogoutRedirectUri() {
        return postLogoutRedirectUri;
    }

    public void setPostLogoutRedirectUri(String postLogoutRedirectUri) {
        this.postLogoutRedirectUri = postLogoutRedirectUri;
    }

    public boolean isInboundBackchannelLogoutEnabled() {
        return inboundBackchannelLogoutEnabled;
    }

    public void setInboundBackchannelLogoutEnabled(boolean inboundBackchannelLogoutEnabled) {
        this.inboundBackchannelLogoutEnabled = inboundBackchannelLogoutEnabled;
    }

    public boolean isIncludeStateInEndSession() {
        return includeStateInEndSession;
    }

    public void setIncludeStateInEndSession(boolean includeStateInEndSession) {
        this.includeStateInEndSession = includeStateInEndSession;
    }

    public String getCanonicalAssertionAudience() {
        return canonicalAssertionAudience;
    }

    public void setCanonicalAssertionAudience(String canonicalAssertionAudience) {
        this.canonicalAssertionAudience = canonicalAssertionAudience;
    }

    public String getRevocationAssertionAudience() {
        return revocationAssertionAudience;
    }

    public void setRevocationAssertionAudience(String revocationAssertionAudience) {
        this.revocationAssertionAudience = revocationAssertionAudience;
    }

    public OneIdResponseMode getResponseMode() {
        return responseMode;
    }

    public void setResponseMode(OneIdResponseMode responseMode) {
        this.responseMode = responseMode;
    }

    public List<String> getApprovedIdentityScopes() {
        return Collections.unmodifiableList(approvedIdentityScopes);
    }

    public void setApprovedIdentityScopes(List<String> approvedIdentityScopes) {
        this.approvedIdentityScopes = approvedIdentityScopes == null
                ? new ArrayList<>() : new ArrayList<>(approvedIdentityScopes);
    }

    public List<String> getApprovedGatewayScopes() {
        return Collections.unmodifiableList(approvedGatewayScopes);
    }

    public void setApprovedGatewayScopes(List<String> approvedGatewayScopes) {
        this.approvedGatewayScopes = approvedGatewayScopes == null
                ? new ArrayList<>() : new ArrayList<>(approvedGatewayScopes);
    }

    /**
     * Returns the FHIR resource profile addresses sent as {@code _profile} in the authorisation
     * request, beside the gateway scopes. Ontario Health requires the parameter for a resource
     * that has a profile registered with it.
     *
     * <p>The property is left out of the stored JSON while the list is empty. The stored profile
     * is read strictly, one unknown property making it unreadable, so a profile that does not use
     * this field stays readable by a release that does not know it.</p>
     *
     * @return List&lt;String&gt; unmodifiable list, empty when none is configured
     */
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    public List<String> getApprovedResourceProfiles() {
        return Collections.unmodifiableList(approvedResourceProfiles);
    }

    public void setApprovedResourceProfiles(List<String> approvedResourceProfiles) {
        this.approvedResourceProfiles = approvedResourceProfiles == null
                ? new ArrayList<>() : new ArrayList<>(approvedResourceProfiles);
    }

    public List<String> getAllowedCoAudiences() {
        return Collections.unmodifiableList(allowedCoAudiences);
    }

    public void setAllowedCoAudiences(List<String> allowedCoAudiences) {
        this.allowedCoAudiences = allowedCoAudiences == null
                ? new ArrayList<>() : new ArrayList<>(allowedCoAudiences);
    }

    public OneIdUpstreamIdpPolicy getUpstreamIdpPolicy() {
        return upstreamIdpPolicy;
    }

    public void setUpstreamIdpPolicy(OneIdUpstreamIdpPolicy upstreamIdpPolicy) {
        this.upstreamIdpPolicy = upstreamIdpPolicy;
    }

    public List<String> getAllowedUpstreamIdps() {
        return Collections.unmodifiableList(allowedUpstreamIdps);
    }

    public void setAllowedUpstreamIdps(List<String> allowedUpstreamIdps) {
        this.allowedUpstreamIdps = allowedUpstreamIdps == null
                ? new ArrayList<>() : new ArrayList<>(allowedUpstreamIdps);
    }

    public String getSigningKeystorePath() {
        return signingKeystorePath;
    }

    public void setSigningKeystorePath(String signingKeystorePath) {
        this.signingKeystorePath = signingKeystorePath;
    }

    public String getActiveSigningKeyAlias() {
        return activeSigningKeyAlias;
    }

    public void setActiveSigningKeyAlias(String activeSigningKeyAlias) {
        this.activeSigningKeyAlias = activeSigningKeyAlias;
    }

    public List<String> getPreviousPublicKeyAliases() {
        return Collections.unmodifiableList(previousPublicKeyAliases);
    }

    public void setPreviousPublicKeyAliases(List<String> previousPublicKeyAliases) {
        this.previousPublicKeyAliases = previousPublicKeyAliases == null
                ? new ArrayList<>() : new ArrayList<>(previousPublicKeyAliases);
    }

    public boolean isPublishClientJwks() {
        return publishClientJwks;
    }

    public void setPublishClientJwks(boolean publishClientJwks) {
        this.publishClientJwks = publishClientJwks;
    }

    public OneIdJweMode getJweMode() {
        return jweMode;
    }

    public void setJweMode(OneIdJweMode jweMode) {
        this.jweMode = jweMode;
    }

    public List<String> getAllowedJweAlgs() {
        return Collections.unmodifiableList(allowedJweAlgs);
    }

    public void setAllowedJweAlgs(List<String> allowedJweAlgs) {
        this.allowedJweAlgs = allowedJweAlgs == null ? new ArrayList<>() : new ArrayList<>(allowedJweAlgs);
    }

    public List<String> getAllowedJweEncs() {
        return Collections.unmodifiableList(allowedJweEncs);
    }

    public void setAllowedJweEncs(List<String> allowedJweEncs) {
        this.allowedJweEncs = allowedJweEncs == null ? new ArrayList<>() : new ArrayList<>(allowedJweEncs);
    }

    public String getDecryptionKeystorePath() {
        return decryptionKeystorePath;
    }

    public void setDecryptionKeystorePath(String decryptionKeystorePath) {
        this.decryptionKeystorePath = decryptionKeystorePath;
    }

    public String getActiveDecryptionKeyAlias() {
        return activeDecryptionKeyAlias;
    }

    public void setActiveDecryptionKeyAlias(String activeDecryptionKeyAlias) {
        this.activeDecryptionKeyAlias = activeDecryptionKeyAlias;
    }

    public List<String> getPreviousDecryptionKeyAliases() {
        return Collections.unmodifiableList(previousDecryptionKeyAliases);
    }

    public void setPreviousDecryptionKeyAliases(List<String> previousDecryptionKeyAliases) {
        this.previousDecryptionKeyAliases = previousDecryptionKeyAliases == null
                ? new ArrayList<>() : new ArrayList<>(previousDecryptionKeyAliases);
    }

    public boolean isOidcMtlsEnabled() {
        return oidcMtlsEnabled;
    }

    public void setOidcMtlsEnabled(boolean oidcMtlsEnabled) {
        this.oidcMtlsEnabled = oidcMtlsEnabled;
    }

    public String getOidcMtlsKeystorePath() {
        return oidcMtlsKeystorePath;
    }

    public void setOidcMtlsKeystorePath(String oidcMtlsKeystorePath) {
        this.oidcMtlsKeystorePath = oidcMtlsKeystorePath;
    }

    public String getOidcMtlsKeyAlias() {
        return oidcMtlsKeyAlias;
    }

    public void setOidcMtlsKeyAlias(String oidcMtlsKeyAlias) {
        this.oidcMtlsKeyAlias = oidcMtlsKeyAlias;
    }

    public String getGatewayBaseOrigin() {
        return gatewayBaseOrigin;
    }

    public void setGatewayBaseOrigin(String gatewayBaseOrigin) {
        this.gatewayBaseOrigin = gatewayBaseOrigin;
    }

    public String getGatewayClientId() {
        return gatewayClientId;
    }

    public void setGatewayClientId(String gatewayClientId) {
        this.gatewayClientId = gatewayClientId;
    }

    public String getGatewayMtlsKeystorePath() {
        return gatewayMtlsKeystorePath;
    }

    public void setGatewayMtlsKeystorePath(String gatewayMtlsKeystorePath) {
        this.gatewayMtlsKeystorePath = gatewayMtlsKeystorePath;
    }

    public String getGatewayMtlsKeyAlias() {
        return gatewayMtlsKeyAlias;
    }

    public void setGatewayMtlsKeyAlias(String gatewayMtlsKeyAlias) {
        this.gatewayMtlsKeyAlias = gatewayMtlsKeyAlias;
    }

    public Map<String, String> getGatewaySubscribedProductVersions() {
        return Collections.unmodifiableMap(gatewaySubscribedProductVersions);
    }

    public void setGatewaySubscribedProductVersions(Map<String, String> gatewaySubscribedProductVersions) {
        this.gatewaySubscribedProductVersions = gatewaySubscribedProductVersions == null
                ? new LinkedHashMap<>() : new LinkedHashMap<>(gatewaySubscribedProductVersions);
    }

    public int getGatewayConnectTimeoutSeconds() {
        return gatewayConnectTimeoutSeconds;
    }

    public void setGatewayConnectTimeoutSeconds(int gatewayConnectTimeoutSeconds) {
        this.gatewayConnectTimeoutSeconds = gatewayConnectTimeoutSeconds;
    }

    public int getGatewayReadTimeoutSeconds() {
        return gatewayReadTimeoutSeconds;
    }

    public void setGatewayReadTimeoutSeconds(int gatewayReadTimeoutSeconds) {
        this.gatewayReadTimeoutSeconds = gatewayReadTimeoutSeconds;
    }

    public OneIdAuthorityMode getAuthorityMode() {
        return authorityMode;
    }

    public void setAuthorityMode(OneIdAuthorityMode authorityMode) {
        this.authorityMode = authorityMode;
    }

    public OneIdUaoSelectionSource getUaoSelectionSource() {
        return uaoSelectionSource;
    }

    public void setUaoSelectionSource(OneIdUaoSelectionSource uaoSelectionSource) {
        this.uaoSelectionSource = uaoSelectionSource;
    }

    public boolean isAuthTimeTrusted() {
        return authTimeTrusted;
    }

    public void setAuthTimeTrusted(boolean authTimeTrusted) {
        this.authTimeTrusted = authTimeTrusted;
    }

    public int getMaxFreshAuthAgeSeconds() {
        return maxFreshAuthAgeSeconds;
    }

    public void setMaxFreshAuthAgeSeconds(int maxFreshAuthAgeSeconds) {
        this.maxFreshAuthAgeSeconds = maxFreshAuthAgeSeconds;
    }

    public List<String> getPermittedAcrValues() {
        return Collections.unmodifiableList(permittedAcrValues);
    }

    public void setPermittedAcrValues(List<String> permittedAcrValues) {
        this.permittedAcrValues = permittedAcrValues == null
                ? new ArrayList<>() : new ArrayList<>(permittedAcrValues);
    }

    public List<String> getPermittedAmrValues() {
        return Collections.unmodifiableList(permittedAmrValues);
    }

    public void setPermittedAmrValues(List<String> permittedAmrValues) {
        this.permittedAmrValues = permittedAmrValues == null
                ? new ArrayList<>() : new ArrayList<>(permittedAmrValues);
    }

    /**
     * Updates the configured {@code acr} and {@code amr} assurance allowlists when provided.
     * A {@code null} argument leaves the existing list unchanged; an empty list clears it.
     *
     * @param acrValues List&lt;String&gt; replacement {@code acr} allowlist, or {@code null} to keep existing
     * @param amrValues List&lt;String&gt; replacement {@code amr} allowlist, or {@code null} to keep existing
     */
    public void configureAssuranceValues(List<String> acrValues, List<String> amrValues) {
        if (acrValues != null) {
            this.permittedAcrValues = new ArrayList<>(acrValues);
        }
        if (amrValues != null) {
            this.permittedAmrValues = new ArrayList<>(amrValues);
        }
    }

    public OneIdAccessTokenReplayMode getAccessTokenReplayMode() {
        return accessTokenReplayMode;
    }

    public void setAccessTokenReplayMode(OneIdAccessTokenReplayMode accessTokenReplayMode) {
        this.accessTokenReplayMode = accessTokenReplayMode;
    }

    public int getMaxGrantLifetimeSeconds() {
        return maxGrantLifetimeSeconds;
    }

    public void setMaxGrantLifetimeSeconds(int maxGrantLifetimeSeconds) {
        this.maxGrantLifetimeSeconds = maxGrantLifetimeSeconds;
    }

    public int getMaxIdleSeconds() {
        return maxIdleSeconds;
    }

    public void setMaxIdleSeconds(int maxIdleSeconds) {
        this.maxIdleSeconds = maxIdleSeconds;
    }

    public int getClockSkewSeconds() {
        return clockSkewSeconds;
    }

    public void setClockSkewSeconds(int clockSkewSeconds) {
        this.clockSkewSeconds = clockSkewSeconds;
    }

    public Set<String> getProvisionalFields() {
        return Collections.unmodifiableSet(provisionalFields);
    }

    public void setProvisionalFields(Set<String> provisionalFields) {
        this.provisionalFields = provisionalFields == null
                ? new LinkedHashSet<>() : new LinkedHashSet<>(provisionalFields);
    }

    public String getClinicSupportContact() {
        return clinicSupportContact;
    }

    public void setClinicSupportContact(String clinicSupportContact) {
        this.clinicSupportContact = clinicSupportContact;
    }

    public String getOntarioHealthServiceDeskContact() {
        return ontarioHealthServiceDeskContact;
    }

    public void setOntarioHealthServiceDeskContact(String ontarioHealthServiceDeskContact) {
        this.ontarioHealthServiceDeskContact = ontarioHealthServiceDeskContact;
    }
}
