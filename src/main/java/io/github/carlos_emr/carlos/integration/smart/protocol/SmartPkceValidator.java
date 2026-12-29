/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart.protocol;

import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.crypto.SmartSecretHasher;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * RFC 7636 PKCE {@code S256} validator for SMART-on-FHIR v2.0.
 *
 * @since 2026-12-21
 */
public final class SmartPkceValidator {

    public static final String METHOD_S256 = "S256";

    private static final Pattern CHALLENGE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{43,128}$");
    private static final Pattern VERIFIER_PATTERN = Pattern.compile("^[A-Za-z0-9._~-]{43,128}$");

    private SmartPkceValidator() {
    }

    /**
     * Validates {@code code_challenge} and mandatory {@code code_challenge_method = S256}.
     *
     * @param codeChallenge       String PKCE S256 challenge
     * @param codeChallengeMethod String PKCE method (must equal {@code S256})
     */
    public static void validateChallenge(String codeChallenge, String codeChallengeMethod) {
        if (!METHOD_S256.equals(codeChallengeMethod)) {
            throw new SmartProtocolException(400, "invalid_request", "PKCE S256 code_challenge_method is required");
        }
        if (codeChallenge == null || !CHALLENGE_PATTERN.matcher(codeChallenge).matches()) {
            throw new SmartProtocolException(400, "invalid_request", "Invalid PKCE code_challenge");
        }
    }

    /**
     * Computes {@code BASE64URL(SHA256(ASCII(verifier)))} and compares in constant time against
     * {@code storedChallenge}.
     *
     * @param codeVerifier    String submitted PKCE verifier
     * @param storedChallenge String stored PKCE S256 challenge
     */
    public static void verify(String codeVerifier, String storedChallenge) {
        if (codeVerifier == null || !VERIFIER_PATTERN.matcher(codeVerifier).matches()) {
            throw new SmartProtocolException(400, "invalid_grant", "Invalid PKCE code_verifier");
        }
        if (storedChallenge == null || storedChallenge.isBlank()) {
            throw new SmartProtocolException(400, "invalid_grant", "Missing stored PKCE challenge");
        }
        String computed = computeS256Challenge(codeVerifier);
        if (!SmartSecretHasher.constantTimeEquals(storedChallenge, computed)) {
            throw new SmartProtocolException(400, "invalid_grant", "PKCE code_verifier verification failed");
        }
    }

    /**
     * Computes the RFC 7636 S256 challenge for a given {@code code_verifier}.
     *
     * @param codeVerifier String verifier
     * @return String unpadded Base64URL SHA-256 digest
     */
    public static String computeS256Challenge(String codeVerifier) {
        byte[] digest = SmartSecretHasher.sha256Bytes(codeVerifier.getBytes(StandardCharsets.US_ASCII));
        return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
    }
}
