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
package io.github.carlos_emr.carlos.cleanroom.track2;

import static org.assertj.core.api.Assertions.assertThat;

import ca.uhn.fhir.context.FhirContext;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.integration.fhir.utils.FhirJsonCompatibility;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import java.time.Instant;
import java.util.Date;
import org.hl7.fhir.r4.model.CapabilityStatement;
import org.hl7.fhir.r4.model.Enumerations;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pure black-box characterization tests for Track 2 Batch 11a verifying SMART-on-FHIR v2.0
 * and OntarioMD Contextual Launch platform prerequisites (Nimbus JOSE-JWT ES384 signing,
 * HAPI FHIR R4 CapabilityStatement encoding, and ONE ID return destination contract).
 *
 * @since 2026-12-21
 */
@Tag("unit")
@DisplayName("Track 2 Batch 11a — SMART-on-FHIR v2.0 & Contextual Launch Prerequisites")
class Batch11aCharacterizationTest {

    @Test
    void shouldExposeEconsultResumeDestination_inOneIdReturnDestination() {
        assertThat(OneIdReturnDestination.ECONSULT_RESUME.getApplicationPath()).isEqualTo("/econsult/resume");
    }

    @Test
    void shouldSignAndVerifyEs384Jwt_viaNimbusJoseJwt() throws Exception {
        ECKey jwk = new ECKeyGenerator(Curve.P_384).keyID("fake-smart-kid-1").generate();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("https://emr.example.test/carlos/fhir/r4")
                .subject("fake-provider-100")
                .audience("fake-smart-client")
                .claim("fhirUser", "https://emr.example.test/carlos/fhir/r4/Practitioner/100")
                .expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .build();

        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.ES384).keyID(jwk.getKeyID()).build(),
                claims);
        jwt.sign(new ECDSASigner(jwk));

        SignedJWT parsed = SignedJWT.parse(jwt.serialize());
        assertThat(parsed.verify(new ECDSAVerifier(jwk.toPublicJWK()))).isTrue();
        assertThat(parsed.getJWTClaimsSet().getStringClaim("fhirUser"))
                .isEqualTo("https://emr.example.test/carlos/fhir/r4/Practitioner/100");
    }

    @Test
    void shouldEncodeFhirR4CapabilityStatement_viaFhirJsonCompatibility() {
        FhirContext r4 = FhirContext.forR4();
        CapabilityStatement cs = new CapabilityStatement();
        cs.setStatus(Enumerations.PublicationStatus.ACTIVE);
        cs.setKind(CapabilityStatement.CapabilityStatementKind.INSTANCE);
        cs.setFhirVersion(Enumerations.FHIRVersion._4_0_1);

        String json = FhirJsonCompatibility.encode(r4, cs);
        assertThat(json).contains("CapabilityStatement").contains("4.0.1");
    }
}
