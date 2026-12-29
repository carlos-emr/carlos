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
package io.github.carlos_emr.carlos.integration.olis.soap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7InitiatingPerson;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7RequestingHic;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiConsentCodes;
import io.github.carlos_emr.carlos.utility.xml.SoapMediaType;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.TimeZone;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Unit tests for the search period and the delimiter escaping of HL7 queries, SOAP 1.1 XXE/size hardening,
 * SSRF endpoint validation, and mTLS parameter construction.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("OLIS HL7 query builder & SOAP/mTLS Codec")
public class OlisHl7AndSoapUnitTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T15:30:00Z");

    private final OlisHl7QueryBuilder queryBuilder =
            new OlisHl7QueryBuilder(Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

    /** Interface Specification, time stamps: the digits are the clinic's local time and its offset follows them. */
    @ParameterizedTest
    @CsvSource({
            "America/Toronto,  2026-12-17T05:00:00Z, 2026-12-18T04:59:59Z, 20261217000000-0500&20261217235959-0500",
            "America/Toronto,  2026-07-14T04:00:00Z, 2026-07-15T03:59:59Z, 20260714000000-0400&20260714235959-0400",
            "America/Regina,   2026-12-17T06:00:00Z, 2026-12-18T05:59:59Z, 20261217000000-0600&20261217235959-0600"})
    void shouldStateTheClinicsTimeWithItsOffset_forTheSearchPeriod(
            String clinicZone, Instant start, Instant end, String period) {
        OlisHl7QueryRequest req = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01)
                .patientHin("0000000004")
                .patientDob(LocalDate.of(1985, 5, 10))
                .patientSex("F")
                .startTimestamp(start)
                .endTimestamp(end)
                .build();
        TimeZone before = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(clinicZone));
            assertThat(query(req, "FAKE-CTRL-TIME")).contains("|@OBR.22^" + period + "~");
        } finally {
            TimeZone.setDefault(before);
        }
    }

    @Test
    void shouldEscapeHl7DelimitersAndStripControlChars_toPreventSegmentInjection() {
        String malicious = "FAKE|INJECT^COMP~REP\\ESC&SUB\rNTE|1||FORGED";
        String escaped = OlisHl7QueryBuilder.escapeHl7Field(malicious);
        assertThat(escaped).doesNotContain("\r").doesNotContain("\n");
        assertThat(escaped).isEqualTo("FAKE\\F\\INJECT\\S\\COMP\\R\\REP\\E\\ESC\\T\\SUBNTE\\F\\1\\F\\\\F\\FORGED");

        OlisHl7QueryRequest req = OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z02)
                .patientHin("0000000003")
                .placerGroupNumber(malicious)
                .placerGroupAuthority("2.16.840.1.113883.3.59.3:7999")
                .build();
        String er7 = query(req, "FAKE-CTRL-ESC");
        assertThat(er7).doesNotContain("\rNTE|");
        assertThat(er7).contains("FAKE\\F\\INJECT\\S\\COMP");
    }

    @Test
    void shouldRejectInlineConsentOverride_onNonPatientPollingProfiles() {
        assertThatThrownBy(() -> OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                .practitioner("FAKE-MD-1", "MDL")
                .inlineConsentOverride("FAKE-MD-1", "MDL", "Z",
                        PcoiConsentCodes.ConsentBasis.EMERGENCY, "FAKE emergency")
                .build())
                .isInstanceOf(OlisValidationException.class)
                .hasMessageContaining("Z01 and Z02");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "http://olis.ehealthontario.ca/hial",
            "file:///etc/passwd",
            "https://localhost/hial",
            "https://127.0.0.1/hial",
            "https://10.0.0.5/hial",
            "https://169.254.169.254/latest/meta-data",
            "https://192.168.1.10/hial",
            "https://[::1]/hial",
            "https://user:pass@olis.ehealthontario.ca/hial"
    })
    void shouldRejectUnsafeOrNonHttpsSoapEndpoints_failClosed(String badUrl) {
        assertThatThrownBy(() -> OlisSoapEndpointValidator.validateEndpointUrl(badUrl))
                .isInstanceOf(OlisValidationException.class);
    }

    @Test
    void shouldAcceptPublicHttpsSoapEndpoint_whenWellFormed() {
        assertThat(OlisSoapEndpointValidator.validateEndpointUrl("https://olis.pst.ehealthontario.ca/HIAL/OLIS"))
                .hasScheme("https")
                .hasHost("olis.pst.ehealthontario.ca");
    }

    @Test
    void shouldRejectXxeDoctypeAndOversizePayloads_inSoapEnvelopeCodec() {
        String xxePayload = "<?xml version=\"1.0\"?>"
                + "<!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]>"
                + "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soapenv:Body><Payload>&xxe;</Payload></soapenv:Body></soapenv:Envelope>";

        assertThatThrownBy(() -> OlisSoapEnvelopeCodec.parseSoap11Response(
                xxePayload.getBytes(StandardCharsets.UTF_8), 1024 * 1024))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("SOAP_XML_PARSE_ERROR"));

        byte[] oversize = new byte[1024];
        assertThatThrownBy(() -> OlisSoapEnvelopeCodec.parseSoap11Response(oversize, 512))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("SOAP_RESPONSE_TOO_LARGE"));
    }

    @Test
    void shouldDistinguishAnEmptyResponse_fromAFaultWithoutACode() {
        assertThatThrownBy(() -> OlisSoapEnvelopeCodec.parseSoap11Response(new byte[0], 0))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("SOAP_EMPTY_RESPONSE"));

        String faultXml = "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<s:Header/><s:Body><s:Fault><faultstring>FAKE fault text</faultstring>"
                + "</s:Fault></s:Body></s:Envelope>";
        OlisSoapReply fault = OlisSoapEnvelopeCodec.parseSoap11Response(faultXml.getBytes(StandardCharsets.UTF_8), 0);
        assertThat(fault.faultCode()).isEqualTo("SOAP_FAULT");
        assertThat(fault.signedData()).isNull();
    }

    @Test
    void shouldReadASoapFault_withoutItsText() {
        String faultXml = "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soapenv:Body><soapenv:Fault>"
                + "<faultcode>soapenv:Server</faultcode>"
                + "<faultstring>FAKE fault text</faultstring>"
                + "</soapenv:Fault></soapenv:Body></soapenv:Envelope>";
        OlisSoapReply fault = OlisSoapEnvelopeCodec.parseSoap11Response(
                faultXml.getBytes(StandardCharsets.UTF_8), 1024 * 1024);
        assertThat(fault.faultCode()).isEqualTo("Server");
        assertThat(fault.signedData()).isNull();
    }

    @Test
    void shouldBuildHardenedMtlsParameters_inMemory() throws Exception {
        TestKeyMaterial km = generateEphemeralTestMaterial();
        try (OlisDecryptedSoapCredentials creds = new OlisDecryptedSoapCredentials(
                "https://olis.pst.ehealthontario.ca/HIAL/OLIS",
                "CARLOS_TEST",
                "FAKE_CLINIC",
                "FAKE-HIC",
                "FAKE Clinic",
                10,
                45,
                4 * 1024 * 1024,
                km.pkcs12Bytes(),
                km.password().toCharArray(),
                km.pkcs12Bytes(),
                km.password().toCharArray(),
                km.certPem())) {

            var client = new OlisSoapClient(Clock.fixed(FIXED_NOW, ZoneOffset.UTC));
            var tls = client.tlsSocketFactory(creds, null, null, null);
            assertThat(tls.getDefaultCipherSuites()).isNotEmpty();
        }
    }

    @Test
    void shouldRejectTrailingDotHexOctalSingleIntegerAndReservedIps_whenValidatingSoapEndpoint() {
        List<String> rejected = List.of(
                "https://localhost./HIAL/OLIS",
                "https://service.local./HIAL/OLIS",
                "https://node.internal./HIAL/OLIS",
                "https://2130706433/HIAL/OLIS",
                "https://0x7f000001/HIAL/OLIS",
                "https://0177.0.0.1/HIAL/OLIS",
                "https://127.1/HIAL/OLIS",
                "https://192.0.0.1/HIAL/OLIS",
                "https://198.18.0.1/HIAL/OLIS",
                "https://198.19.255.254/HIAL/OLIS",
                "https://240.0.0.1/HIAL/OLIS",
                "https://255.255.255.255/HIAL/OLIS");
        for (String url : rejected) {
            assertThatThrownBy(() -> OlisSoapEndpointValidator.validateEndpointUrl(url))
                    .as("Expected SSRF validator to reject %s", url)
                    .isInstanceOf(io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException.class);
        }
    }

    @Test
    void shouldNormalizeOnlySoap11MediaType_whenDecodingOlisReplies() {
        String parameters = "; charset=\"ISO-8859-1\"; profile=\"Case;Sensitive\"";
        assertThat(SoapMediaType.normalize("Text/Xml" + parameters))
                .isEqualTo("text/xml" + parameters);
        assertThat(SoapMediaType.normalize("TEXT/XML")).isEqualTo("text/xml");
        assertThat(SoapMediaType.normalize(null)).isNull();
        for (String type : List.of("TEXT/XML-OTHER", "text/html", "application/soap+xml", "multipart/related")) {
            assertThat(SoapMediaType.normalize(type + parameters)).isEqualTo(type + parameters);
        }
    }

    @Test
    void shouldEnforceInboundResponseByteCapBeforeSaaj_whenStreamExceedsLimit() {
        byte[] oversized = new byte[128];
        var cache = new io.github.carlos_emr.carlos.integration.SoapHttpsTransport.ResponseCache(64, 64, null);
        assertThatThrownBy(() -> cache.read(new java.io.ByteArrayInputStream(oversized), -1))
                .isInstanceOf(java.io.IOException.class);
    }

    private String query(OlisHl7QueryRequest request, String controlId) {
        return queryBuilder.buildQuery(request, "2.16.840.1.113883.3.239.14:AZ123", "FAKE_PRODUCT", controlId,
                OlisHl7RequestingHic.practitioner("900001", "MDL", "FAKE-LAST", "FAKE-FIRST", null),
                new OlisHl7InitiatingPerson("FAKE-USER", "FAKE-FIRST FAKE-LAST"));
    }

    public record TestKeyMaterial(byte[] pkcs12Bytes, String password, String certPem) {
    }

    public static TestKeyMaterial generateEphemeralTestMaterial() throws Exception {
        return generateEphemeralTestMaterial(FIXED_NOW, false);
    }

    static TestKeyMaterial generateEphemeralTestMaterial(Instant validAt, boolean server) throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(2048);
        KeyPair kp = kpg.generateKeyPair();

        Date notBefore = Date.from(validAt.minusSeconds(3600));
        Date notAfter = Date.from(validAt.plusSeconds(86400 * 365L));
        X500Name dn = new X500Name(server ? "CN=FAKE-OLIS-SERVER" : "CN=FAKE-OLIS-TEST, O=FAKE-CLINIC, C=CA");
        JcaX509v3CertificateBuilder certBuilder = new JcaX509v3CertificateBuilder(
                dn, BigInteger.ONE, notBefore, notAfter, dn, kp.getPublic());
        if (server) {
            certBuilder.addExtension(Extension.subjectAlternativeName, false,
                    new GeneralNames(new GeneralName(GeneralName.iPAddress, "127.0.0.1")));
        }
        ContentSigner signer = new JcaContentSignerBuilder("SHA256withRSA").build(kp.getPrivate());
        X509Certificate cert = new JcaX509CertificateConverter().getCertificate(certBuilder.build(signer));

        String password = "FAKE-test-keystore-pass";
        KeyStore ks = KeyStore.getInstance("PKCS12");
        ks.load(null, null);
        ks.setKeyEntry("fake-olis-alias", kp.getPrivate(), password.toCharArray(), new Certificate[]{cert});
        ByteArrayOutputStream ksOut = new ByteArrayOutputStream();
        ks.store(ksOut, password.toCharArray());

        String pem = "-----BEGIN CERTIFICATE-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(cert.getEncoded())
                + "\n-----END CERTIFICATE-----\n";
        return new TestKeyMaterial(ksOut.toByteArray(), password, pem);
    }
}
