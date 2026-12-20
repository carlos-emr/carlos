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

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.security.SecureRandom;
import java.security.interfaces.RSAPrivateKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Signs single-use RFC 7523 {@code private_key_jwt} RS256 client assertions for Ontario ONE ID
 * token exchange and RFC 7009 token revocation requests.
 *
 * <p>Per Ontario Health OIDC Spec Appendix F, the assertion {@code aud} is set to the registration's
 * canonical assertion audience URI independently from the wire {@code tokenUrl}, with integer
 * {@code iat}, {@code exp = iat + 60}, {@code iss = sub = clientId}, explicit {@code kid}, and a
 * fresh 32-byte CSPRNG {@code jti} per invocation.</p>
 *
 * @since 2026-12-05
 */
public class OneIdClientAssertionSigner {

    /** Assertion lifetime in seconds (OIDC Spec §4.2 / RFC 7523 short-lived client assertion). */
    public static final long ASSERTION_LIFETIME_SECONDS = 60L;

    /** Standard RFC 7523 client assertion type parameter value. */
    public static final String CLIENT_ASSERTION_TYPE_JWT_BEARER =
            "urn:ietf:params:oauth:client-assertion-type:jwt-bearer";

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat LOWER_HEX = HexFormat.of();

    private final Clock clock;

    /**
     * Constructs a signer using the supplied UTC clock.
     *
     * @param clock Clock injectable UTC clock
     */
    public OneIdClientAssertionSigner(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Signs a fresh single-use RS256 client assertion JWT.
     *
     * @param clientId           String registered per-instance OIDC {@code clientId}
     * @param assertionAudience  String canonical Appendix F {@code aud} URI (token or revocation audience)
     * @param keyId              String signing key alias published as JOSE {@code kid}
     * @param signingPrivateKey  RSAPrivateKey RSA signing key (&gt;= 2048 bits)
     * @return String compact-serialized RS256 signed JWT
     */
    public String signAssertion(
            String clientId,
            String assertionAudience,
            String keyId,
            RSAPrivateKey signingPrivateKey) {
        if (clientId == null || clientId.isBlank()) {
            throw new IllegalArgumentException("clientId must not be blank");
        }
        if (assertionAudience == null || assertionAudience.isBlank()) {
            throw new IllegalArgumentException("assertionAudience must not be blank");
        }
        if (keyId == null || keyId.isBlank()) {
            throw new IllegalArgumentException("keyId (kid) must not be blank");
        }
        Objects.requireNonNull(signingPrivateKey, "signingPrivateKey");
        if (signingPrivateKey.getModulus().bitLength() < OneIdKeystoreAccess.MIN_RSA_KEY_BITS) {
            throw new IllegalArgumentException(
                    "Client assertion signing key must be at least " + OneIdKeystoreAccess.MIN_RSA_KEY_BITS + " bits");
        }

        long iatEpochSeconds = clock.instant().getEpochSecond();
        long expEpochSeconds = iatEpochSeconds + ASSERTION_LIFETIME_SECONDS;
        byte[] jtiBytes = new byte[32];
        RANDOM.nextBytes(jtiBytes);
        String jti = LOWER_HEX.formatHex(jtiBytes);

        JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(keyId)
                .type(JOSEObjectType.JWT)
                .build();

        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(clientId)
                .subject(clientId)
                .audience(assertionAudience)
                .issueTime(Date.from(Instant.ofEpochSecond(iatEpochSeconds)))
                .expirationTime(Date.from(Instant.ofEpochSecond(expEpochSeconds)))
                .jwtID(jti)
                .build();

        SignedJWT jwt = new SignedJWT(header, claims);
        try {
            jwt.sign(new RSASSASigner(signingPrivateKey));
            return jwt.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Failed signing ONE ID private_key_jwt assertion", e);
        }
    }
}
