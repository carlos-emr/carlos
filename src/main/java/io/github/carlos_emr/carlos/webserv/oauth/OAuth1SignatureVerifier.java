/**
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (c) 2025. Magenta Health. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
/**
 * File: OAuth1SignatureVerifier.java
 *
 * Purpose:
 *   Abstraction for server-side verification of OAuth 1.0a request signatures.
 *   Provides a high-level contract for authenticating signed requests and
 *   resolving the associated provider.
 *
 * Responsibilities:
 *   • Verify an incoming request’s signature against the consumer key/secret
 *     and (if present) token secret.
 *   • Enforce anti-replay protections via timestamp/nonce validation.
 *   • Refuse a request whose signature, method, timestamp, nonce or token is
 *     missing, unsupported, stale or does not verify with
 *     IllegalArgumentException (its message is for server-side logs only), and
 *     a replayed nonce or unusable protocol value with OAuth1Exception, as the
 *     verifySignature contract below states.
 *   • Provide a lookup from access token → providerNo for downstream use.
 *
 * Context / Why Added:
 *   Defines the SPI for OAuth verification. Part of the CXF → ScribeJava
 *   migration to make verification explicit and testable.
 *
 * Notes:
 *   • Implementations must use constant-time comparison to prevent timing leaks.
 *   • Only HMAC-SHA1 and HMAC-SHA256 are accepted; PLAINTEXT and RSA-SHA1 are refused.
 *   • ProviderNo resolution is implementation-specific via token storage.
 */

package io.github.carlos_emr.carlos.webserv.oauth;

import jakarta.servlet.http.HttpServletRequest;
import io.github.carlos_emr.carlos.login.AppOAuth1Config;

public interface OAuth1SignatureVerifier {

    /**
     * Verifies the request's OAuth 1.0a signature for the given leg of the flow and consumes its nonce.
     *
     * <p>The leg comes from the endpoint the caller serves, never from the request: it selects the token
     * secret in the signing key. {@link OAuth1Leg#INITIATE} signs with the consumer secret alone;
     * {@link OAuth1Leg#ACCESS_TOKEN} requires an unexpired request token issued to {@code cfg}'s consumer;
     * {@link OAuth1Leg#RESOURCE} requires an unexpired access token issued to {@code cfg}'s consumer.
     *
     * @param req the incoming request
     * @param cfg the registered consumer's key and secret (looked up from the request's consumer key)
     * @param leg the step of the flow the calling endpoint serves; never {@code null}
     * @return the request's {@code oauth_token} ({@code null} or ignored for {@link OAuth1Leg#INITIATE})
     * @throws IllegalArgumentException when the signature, its method, the timestamp, the nonce or the
     *         token is missing, unsupported or does not verify; the message names the reason for
     *         server-side logs and must not be returned to the client
     * @throws OAuth1Exception when the nonce is replayed or a protocol value is unusable
     */
    String verifySignature(HttpServletRequest req, AppOAuth1Config cfg, OAuth1Leg leg);

    String getProviderNo(String token);
}
