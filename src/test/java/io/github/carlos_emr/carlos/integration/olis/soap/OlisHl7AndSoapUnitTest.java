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

import ca.uhn.hl7v2.DefaultHapiContext;
import ca.uhn.hl7v2.model.Message;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.config.OlisValidationException;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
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
import org.junit.jupiter.params.provider.ValueSource;
import org.w3c.dom.Document;

/**
 * Unit tests for HL7 v2.5.1 {@code R01.32} query building ({@code Z01}-{@code Z50}), delimiter
 * escaping, SOAP 1.1 XXE/size hardening, SSRF endpoint validation, and Metro + WSS4J
 * X.509 signing and mTLS parameter construction.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("OLIS HL7 v2.5.1 R01.32 Builder & Metro SOAP/WS-Security/mTLS Codec")
public class OlisHl7AndSoapUnitTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-20T15:30:00Z");

    private final OlisHl7QueryBuilder queryBuilder =
            new OlisHl7QueryBuilder(Clock.fixed(FIXED_NOW, ZoneOffset.UTC));

    @Test
    void shouldBuildValidHl7v251Queries_forAllEightOlisProfiles() throws Exception {
        List<OlisHl7QueryRequest> requests = List.of(
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01)
                        .patientHin("0000000001")
                        .patientDob(LocalDate.of(1985, 5, 10))
                        .patientSex("F")
                        .startTimestamp(FIXED_NOW.minusSeconds(86400))
                        .endTimestamp(FIXED_NOW)
                        .requestCodes(List.of("TR10101-1"))
                        .resultCodes(List.of("718-7"))
                        .inlineConsentOverride("FAKE-CPSO-1", "MDL", "Z",
                                PcoiConsentCodes.ConsentBasis.PATIENT_EXPRESS, "FAKE clinical justification")
                        .build(),
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z02)
                        .patientHin("0000000002")
                        .placerGroupNumber("FAKE-PGN-99")
                        .build(),
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z04)
                        .practitioner("FAKE-MD-123", "MDL")
                        .startTimestamp(FIXED_NOW.minusSeconds(3600))
                        .continuationPointer("FAKE-DSC-PTR-1")
                        .build(),
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z05)
                        .destinationLabLicense("FAKE-LAB-55")
                        .build(),
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z06)
                        .facilityId("FAKE-HIC-01")
                        .build(),
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z07)
                        .specimenCollectionCenter("FAKE-SCC-07")
                        .build(),
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z08)
                        .specialQueryCategory("FAKE-PH-08")
                        .build(),
                OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z50)
                        .patientName("FAKE-LAST", "FAKE-FIRST")
                        .patientDob(LocalDate.of(1990, 2, 20))
                        .build());

        try (DefaultHapiContext ctx = new DefaultHapiContext()) {
            ctx.getParserConfiguration().setValidating(false);
            for (OlisHl7QueryRequest req : requests) {
                String er7 = queryBuilder.buildQuery(req, "CARLOS_TEST", "FAKE_CLINIC", "FAKE-CTRL-" + req.getProfile());
                assertThat(er7).contains("QBP^" + req.getProfile().getCode() + "^QBP_Q11");
                assertThat(er7).contains("|2.5.1");
                assertThat(er7).contains("QPD|" + req.getProfile().getCode() + "^");
                Message parsed = ctx.getPipeParser().parse(er7);
                assertThat(parsed.getVersion()).isEqualTo("2.5.1");
            }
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
                .build();
        String er7 = queryBuilder.buildQuery(req, "CARLOS_TEST", "FAKE_CLINIC", "FAKE-CTRL-ESC");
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
                xxePayload.getBytes(StandardCharsets.UTF_8), 1024 * 1024, 200, 10L))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("SOAP_XML_PARSE_ERROR"));

        byte[] oversize = new byte[1024];
        assertThatThrownBy(() -> OlisSoapEnvelopeCodec.parseSoap11Response(oversize, 512, 200, 10L))
                .isInstanceOfSatisfying(OlisTransportException.class,
                        ex -> assertThat(ex.getErrorCategory()).isEqualTo("SOAP_RESPONSE_TOO_LARGE"));
    }

    @Test
    void shouldParseValidHialResponseAndSoapFault_safely() {
        String okXml = "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\" "
                + "xmlns:hial=\"http://www.ssha.ca/2005/HIAL\">"
                + "<soapenv:Body><hial:HIALResponse>"
                + "<hial:ServerTransactionID>FAKE-TX-999</hial:ServerTransactionID>"
                + "<hial:Payload>MSH|^~\\&amp;|OLIS|OLIS|CARLOS|CLINIC|20261220||RSP^K11|1|P|2.5.1</hial:Payload>"
                + "</hial:HIALResponse></soapenv:Body></soapenv:Envelope>";

        OlisSoapResponse ok = OlisSoapEnvelopeCodec.parseSoap11Response(
                okXml.getBytes(StandardCharsets.UTF_8), 1024 * 1024, 200, 25L);
        assertThat(ok.success()).isTrue();
        assertThat(ok.serverTransactionId()).isEqualTo("FAKE-TX-999");
        assertThat(ok.hl7ResponsePayload()).startsWith("MSH|^~\\&|OLIS|");
        assertThat(ok.toString()).doesNotContain("MSH|");

        String faultXml = "<soapenv:Envelope xmlns:soapenv=\"http://schemas.xmlsoap.org/soap/envelope/\">"
                + "<soapenv:Body><soapenv:Fault>"
                + "<faultcode>soapenv:Server</faultcode>"
                + "<faultstring>FAKE fault text</faultstring>"
                + "</soapenv:Fault></soapenv:Body></soapenv:Envelope>";
        OlisSoapResponse fault = OlisSoapEnvelopeCodec.parseSoap11Response(
                faultXml.getBytes(StandardCharsets.UTF_8), 1024 * 1024, 500, 12L);
        assertThat(fault.success()).isFalse();
        assertThat(fault.faultCode()).isEqualTo("soapenv:Server");
        assertThat(fault.faultCategory()).isEqualTo("SOAP_FAULT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Content", "HL7Message"})
    void shouldPreserveHl7SegmentsAndTransactionId_whenResponseUsesFallbackElements(String field) {
        String xml = "<s:Envelope xmlns:s=\"" + OlisSoapEnvelopeCodec.SOAP_11_NS + "\" xmlns:h=\""
                + OlisSoapEnvelopeCodec.HIAL_NS + "\"><s:Body><h:HIALResponse>"
                + "<h:TransactionID>fixture-2</h:TransactionID><h:" + field + ">"
                + "MSH|&amp;&#13;PID|Québec&#13;</h:" + field + "></h:HIALResponse></s:Body></s:Envelope>";
        byte[] bytes = xml.getBytes(StandardCharsets.UTF_8);
        var reply = OlisSoapEnvelopeCodec.parseSoap11Response(bytes, bytes.length, 200, 10L);
        assertThat(reply.serverTransactionId()).isEqualTo("fixture-2");
        assertThat(reply.hl7ResponsePayload()).isEqualTo("MSH|&\rPID|Québec\r");
    }

    @Test
    void shouldSignSoapEnvelopeWithWss4jAndBuildHardenedMetroMtlsParameters_inMemory() throws Exception {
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

            MetroOlisSoapClient client = new MetroOlisSoapClient(Clock.fixed(FIXED_NOW, ZoneOffset.UTC), false);
            OlisSoapRequest soapReq = new OlisSoapRequest(
                    "FAKE-TX-1", "FAKE-HIC", "FAKE Clinician", "PRACTITIONER", "FAKE Clinic",
                    "MSH|^~\\&|CARLOS|CLINIC|OLIS|OLIS|20261220153000||QBP^Z01^QBP_Q11|1|P|2.5.1\r");
            Document unsignedDoc = OlisSoapEnvelopeCodec.buildSoap11RequestDocument(soapReq);
            Document signedDoc = client.signSoapDocument(unsignedDoc, creds);
            String signedXml = new String(OlisSoapEnvelopeCodec.serializeDocument(signedDoc), StandardCharsets.UTF_8);

            assertThat(signedXml).contains("Security").contains("Timestamp").contains("Signature")
                    .contains("BinarySecurityToken").contains("HIALRequest");

            var tls = client.tlsSocketFactory(creds, null, null);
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
        var cache = new io.github.carlos_emr.carlos.integration.MetroHttpsTransport.ResponseCache(64, 64, null);
        assertThatThrownBy(() -> cache.read(new java.io.ByteArrayInputStream(oversized), -1))
                .isInstanceOf(java.io.IOException.class);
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
