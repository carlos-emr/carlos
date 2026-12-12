/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jwt.SignedJWT;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.text.ParseException;
import java.time.Instant;
import java.util.Base64;

/** Restricted RFC 9449 profile. The caller must reserve replayKey in the shared database. */
record MobileProof(String thumbprint, String replayKey) {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();

    static String random() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return URL.encodeToString(bytes);
    }

    static String digest(String value) {
        try {
            return URL.encodeToString(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static boolean matches(String expected, String actual) {
        return expected != null && actual != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }

    static MobileProof verify(String raw, String method, String uri, String token, Instant now) {
        if (raw == null || raw.length() > 4096) throw invalid(token);
        try {
            var jwt = SignedJWT.parse(raw);
            var header = jwt.getHeader();
            if (!JWSAlgorithm.ES256.equals(header.getAlgorithm()) || header.getType() == null
                    || !"dpop+jwt".equalsIgnoreCase(header.getType().toString())
                    || !(header.getJWK() instanceof ECKey key) || key.isPrivate()
                    || !Curve.P_256.equals(key.getCurve()) || !jwt.verify(new ECDSAVerifier(key))) {
                throw invalid(token);
            }
            var claims = jwt.getJWTClaimsSet();
            String id = claims.getJWTID();
            var issued = claims.getIssueTime();
            if (id == null || id.isBlank() || id.length() > 128 || issued == null
                    || issued.toInstant().isBefore(now.minusSeconds(60))
                    || issued.toInstant().isAfter(now.plusSeconds(5))
                    || !method.equals(claims.getStringClaim("htm")) || !uri.equals(claims.getStringClaim("htu"))
                    || (token != null && !matches(digest(token), claims.getStringClaim("ath")))) {
                throw invalid(token);
            }
            String jkt = key.computeThumbprint().toString();
            return new MobileProof(jkt, digest(jkt + "." + id));
        } catch (ParseException | JOSEException | IllegalArgumentException e) {
            throw invalid(token);
        }
    }

    private static MobileError invalid(String token) {
        return new MobileError(token == null ? 400 : 401, "invalid_dpop_proof");
    }
}
