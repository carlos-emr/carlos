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
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;

import javax.net.ssl.SSLContext;
import java.security.interfaces.RSAPrivateKey;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Exchanges a single-use OIDC authorization {@code code} + PKCE {@code code_verifier} using an
 * RS256 {@code private_key_jwt} client assertion at the broker's pinned {@code tokenUrl}.
 *
 * <p>Enforces the ambiguous socket-timeout non-retry rule: once request bytes may have left for
 * {@code tokenUrl}, any socket timeout or connection reset returns
 * {@link ExchangeStatus#EXCHANGE_UNKNOWN} with zero automatic retries so a single-use authorization
 * code is never replayed.</p>
 *
 * @since 2026-12-05
 */
public class OneIdTokenExchangeClient {

    /** Maximum accepted {@code expires_in} duration in seconds (24 hours defensive bound). */
    public static final long MAX_EXPIRES_IN_SECONDS = 86_400L;

    private final OneIdPinnedHttpsTransport transport;
    private final OneIdClientAssertionSigner assertionSigner;

    /**
     * Outcome status of a token exchange call.
     */
    public enum ExchangeStatus {
        /** Broker returned exact HTTP 200 application/json with valid token response fields. */
        SUCCESS,
        /** Broker returned a deterministic error response or invalid response payload. */
        REJECTED,
        /** Request never reached the wire (local concurrency busy, pre-send validation/TLS error). */
        FAILED_BEFORE_SEND,
        /** Socket timeout or reset after request bytes left; attempt MUST transition to EXCHANGE_UNKNOWN. */
        EXCHANGE_UNKNOWN
    }

    /**
     * Typed token exchange response; {@link #toString()} never exposes token strings.
     *
     * @param status              ExchangeStatus outcome classification
     * @param httpStatus          Integer HTTP status code if a response was received
     * @param mappedErrorCode     String allowlisted catalog code if broker returned an error
     * @param rawIdToken          String exact outer wire {@code id_token} (JWE or JWS); null on rejection
     * @param rawAccessToken      String exact wire {@code access_token}; null on rejection
     * @param rawRefreshToken     String optional unsolicited {@code refresh_token}; null on rejection
     * @param expiresInSeconds    long positive bounded {@code expires_in}
     * @param grantedScopes       Set&lt;String&gt; validated granted scope tokens
     * @param diagnosticReason    String internal non-secret reason code
     * @param cleanupAccessToken  String cleanup-only access token preserved on rejected 200 replies
     * @param cleanupRefreshToken String cleanup-only unsolicited refresh token preserved on rejected 200 replies
     * @param launchParameters    OneIdLaunchParameters the response's toolbar and {@code authzid};
     *                            {@link OneIdLaunchParameters#EMPTY} unless the exchange succeeded
     */
    public record TokenExchangeResult(
            ExchangeStatus status,
            Integer httpStatus,
            String mappedErrorCode,
            String rawIdToken,
            String rawAccessToken,
            String rawRefreshToken,
            long expiresInSeconds,
            Set<String> grantedScopes,
            String diagnosticReason,
            String cleanupAccessToken,
            String cleanupRefreshToken,
            OneIdLaunchParameters launchParameters) {

        public TokenExchangeResult {
            grantedScopes = grantedScopes == null
                    ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(grantedScopes));
            launchParameters = launchParameters == null ? OneIdLaunchParameters.EMPTY : launchParameters;
        }

        /**
         * The 11-argument form from before launch parameters were kept: carries none.
         */
        public TokenExchangeResult(
                ExchangeStatus status,
                Integer httpStatus,
                String mappedErrorCode,
                String rawIdToken,
                String rawAccessToken,
                String rawRefreshToken,
                long expiresInSeconds,
                Set<String> grantedScopes,
                String diagnosticReason,
                String cleanupAccessToken,
                String cleanupRefreshToken) {
            this(status, httpStatus, mappedErrorCode, rawIdToken, rawAccessToken, rawRefreshToken,
                    expiresInSeconds, grantedScopes, diagnosticReason, cleanupAccessToken, cleanupRefreshToken,
                    OneIdLaunchParameters.EMPTY);
        }

        /**
         * Backward-compatible 9-argument constructor populating cleanup fields from accepted tokens.
         */
        public TokenExchangeResult(
                ExchangeStatus status,
                Integer httpStatus,
                String mappedErrorCode,
                String rawIdToken,
                String rawAccessToken,
                String rawRefreshToken,
                long expiresInSeconds,
                Set<String> grantedScopes,
                String diagnosticReason) {
            this(status, httpStatus, mappedErrorCode, rawIdToken, rawAccessToken, rawRefreshToken,
                    expiresInSeconds, grantedScopes, diagnosticReason, rawAccessToken, rawRefreshToken);
        }

        @Override
        public String toString() {
            return "TokenExchangeResult[status=" + status
                    + ", httpStatus=" + httpStatus
                    + ", mappedErrorCode=" + mappedErrorCode
                    + ", hasIdToken=" + (rawIdToken != null)
                    + ", hasAccessToken=" + (rawAccessToken != null)
                    + ", hasRefreshToken=" + (rawRefreshToken != null)
                    + ", hasCleanupTokens=" + (cleanupAccessToken != null || cleanupRefreshToken != null)
                    + ", expiresInSeconds=" + expiresInSeconds
                    + ", diagnosticReason=" + diagnosticReason
                    + ", launchParameters=" + launchParameters + "]";
        }
    }

    /**
     * Constructs the token exchange client.
     *
     * @param transport       OneIdPinnedHttpsTransport pinned outbound HTTPS transport
     * @param assertionSigner OneIdClientAssertionSigner RS256 {@code private_key_jwt} signer
     */
    public OneIdTokenExchangeClient(
            OneIdPinnedHttpsTransport transport, OneIdClientAssertionSigner assertionSigner) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.assertionSigner = Objects.requireNonNull(assertionSigner, "assertionSigner");
    }

    /**
     * Executes a single non-retried authorization code exchange.
     *
     * @param profile           OneIdRegistrationProfile active registration profile
     * @param signingKey        RSAPrivateKey private signing key matching {@code activeSigningKeyAlias}
     * @param authorizationCode String single-use authorization code received at callback
     * @param pkceCodeVerifier  String PKCE verifier bound to the authorization attempt
     * @param requestedScopes   Set&lt;String&gt; exact scopes requested at authorization launch
     * @param gatewayEnabled    boolean whether gateway scopes were permitted for this launch
     * @param overrideSsl       SSLContext optional dedicated OIDC mTLS SSL context
     * @return TokenExchangeResult typed outcome without leaking raw tokens in diagnostics
     */
    public TokenExchangeResult exchangeCode(
            OneIdRegistrationProfile profile,
            RSAPrivateKey signingKey,
            String authorizationCode,
            String pkceCodeVerifier,
            Set<String> requestedScopes,
            boolean gatewayEnabled,
            SSLContext overrideSsl) {
        Objects.requireNonNull(profile, "profile");
        Objects.requireNonNull(signingKey, "signingKey");
        if (authorizationCode == null || authorizationCode.isBlank()
                || pkceCodeVerifier == null || pkceCodeVerifier.isBlank()) {
            return rejected(null, null, "MISSING_CODE_OR_VERIFIER", null, null);
        }

        String clientAssertion = assertionSigner.signAssertion(
                profile.getClientId(),
                profile.getCanonicalAssertionAudience(),
                profile.getActiveSigningKeyAlias(),
                signingKey);

        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "authorization_code");
        form.put("code", authorizationCode);
        form.put("redirect_uri", profile.getCallbackUri());
        form.put("client_id", profile.getClientId());
        form.put("code_verifier", pkceCodeVerifier);
        form.put("client_assertion_type", OneIdClientAssertionSigner.CLIENT_ASSERTION_TYPE_JWT_BEARER);
        form.put("client_assertion", clientAssertion);

        OneIdPinnedHttpsTransport.HttpResponseData response;
        try {
            response = transport.postForm(profile.getTokenUrl(), form, overrideSsl, null);
        } catch (OneIdTransportException e) {
            if (e.isRequestMayHaveBeenSent()) {
                return new TokenExchangeResult(
                        ExchangeStatus.EXCHANGE_UNKNOWN, null, null, null, null, null, 0L, Set.of(),
                        "UNKNOWN_REMOTE_OUTCOME:" + e.getCategory().name(), null, null);
            }
            return new TokenExchangeResult(
                    ExchangeStatus.FAILED_BEFORE_SEND, null, null, null, null, null, 0L, Set.of(),
                    "PRE_SEND_FAILURE:" + e.getCategory().name(), null, null);
        }

        if (response.statusCode() != 200) {
            String mappedErr = extractAllowlistedError(response);
            return rejected(response.statusCode(), mappedErr, "NON_200_TOKEN_RESPONSE", null, null);
        }
        if (response.contentType() == null
                || !response.contentType().toLowerCase(Locale.ROOT).contains("application/json")) {
            return rejected(response.statusCode(), null, "INVALID_CONTENT_TYPE", null, null);
        }

        JsonNode root;
        try {
            root = OneIdStrictJsonReader.parseStrictObject(
                    response.bodyBytes(), OneIdStrictJsonReader.MAX_OIDC_PAYLOAD_BYTES);
        } catch (IllegalArgumentException e) {
            return rejected(response.statusCode(), null, "INVALID_OR_DUPLICATE_JSON", null, null);
        }

        // Capture returned access_token and any unsolicited refresh_token BEFORE response validation
        // so rejected HTTP 200 responses still hand off issued credentials for DC_GR_14 revocation.
        String accessToken = textOrNull(root, "access_token");
        String unsolicitedRefreshToken = textOrNull(root, "refresh_token");

        if (root.has("error") && !root.get("error").isNull()) {
            OneIdErrorCatalog.MappedError mapped = OneIdErrorCatalog.mapBrokerError(root.get("error").asText());
            return rejected(response.statusCode(), mapped.allowlistedCode(), "BROKER_ERROR_IN_200_BODY",
                    accessToken, unsolicitedRefreshToken);
        }

        String idToken = textOrNull(root, "id_token");
        String tokenType = textOrNull(root, "token_type");
        if (idToken == null || accessToken == null) {
            return rejected(response.statusCode(), null, "MISSING_REQUIRED_TOKENS",
                    accessToken, unsolicitedRefreshToken);
        }
        if (tokenType == null || !"bearer".equals(tokenType.trim().toLowerCase(Locale.ROOT))) {
            return rejected(response.statusCode(), null, "INVALID_TOKEN_TYPE",
                    accessToken, unsolicitedRefreshToken);
        }

        JsonNode expiresInNode = root.get("expires_in");
        if (expiresInNode == null || !expiresInNode.isIntegralNumber() || !expiresInNode.canConvertToLong()) {
            return rejected(response.statusCode(), null, "MISSING_OR_NON_INTEGER_EXPIRES_IN",
                    accessToken, unsolicitedRefreshToken);
        }
        long expiresIn = expiresInNode.longValue();
        if (expiresIn <= 0L || expiresIn > MAX_EXPIRES_IN_SECONDS) {
            return rejected(response.statusCode(), null, "OUT_OF_RANGE_EXPIRES_IN",
                    accessToken, unsolicitedRefreshToken);
        }

        Set<String> allowedScopes = new LinkedHashSet<>(profile.getApprovedIdentityScopes());
        if (gatewayEnabled) {
            allowedScopes.addAll(profile.getApprovedGatewayScopes());
        }
        Set<String> grantedScopes;
        if (root.has("scope") && !root.get("scope").isNull()) {
            JsonNode scopeNode = root.get("scope");
            if (!scopeNode.isTextual() || scopeNode.asText().isBlank()) {
                return rejected(response.statusCode(), null, "MALFORMED_SCOPE_CLAIM",
                        accessToken, unsolicitedRefreshToken);
            }
            grantedScopes = parseSpaceDelimitedScopes(scopeNode.asText());
            if (grantedScopes.isEmpty()
                    || !allowedScopes.containsAll(grantedScopes)
                    || (requestedScopes != null && !requestedScopes.isEmpty()
                    && !requestedScopes.containsAll(grantedScopes))) {
                return rejected(response.statusCode(), null, "SCOPE_NOT_SUBSET_OF_REQUESTED_AND_REGISTERED",
                        accessToken, unsolicitedRefreshToken);
            }
        } else {
            Set<String> inherited = requestedScopes != null && !requestedScopes.isEmpty()
                    ? new LinkedHashSet<>(requestedScopes)
                    : Set.of("openid");
            if (!allowedScopes.containsAll(inherited)) {
                return rejected(response.statusCode(), null, "INHERITED_SCOPE_NOT_APPROVED_FOR_PROFILE",
                        accessToken, unsolicitedRefreshToken);
            }
            grantedScopes = inherited;
        }

        // Read last, and never a reason to reject: both members are optional, and a sign-in must
        // not fail because an address list could not be read. What is missing is reported when a
        // provincial service asks for it.
        OneIdLaunchParameters launchParameters = new OneIdLaunchParameters(
                OneIdToolbarParser.parse(root.get("toolbar")),
                OneIdToolbarParser.cleanValue(textOrNull(root, "authzid")),
                null);

        return new TokenExchangeResult(
                ExchangeStatus.SUCCESS,
                response.statusCode(),
                null,
                idToken,
                accessToken,
                unsolicitedRefreshToken,
                expiresIn,
                grantedScopes,
                "OK",
                accessToken,
                unsolicitedRefreshToken,
                launchParameters);
    }

    private static TokenExchangeResult rejected(
            Integer httpStatus, String mappedErr, String reason,
            String cleanupAccessToken, String cleanupRefreshToken) {
        return new TokenExchangeResult(
                ExchangeStatus.REJECTED, httpStatus, mappedErr, null, null, null, 0L, Set.of(), reason,
                cleanupAccessToken, cleanupRefreshToken);
    }

    private static String extractAllowlistedError(OneIdPinnedHttpsTransport.HttpResponseData response) {
        if (response.contentType() == null
                || !response.contentType().toLowerCase(Locale.ROOT).contains("application/json")) {
            return null;
        }
        try {
            JsonNode root = OneIdStrictJsonReader.parseStrictObject(
                    response.bodyBytes(), OneIdStrictJsonReader.MAX_OIDC_PAYLOAD_BYTES);
            String raw = textOrNull(root, "error");
            return OneIdErrorCatalog.mapBrokerError(raw).allowlistedCode();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String textOrNull(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || !node.isTextual() || node.asText().isBlank()) {
            return null;
        }
        return node.asText();
    }

    private static Set<String> parseSpaceDelimitedScopes(String raw) {
        Set<String> scopes = new LinkedHashSet<>();
        Arrays.stream(raw.trim().split("\\s+"))
                .filter(s -> !s.isBlank())
                .forEach(scopes::add);
        return scopes;
    }
}
