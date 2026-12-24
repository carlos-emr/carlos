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

import javax.net.ssl.SSLContext;
import java.security.interfaces.RSAPrivateKey;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Executes RFC 7009 token revocation ({@code POST /oidc/oauth2/token/revoke}) authenticated with a
 * fresh RS256 {@code private_key_jwt} assertion bound to the issuing profile's pinned
 * {@code revocationUrl} and {@code revocationAssertionAudience}.
 *
 * <p>Per RFC 7009 §2.2, HTTP {@code 200} (including for already-expired or already-invalid tokens)
 * is classified as {@link RevocationOutcome#ACKNOWLEDGED}, while network timeouts, connection
 * resets, and {@code 5xx} responses return {@link RevocationOutcome#RETRY_SCHEDULED}.</p>
 *
 * @since 2026-12-05
 */
public class OneIdRevocationClient {

    /** Bounded timeout for interactive logout revocation (3 seconds per Stage 7.2). */
    public static final Duration INTERACTIVE_LOGOUT_TIMEOUT = Duration.ofSeconds(3);

    /** Bounded timeout for asynchronous background cleanup queue retries. */
    public static final Duration BACKGROUND_RETRY_TIMEOUT = Duration.ofSeconds(10);

    private final OneIdPinnedHttpsTransport transport;
    private final OneIdClientAssertionSigner assertionSigner;

    /**
     * Outcome classification of an RFC 7009 revocation request.
     */
    public enum RevocationOutcome {
        /** Broker returned HTTP 200 acknowledging revocation (idempotent per RFC 7009). */
        ACKNOWLEDGED,
        /** Transient timeout, network error, or 5xx/429 requiring safe background retry. */
        RETRY_SCHEDULED,
        /** Permanent non-retryable 4xx client/configuration error. */
        PERMANENT_FAILURE
    }

    /**
     * Constructs the RFC 7009 revocation client.
     *
     * @param transport       OneIdPinnedHttpsTransport pinned outbound HTTPS transport
     * @param assertionSigner OneIdClientAssertionSigner RS256 assertion signer
     */
    public OneIdRevocationClient(
            OneIdPinnedHttpsTransport transport, OneIdClientAssertionSigner assertionSigner) {
        this.transport = Objects.requireNonNull(transport, "transport");
        this.assertionSigner = Objects.requireNonNull(assertionSigner, "assertionSigner");
    }

    /**
     * Submits a single RFC 7009 revocation call.
     *
     * @param revocationUrl               String pinned broker revocation endpoint URL
     * @param clientId                    String issuing profile client id
     * @param revocationAssertionAudience String pinned RFC 7523 {@code aud} for revocation endpoint
     * @param signingKeyAlias             String signing key alias ({@code kid})
     * @param signingKey                  RSAPrivateKey private RSA signing key
     * @param token                       String raw access_token or refresh_token to revoke
     * @param tokenTypeHint               String {@code "access_token"} or {@code "refresh_token"}
     * @param timeout                     Duration bounded call timeout
     * @param overrideSsl                 SSLContext optional dedicated OIDC mTLS SSL context
     * @return RevocationOutcome typed revocation status
     */
    public RevocationOutcome revokeToken(
            String revocationUrl,
            String clientId,
            String revocationAssertionAudience,
            String signingKeyAlias,
            RSAPrivateKey signingKey,
            String token,
            String tokenTypeHint,
            Duration timeout,
            SSLContext overrideSsl) {
        if (token == null || token.isBlank()) {
            return RevocationOutcome.ACKNOWLEDGED;
        }
        String assertion = assertionSigner.signAssertion(
                clientId, revocationAssertionAudience, signingKeyAlias, signingKey);

        Map<String, String> form = new LinkedHashMap<>();
        form.put("token", token);
        if (tokenTypeHint != null && !tokenTypeHint.isBlank()) {
            form.put("token_type_hint", tokenTypeHint);
        }
        form.put("client_id", clientId);
        form.put("client_assertion_type", OneIdClientAssertionSigner.CLIENT_ASSERTION_TYPE_JWT_BEARER);
        form.put("client_assertion", assertion);

        try {
            OneIdPinnedHttpsTransport.HttpResponseData response =
                    transport.postForm(revocationUrl, form, overrideSsl, timeout);
            int status = response.statusCode();
            if (status == 200) {
                return RevocationOutcome.ACKNOWLEDGED;
            }
            if (status >= 500 || status == 429 || status == 408) {
                return RevocationOutcome.RETRY_SCHEDULED;
            }
            return RevocationOutcome.PERMANENT_FAILURE;
        } catch (OneIdTransportException e) {
            if (e.getCategory() == OneIdTransportException.Category.ENDPOINT_REJECTED) {
                return RevocationOutcome.PERMANENT_FAILURE;
            }
            return RevocationOutcome.RETRY_SCHEDULED;
        }
    }
}
