/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import javax.xml.XMLConstants;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamSource;
import javax.xml.validation.Schema;
import javax.xml.validation.SchemaFactory;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.SignerInformation;
import org.bouncycastle.cms.jcajce.JcaSimpleSignerInfoVerifierBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/**
 * What CARLOS sends to OLIS over HL7, as OLIS receives it: the SOAP message against the web service description of the
 * OLIS Interface Specification R01.33, and the signed message inside it.
 */
@Tag("unit")
@DisplayName("OLIS HL7 envelope in the published format")
class OlisPublishedEnvelopeUnitTest {

    private static final String QUERY = "MSH|^~\\&|FAKE|FAKE|^OLIS^X500||20261225100000-0500||SPQ^Z01^SPQ_Q08|FAKE-TX-1"
            + "\rSPR|FAKE-TX-1|R|Z_FAKE^^HL70471|@PID.5.1^FAKE-\u00c9&<LAST>]]>\r";
    private static final String FAULT = "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"><s:Body>"
            + "<s:Fault><faultcode>s:Server</faultcode><faultstring>FAKE</faultstring></s:Fault></s:Body></s:Envelope>";

    @Test
    void shouldSendTheQuerySigned_asTheWebServiceDescriptionSays() throws Exception {
        OlisTestCertificates authority = OlisTestCertificates.authority("FAKE authority");
        OlisTestCertificates signer = authority.issue("FAKE signer", null);

        Element operation = sent(authority, signer);

        schema("hial-web-service.xsd").newValidator().validate(new DOMSource(operation));
        Element hialRequest = (Element) operation.getFirstChild();
        assertThat(hialRequest.getChildNodes().getLength()).isEqualTo(2);
        assertThat(hialRequest.getElementsByTagName("ClientTransactionID").item(0).getTextContent())
                .isEqualTo("FAKE-TX-1");
        CMSSignedData signed = signedData(operation);
        assertThat(signerOf(signed)).isEqualTo(new X509CertificateHolder(signer.certificate().getEncoded()));
        byte[] message = (byte[]) signed.getSignedContent().getContent();
        assertThat(new String(message, StandardCharsets.UTF_8)).contains("<Content><![CDATA[MSH|", "\rSPR|");
        schema("olis-request.xsd").newValidator().validate(new StreamSource(new ByteArrayInputStream(message)));
        // An XML reader hands over every line end as a line feed.
        assertThat(OlisSoapEnvelopeCodec.newHardenedDocumentBuilder().parse(new ByteArrayInputStream(message))
                .getDocumentElement().getTextContent()).isEqualTo(QUERY.replace('\r', '\n'));
    }

    @Test
    void shouldSignTheQuery_withAnEllipticCurveKey() throws Exception {
        OlisTestCertificates authority = OlisTestCertificates.authority("FAKE authority");
        OlisTestCertificates signer = authority.issueWithEllipticCurve("FAKE signer");

        assertThat(signerOf(signedData(sent(authority, signer))))
                .isEqualTo(new X509CertificateHolder(signer.certificate().getEncoded()));
    }

    /** Sends the query through the real client to a stand-in for OLIS and returns the operation in the SOAP body. */
    private static Element sent(OlisTestCertificates authority, OlisTestCertificates signer) throws Exception {
        OlisTestCertificates client = authority.issue("FAKE client", null);
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST),
                authority, body -> OlisHttpsStandIn.Answer.xml(500, FAULT));
                OlisDecryptedSoapCredentials credentials =
                        OlisHttpsStandIn.credentials(olis.url(), client, signer, authority)) {
            OlisHttpsStandIn.client(Clock.systemUTC()).send(new OlisSoapRequest("FAKE-TX-1", QUERY), credentials);

            assertThat(olis.receivedFrom).isEqualTo(client.certificate().getSubjectX500Principal());
            assertThat(olis.receivedSoapAction).isEqualTo("\"http://www.ssha.ca/2005/HIAL/OLIS/OLISRequest\"");
            assertThat(olis.receivedContentType).startsWith("text/xml");
            Document document = OlisSoapEnvelopeCodec.newHardenedDocumentBuilder()
                    .parse(new ByteArrayInputStream(olis.receivedBody));
            Node header = document.getElementsByTagNameNS("*", "Header").item(0);
            assertThat(header == null || !header.hasChildNodes()).as("no SOAP header").isTrue();
            return (Element) document.getElementsByTagNameNS("*", "Body").item(0).getFirstChild();
        }
    }

    private static CMSSignedData signedData(Element operation) throws Exception {
        return new CMSSignedData(Base64.getDecoder().decode(
                operation.getElementsByTagName("SignedData").item(0).getTextContent()));
    }

    private static X509CertificateHolder signerOf(CMSSignedData signed) throws Exception {
        SignerInformation signer = signed.getSignerInfos().getSigners().iterator().next();
        X509CertificateHolder certificate = signed.getCertificates().getMatches(null).stream()
                .filter(candidate -> signer.getSID().match(candidate)).findFirst().orElseThrow();
        assertThat(signer.verify(new JcaSimpleSignerInfoVerifierBuilder().build(certificate))).isTrue();
        return certificate;
    }

    private static Schema schema(String name) throws Exception {
        return SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                .newSchema(OlisPublishedEnvelopeUnitTest.class.getResource("/olis/published/" + name));
    }
}
