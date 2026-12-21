/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("unit")
class MobileProofUnitTest extends CarlosUnitTestBase {
    @Test
    void shouldBindProof_toMethodUriTimeKeyAndAccessToken() throws Exception {
        Instant now = Instant.ofEpochSecond(1_800_000_000);
        String uri = "https://clinic.example/carlos/mobile/v1/me";
        var key = new ECKeyGenerator(Curve.P_256).generate();
        String token = MobileProof.random();
        var header = new JWSHeader.Builder(JWSAlgorithm.ES256).type(new JOSEObjectType("dpop+jwt"))
                .jwk(key.toPublicJWK()).build();
        var claims = new JWTClaimsSet.Builder().jwtID("synthetic").issueTime(Date.from(now))
                .claim("htu", uri).claim("htm", "GET").claim("ath", MobileProof.digest(token)).build();
        var jwt = new SignedJWT(header, claims);
        jwt.sign(new ECDSASigner(key));
        String proof = jwt.serialize();
        var accepted = MobileProof.verify(proof, "GET", uri, token, now);
        assertThat(accepted.thumbprint()).isEqualTo(key.computeThumbprint().toString());
        // The changed time is still in the accepted window. Only the signature should fail.
        var changed = new JWTClaimsSet.Builder(claims).issueTime(Date.from(now.minusSeconds(1))).build();
        String altered = jwt.getHeader().toBase64URL() + "." + changed.toPayload().toBase64URL()
                + "." + jwt.getSignature();
        assertThat(assertThrows(MobileError.class, () ->
                MobileProof.verify(altered, "GET", uri, token, now)).code).isEqualTo("invalid_dpop_proof");
        assertThrows(MobileError.class, () -> MobileProof.verify(null, "GET", uri, token, now));
        assertThrows(MobileError.class, () -> MobileProof.verify(proof, "POST", uri, token, now));
        assertThrows(MobileError.class, () -> MobileProof.verify(proof, "GET", uri + "2", token, now));
        assertThrows(MobileError.class, () -> MobileProof.verify(proof, "GET", uri, "other", now));
        assertThrows(MobileError.class, () -> MobileProof.verify(proof, "GET", uri, token, now.plusSeconds(61)));
        assertThrows(MobileError.class, () -> MobileProof.verify(proof, "GET", uri, token, now.minusSeconds(6)));
    }
}
