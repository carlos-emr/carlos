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
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;

import javax.net.ssl.SSLContext;
import java.util.Locale;
import java.util.Objects;

/**
 * Fetches and strictly validates optional OIDC discovery metadata ({@code /.well-known/openid-configuration})
 * through {@link OneIdPinnedHttpsTransport}.
 *
 * <p>Confirms byte-exact {@code issuer == profile.issuer} and verifies every discovered endpoint
 * lies inside {@link OneIdDeploymentTrustRoots#getAllowedOidcOrigins()}.</p>
 *
 * @since 2026-12-05
 */
public class OneIdDiscoveryClient {

    private final OneIdPinnedHttpsTransport transport;
    private final OneIdDeploymentTrustRoots trustRoots;

    /**
     * Constructs a discovery client backed by the pinned HTTPS transport and trust roots.
     *
     * @param transport  OneIdPinnedHttpsTransport pinned outbound transport
     * @param trustRoots OneIdDeploymentTrustRoots immutable server-owned trust roots
     */
    public OneIdDiscoveryClient(
            OneIdPinnedHttpsTransport transport, OneIdDeploymentTrustRoots trustRoots) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
    }

    /** The published issuer is not the one the profile expects, as opposed to metadata that could not be read. */
    public static final class IssuerMismatchException extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        IssuerMismatchException() {
            super("Discovered OIDC issuer does not match profile.issuer byte-for-byte");
        }
    }

    /**
     * Verified OIDC discovery metadata snapshot.
     *
     * @param issuer                String byte-exact issuer URI
     * @param authorizationEndpoint String pinned authorization endpoint URL
     * @param tokenEndpoint         String pinned token endpoint URL
     * @param jwksUri               String pinned JWKS URI
     * @param revocationEndpoint    String optional pinned revocation endpoint URL
     * @param endSessionEndpoint    String optional pinned end-session endpoint URL
     */
    public record DiscoveryMetadata(
            String issuer,
            String authorizationEndpoint,
            String tokenEndpoint,
            String jwksUri,
            String revocationEndpoint,
            String endSessionEndpoint) {
    }

    /**
     * Fetches and validates discovery metadata for the supplied registration profile.
     *
     * @param profile     OneIdRegistrationProfile profile specifying the {@code issuer} to compare and,
     *                    where it is not the environment's own, the {@code discoveryUrl}
     * @param overrideSsl SSLContext optional OIDC mTLS SSL context
     * @return DiscoveryMetadata validated discovery document
     * @throws IssuerMismatchException if the document names another issuer than the profile
     */
    public DiscoveryMetadata fetchAndValidate(OneIdRegistrationProfile profile, SSLContext overrideSsl) {
        Objects.requireNonNull(profile, "profile");
        String discoveryUrl = profile.getDiscoveryUrl();
        if (discoveryUrl == null || discoveryUrl.isBlank()) {
            discoveryUrl = profile.getEnvironment().getDefaultDiscoveryUrl();
        }
        OneIdPinnedHttpsTransport.HttpResponseData response =
                transport.get(discoveryUrl, OneIdPinnedHttpsTransport.Lane.JWKS, overrideSsl, null);
        if (response.statusCode() != 200) {
            throw new IllegalStateException(
                    "OIDC discovery endpoint returned HTTP " + response.statusCode());
        }
        if (response.contentType() == null
                || !response.contentType().toLowerCase(Locale.ROOT).contains("application/json")) {
            throw new IllegalStateException("OIDC discovery endpoint did not return application/json");
        }

        JsonNode root = OneIdStrictJsonReader.parseStrictObject(
                response.bodyBytes(), OneIdStrictJsonReader.MAX_OIDC_PAYLOAD_BYTES);

        String issuer = requireText(root, "issuer");
        if (!OneIdExactBytes.constantTimeEquals(
                OneIdExactBytes.toUtf8Bytes(issuer), profile.getIssuer())) {
            throw new IssuerMismatchException();
        }
        String authz = requirePinnedEndpoint(root, "authorization_endpoint");
        String token = requirePinnedEndpoint(root, "token_endpoint");
        String jwks = requirePinnedEndpoint(root, "jwks_uri");
        String revocation = optionalPinnedEndpoint(root, "revocation_endpoint");
        String endSession = optionalPinnedEndpoint(root, "end_session_endpoint");

        return new DiscoveryMetadata(issuer, authz, token, jwks, revocation, endSession);
    }

    private String requirePinnedEndpoint(JsonNode root, String field) {
        String url = requireText(root, field);
        if (!trustRoots.isAllowedOidcUrl(url)) {
            throw new IllegalStateException(
                    "Discovered OIDC endpoint '" + field + "' is outside server-owned oneid.trust.allowedOrigins");
        }
        return url;
    }

    private String optionalPinnedEndpoint(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isTextual() || node.asText().isBlank()) {
            throw new IllegalStateException("Discovered OIDC endpoint '" + field + "' must be a non-blank string");
        }
        String url = node.asText();
        if (!trustRoots.isAllowedOidcUrl(url)) {
            throw new IllegalStateException(
                    "Discovered OIDC endpoint '" + field + "' is outside server-owned oneid.trust.allowedOrigins");
        }
        return url;
    }

    private static String requireText(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            throw new IllegalStateException("OIDC discovery metadata missing required field: " + field);
        }
        return node.asText();
    }
}
