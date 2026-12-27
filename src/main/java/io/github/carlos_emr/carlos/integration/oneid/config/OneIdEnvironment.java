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

import java.util.List;
import java.util.Optional;

/**
 * Official Ontario Health ONE ID OIDC and ONE Access Provider Gateway environment definitions
 * (OIDC Specification v1.6.0 §9.7 / Appendix F and Gateway Transport Specification v1.1.0 §8.0).
 *
 * <p>Only {@link #PROD} and {@link #PST} origins are permitted by default trust roots.
 * Non-production {@link #PPE}, {@link #QA}, and {@link #DEV} origins require explicit
 * server-owned configuration opt-in.</p>
 *
 * @since 2026-12-05
 */
public enum OneIdEnvironment {

    PROD(
            true,
            "https://login.oneidfederation.ehealthontario.ca",
            "https://login.oneidfederation.ehealthontario.ca/oidc/authorize",
            "https://login.oneidfederation.ehealthontario.ca/oidc/access_token",
            "https://login.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaasoidc/access_token",
            "https://login.oneidfederation.ehealthontario.ca/oidc/oauth2/token/revoke",
            "https://login.oneidfederation.ehealthontario.ca/oidc/connect/endSession",
            "https://login.oneidfederation.ehealthontario.ca/oidc/connect/jwk_uri",
            "https://provider.ontariohealth.ca",
            "https://provider.ehealthontario.ca"
    ),
    PST(
            true,
            "https://login.pst.oneidfederation.ehealthontario.ca",
            "https://login.pst.oneidfederation.ehealthontario.ca/oidc/authorize",
            "https://login.pst.oneidfederation.ehealthontario.ca/oidc/access_token",
            "https://login.pst.oneidfederation.ehealthontario.ca/sso/oauth2/realms/root/realms/idaaspstoidc/access_token",
            "https://login.pst.oneidfederation.ehealthontario.ca/oidc/oauth2/token/revoke",
            "https://login.pst.oneidfederation.ehealthontario.ca/oidc/connect/endSession",
            "https://login.pst.oneidfederation.ehealthontario.ca/oidc/connect/jwk_uri",
            "https://provider.pst.ontariohealth.ca",
            "https://provider.pst.ehealthontario.ca"
    ),
    PPE(
            false,
            "https://login.ppe.oneidfederation.ehealthontario.ca:3443",
            "https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/authorize",
            "https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/access_token",
            "https://login.ppe.oneidfederation.ehealthontario.ca:3443/sso/oauth2/realms/root/realms/idaasppeoidc/access_token",
            "https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/oauth2/token/revoke",
            "https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/connect/endSession",
            "https://login.ppe.oneidfederation.ehealthontario.ca:3443/oidc/connect/jwk_uri",
            null,
            null
    ),
    QA(
            false,
            "https://login.qa.oneidfederation.ehealthontario.ca:2443",
            "https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/authorize",
            "https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/access_token",
            "https://login.qa.oneidfederation.ehealthontario.ca:2443/sso/oauth2/realms/root/realms/idaasqaoidc/access_token",
            "https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/oauth2/token/revoke",
            "https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/connect/endSession",
            "https://login.qa.oneidfederation.ehealthontario.ca:2443/oidc/connect/jwk_uri",
            null,
            null
    ),
    DEV(
            false,
            "https://login.dev.oneidfederation.ehealthontario.ca:1443",
            "https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/authorize",
            "https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/access_token",
            "https://login.dev.oneidfederation.ehealthontario.ca:1443/sso/oauth2/realms/root/realms/idaasdevoidc/access_token",
            "https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/oauth2/token/revoke",
            "https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/connect/endSession",
            "https://login.dev.oneidfederation.ehealthontario.ca:1443/oidc/connect/jwk_uri",
            null,
            null
    );

    private static final String ACCESS_TOKEN_PATH = "/access_token";

    private final boolean defaultAllowed;
    private final String oidcOrigin;
    private final String defaultAuthorizeUrl;
    private final String defaultTokenUrl;
    private final String canonicalAssertionAudience;
    private final String defaultRevocationUrl;
    private final String defaultEndSessionUrl;
    private final String defaultJwksUrl;
    private final String defaultGatewayOrigin;
    private final String earlierGatewayOrigin;

    OneIdEnvironment(
            boolean defaultAllowed,
            String oidcOrigin,
            String defaultAuthorizeUrl,
            String defaultTokenUrl,
            String canonicalAssertionAudience,
            String defaultRevocationUrl,
            String defaultEndSessionUrl,
            String defaultJwksUrl,
            String defaultGatewayOrigin,
            String earlierGatewayOrigin) {
        this.defaultAllowed = defaultAllowed;
        this.oidcOrigin = oidcOrigin;
        this.defaultAuthorizeUrl = defaultAuthorizeUrl;
        this.defaultTokenUrl = defaultTokenUrl;
        this.canonicalAssertionAudience = canonicalAssertionAudience;
        this.defaultRevocationUrl = defaultRevocationUrl;
        this.defaultEndSessionUrl = defaultEndSessionUrl;
        this.defaultJwksUrl = defaultJwksUrl;
        this.defaultGatewayOrigin = defaultGatewayOrigin;
        this.earlierGatewayOrigin = earlierGatewayOrigin;
    }

    /**
     * Returns whether this environment's origins are permitted by default trust roots.
     *
     * @return boolean {@code true} only for {@link #PROD} and {@link #PST}
     */
    public boolean isDefaultAllowed() {
        return defaultAllowed;
    }

    /**
     * Returns the canonical OIDC broker HTTPS origin.
     *
     * @return String OIDC origin
     */
    public String getOidcOrigin() {
        return oidcOrigin;
    }

    /**
     * Returns the issuer the broker publishes for this environment and puts into {@code iss}. It
     * carries the realm path, so it is not the origin; Appendix F builds the assertion audience
     * from it by adding {@code /access_token}.
     *
     * @return String published issuer URI, without a trailing slash
     */
    public String getPublishedIssuer() {
        return canonicalAssertionAudience.substring(
                0, canonicalAssertionAudience.length() - ACCESS_TOKEN_PATH.length());
    }

    /**
     * Returns the address of the metadata document the broker publishes for this environment (§5.2).
     *
     * @return String discovery document URL
     */
    public String getDefaultDiscoveryUrl() {
        return oidcOrigin + "/oidc/.well-known/openid-configuration";
    }

    /**
     * Returns whether a value is the bare origin of one of the brokers, which is never an issuer.
     *
     * @param issuer String issuer to look at, may be {@code null}
     * @return boolean {@code true} for a broker origin without a path
     */
    public static boolean isBareBrokerOrigin(String issuer) {
        for (OneIdEnvironment environment : values()) {
            if (environment.oidcOrigin.equals(issuer) || (environment.oidcOrigin + "/").equals(issuer)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns the normative §9.7 authorize endpoint URL.
     *
     * @return String authorize URL
     */
    public String getDefaultAuthorizeUrl() {
        return defaultAuthorizeUrl;
    }

    /**
     * Returns the normative §9.7 token endpoint URL.
     *
     * @return String token URL
     */
    public String getDefaultTokenUrl() {
        return defaultTokenUrl;
    }

    /**
     * Returns the normative Appendix F {@code private_key_jwt} {@code aud} URI.
     *
     * @return String canonical RFC 7523 assertion audience
     */
    public String getCanonicalAssertionAudience() {
        return canonicalAssertionAudience;
    }

    /**
     * Returns the normative RFC 7009 token revocation endpoint URL.
     *
     * @return String revocation URL
     */
    public String getDefaultRevocationUrl() {
        return defaultRevocationUrl;
    }

    /**
     * Returns the normative §5.4 RP-initiated end-session endpoint URL.
     *
     * @return String end-session URL
     */
    public String getDefaultEndSessionUrl() {
        return defaultEndSessionUrl;
    }

    /**
     * Returns the default broker JWKS URI.
     *
     * @return String JWKS URL
     */
    public String getDefaultJwksUrl() {
        return defaultJwksUrl;
    }

    /**
     * Returns the default ONE Access Provider Gateway base origin if standardized for this environment.
     *
     * @return Optional&lt;String&gt; gateway origin (present for {@link #PROD} and {@link #PST})
     */
    public Optional<String> getDefaultGatewayOrigin() {
        return Optional.ofNullable(defaultGatewayOrigin);
    }

    /**
     * Returns every name of this environment's gateway: the published origin, then the one that version
     * 1.0 of the gateway specification gave it. Clinics have stored the earlier name, and the sample
     * tokens of the OIDC specification v1.6.0 still carry it as audience.
     *
     * @return List&lt;String&gt; gateway origins, empty where none is standardized
     */
    public List<String> getGatewayOrigins() {
        return defaultGatewayOrigin == null ? List.of() : List.of(defaultGatewayOrigin, earlierGatewayOrigin);
    }

    /**
     * Returns every name the gateway at an address has, so that it is known under each of them.
     *
     * @param gatewayAddress String configured gateway address, may be {@code null}
     * @return List&lt;String&gt; both names of an Ontario Health gateway, otherwise the canonical origin of
     *         the address, or an empty list when it is not an HTTPS address
     */
    public static List<String> gatewayNames(String gatewayAddress) {
        String origin;
        try {
            origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(gatewayAddress);
        } catch (IllegalArgumentException e) {
            return List.of();
        }
        for (OneIdEnvironment environment : values()) {
            if (environment.getGatewayOrigins().contains(origin)) {
                return environment.getGatewayOrigins();
            }
        }
        return List.of(origin);
    }
}
