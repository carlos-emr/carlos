/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks the captured SOAP envelope and the signed OLIS R01.33 request inside it. */
@Tag("unit")
@DisplayName("OLIS SOAP request structure and signature")
class OlisPublishedEnvelopeUnitTest {

    private static final String QUERY = "MSH|^~\\&|FAKE|FAKE|^OLIS^X500||20261225100000-0500||SPQ^Z01^SPQ_Q08|FAKE-TX-1"
            + "\rSPR|FAKE-TX-1|R|Z_FAKE^^HL70471|@PID.5.1^FAKE-\u00c9&<LAST>]]>\r";
    private static final String FAULT = "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>"
            + "<s:Fault><faultcode>s:Server</faultcode><faultstring>FAKE</faultstring></s:Fault></s:Body></s:Envelope>";

    @Test
    void shouldSendTheQuerySigned_asTheWebServiceDescriptionSays() throws Exception {
        OlisTestCertificates authority = OlisTestCertificates.authority("FAKE authority");
        OlisTestCertificates signer = authority.issue("FAKE signer", null);

        CMSSignedData signed = sent(authority, signer);

        assertThat(signerOf(signed)).isEqualTo(new X509CertificateHolder(signer.certificate().getEncoded()));
        byte[] message = (byte[]) signed.getSignedContent().getContent();
        assertThat(new String(message, StandardCharsets.UTF_8)).contains("<Content><![CDATA[MSH|", "\rSPR|");
        OlisXmlAssertions.assertRequest(message, QUERY);
    }

    @Test
    void shouldSignTheQuery_withAnEllipticCurveKey() throws Exception {
        OlisTestCertificates authority = OlisTestCertificates.authority("FAKE authority");
        OlisTestCertificates signer = authority.issueWithEllipticCurve("FAKE signer");

        assertThat(signerOf(sent(authority, signer)))
                .isEqualTo(new X509CertificateHolder(signer.certificate().getEncoded()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "<SignedRequest xmlns='http://www.ssha.ca/2005/HIAL'><SignedData>QQ==</SignedData></SignedRequest>"
                + "<ClientTransactionID>TEST</ClientTransactionID>",
        "<ClientTransactionID>TEST</ClientTransactionID><SignedRequest><SignedData>QQ==</SignedData></SignedRequest>"
    })
    void shouldDetectQualifiedOrReorderedFields_inTheCapturedRequest(String fields) {
        String wire = "<s:Envelope xmlns:s='http://schemas.xmlsoap.org/soap/envelope/'><s:Body>"
                + "<o:OLISRequest xmlns:o='http://www.ssha.ca/2005/HIAL/'>"
                + "<h:HIALRequest xmlns:h='http://www.ssha.ca/2005/HIAL'>" + fields
                + "</h:HIALRequest></o:OLISRequest></s:Body></s:Envelope>";

        assertThatThrownBy(() -> OlisXmlAssertions.signedData(wire.getBytes(StandardCharsets.UTF_8), "TEST"))
                .isInstanceOf(AssertionError.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<Content>TEST</Content><Content>TEST</Content>"})
    void shouldDetectMissingOrDuplicateContent_inTheSignedRequest(String fields) {
        String xml = "<Request xmlns='http://www.ssha.ca/2005/HIAL'>" + fields + "</Request>";

        assertThatThrownBy(() -> OlisXmlAssertions.assertRequest(xml.getBytes(StandardCharsets.UTF_8), "TEST"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("children of Request");
    }

    @Test
    void shouldDetectAnUnexpectedAttribute_inTheSignedRequest() {
        String xml = "<Request xmlns='http://www.ssha.ca/2005/HIAL'><Content extra='1'>TEST</Content></Request>";

        assertThatThrownBy(() -> OlisXmlAssertions.assertRequest(xml.getBytes(StandardCharsets.UTF_8), "TEST"))
                .isInstanceOf(AssertionError.class).hasMessageContaining("unexpected attribute extra on Content");
    }

    /** Sends through the real client and reads the signed bytes from the local HTTPS stand-in. */
    private static CMSSignedData sent(OlisTestCertificates authority, OlisTestCertificates signer) throws Exception {
        OlisTestCertificates client = authority.issue("FAKE client", null);
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST),
                authority, body -> OlisHttpsStandIn.Answer.xml(500, FAULT));
                OlisDecryptedSoapCredentials credentials =
                        OlisHttpsStandIn.credentials(olis.url(), client, signer, authority)) {
            OlisHttpsStandIn.client(Clock.systemUTC()).send(new OlisSoapRequest("FAKE-TX-1", QUERY), credentials);

            assertThat(olis.receivedFrom).isEqualTo(client.certificate().getSubjectX500Principal());
            assertThat(olis.receivedSoapAction).isEqualTo("\"http://www.ssha.ca/2005/HIAL/OLIS/OLISRequest\"");
            assertThat(olis.receivedContentType).startsWith("text/xml");
            String data = OlisXmlAssertions.signedData(olis.receivedBody, "FAKE-TX-1");
            return new CMSSignedData(Base64.getDecoder().decode(data));
        }
    }

    private static X509CertificateHolder signerOf(CMSSignedData signed) throws Exception {
        SignerInformation signer = signed.getSignerInfos().getSigners().iterator().next();
        X509CertificateHolder certificate = signed.getCertificates().getMatches(null).stream()
                .filter(candidate -> signer.getSID().match(candidate)).findFirst().orElseThrow();
        assertThat(signer.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificate))).isTrue();
        return certificate;
    }
}
