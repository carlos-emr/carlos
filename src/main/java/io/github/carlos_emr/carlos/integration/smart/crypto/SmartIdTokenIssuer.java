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
package io.github.carlos_emr.carlos.integration.smart.crypto;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.JWSSigner;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.dao.SmartSigningKeyDao;
import io.github.carlos_emr.carlos.integration.smart.model.SmartSigningKey;
import java.time.Instant;
import java.util.Date;
import java.util.Objects;
import java.util.UUID;

/**
 * Signs SMART-on-FHIR v2.0 OpenID Connect {@code id_token} JWTs using the server's active encrypted
 * signing key.
 *
 * @since 2026-12-21
 */
public class SmartIdTokenIssuer {

    private final SmartSigningKeyDao signingKeyDao;
    private final SmartKeyEnvelopeService envelopeService;

    /**
     * Constructs the OIDC {@code id_token} issuer.
     *
     * @param signingKeyDao   SmartSigningKeyDao server signing-key DAO
     * @param envelopeService SmartKeyEnvelopeService AES-GCM envelope service
     */
    public SmartIdTokenIssuer(SmartSigningKeyDao signingKeyDao, SmartKeyEnvelopeService envelopeService) {
        this.signingKeyDao = Objects.requireNonNull(signingKeyDao, "signingKeyDao");
        this.envelopeService = Objects.requireNonNull(envelopeService, "envelopeService");
    }

    /**
     * Refuses the request while no identity token could be signed, so that a launch does not fail only at
     * its last step.
     *
     * @throws SmartProtocolException 503 when there is no signing key or it cannot be read
     */
    public void requireSigningKey() {
        readPrivateKey(currentKey());
    }

    private SmartSigningKey currentKey() {
        return signingKeyDao.findPrimaryActiveKey()
                .filter(k -> k.isActive() && k.getRetiredAt() == null)
                .orElseThrow(() -> new SmartProtocolException(
                        503, "temporarily_unavailable", "No active SMART signing key configured"));
    }

    private JWK readPrivateKey(SmartSigningKey key) {
        try {
            return envelopeService.decryptPrivateJwk(key);
        } catch (IllegalStateException unreadable) {
            throw new SmartProtocolException(
                    503, "temporarily_unavailable", "The SMART signing key cannot be read");
        }
    }

    /**
     * Signs an OIDC {@code id_token} carrying {@code iss}, {@code sub}, {@code aud}, {@code iat},
     * {@code exp}, {@code jti} and, where they apply, {@code fhirUser} and {@code nonce}.
     *
     * @param issuerUrl  String canonical {@code <baseUrl>/fhir/r4} issuer URL
     * @param clientId   String registered SMART client identifier
     * @param providerNo String CARLOS practitioner provider number
     * @param fhirUser   boolean whether the {@code fhirUser} scope was granted
     * @param nonce      String nonce of the authorization request, or null when it had none
     * @param issuedAt   Instant token issue timestamp
     * @param expiresAt  Instant token expiration timestamp
     * @return String compact signed JWS {@code id_token}
     */
    public String issueIdToken(
            String issuerUrl,
            String clientId,
            String providerNo,
            boolean fhirUser,
            String nonce,
            Instant issuedAt,
            Instant expiresAt) {
        SmartSigningKey activeKey = currentKey();
        JWK privateJwk = readPrivateKey(activeKey);

        JWSAlgorithm alg;
        JWSSigner signer;
        try {
            if (privateJwk instanceof ECKey ecKey) {
                alg = JWSAlgorithm.ES384;
                signer = new ECDSASigner(ecKey);
            } else if (privateJwk instanceof RSAKey rsaKey) {
                alg = "RS256".equals(activeKey.getAlgorithm()) ? JWSAlgorithm.RS256 : JWSAlgorithm.RS384;
                signer = new RSASSASigner(rsaKey);
            } else {
                throw new SmartProtocolException(500, "server_error", "Unsupported signing key type");
            }
        } catch (JOSEException e) {
            throw new SmartProtocolException(500, "server_error", "Failed to initialize JWS signer");
        }

        String normalizedIssuer = issuerUrl.endsWith("/")
                ? issuerUrl.substring(0, issuerUrl.length() - 1)
                : issuerUrl;

        JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                .issuer(normalizedIssuer)
                .subject("practitioner:" + providerNo)
                .audience(clientId)
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .jwtID(UUID.randomUUID().toString());
        if (fhirUser) {
            claims.claim("fhirUser", normalizedIssuer + "/Practitioner/" + providerNo);
        }
        if (nonce != null) {
            claims.claim("nonce", nonce);
        }

        SignedJWT signedJwt = new SignedJWT(
                new JWSHeader.Builder(alg).keyID(activeKey.getKid()).build(),
                claims.build());
        try {
            signedJwt.sign(signer);
            return signedJwt.serialize();
        } catch (JOSEException e) {
            throw new SmartProtocolException(500, "server_error", "Failed to sign SMART id_token");
        }
    }
}
