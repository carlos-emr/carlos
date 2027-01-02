/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.integration.olis.OlisSyntheticMessages;
import io.github.carlos_emr.carlos.integration.olis.config.OlisFeatureAvailability;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.integration.olis.consent.OlisConsentOverrideCoordinator;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisCredentialVaultService;
import io.github.carlos_emr.carlos.integration.olis.crypto.OlisDecryptedSoapCredentials;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConfigDao;
import io.github.carlos_emr.carlos.integration.olis.fhir.OlisFhirQueryClient;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryBuilder;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryProfile;
import io.github.carlos_emr.carlos.integration.olis.hl7.OlisHl7QueryRequest;
import io.github.carlos_emr.carlos.integration.olis.model.OlisTransactionLog;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser;
import io.github.carlos_emr.carlos.integration.olis.service.OlisAuditLogService;
import io.github.carlos_emr.carlos.integration.olis.service.OlisHl7SearchResult;
import io.github.carlos_emr.carlos.integration.olis.service.OlisQueryGateway;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.bouncycastle.cert.jcajce.JcaCertStore;
import org.bouncycastle.cms.CMSProcessableByteArray;
import org.bouncycastle.cms.CMSSignedData;
import org.bouncycastle.cms.CMSSignedDataGenerator;
import org.bouncycastle.cms.jcajce.JcaSignerInfoGeneratorBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.bouncycastle.operator.jcajce.JcaDigestCalculatorProviderBuilder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

/** Exercises synthetic OLIS R01.33 replies through a local HTTPS stand-in, including legacy encodings. */
@Tag("unit")
@DisplayName("Synthetic OLIS HL7 replies over SOAP")
class OlisPublishedReplyUnitTest {

    private static final String TRANSACTION = "TEST-UPDATE-17";
    private static final String OTHER_TRANSACTION = "TEST-UPDATE-99";
    private static final String PATIENT_NAME = "TEST-SPRUCE";
    private static final String HEALTH_NUMBER = "0000000417";
    private static final Instant NOW = Instant.now();
    private static final String ERROR = "<Error><Number>10009</Number><Severity>Error</Severity>"
            + "<Message>Virus detected.</Message><Details><string>FAKE-SECRET</string></Details></Error>";
    private static final String ERRORS = "<Errors xmlns=\"\">" + ERROR + "</Errors>";

    private static OlisTestCertificates authority;
    private static OlisTestCertificates server;
    private static OlisTestCertificates client;
    private static OlisTestCertificates olisSigner;

    @BeforeAll
    static void issueCertificates() {
        authority = OlisTestCertificates.authority("FAKE authority");
        server = authority.issue("FAKE OLIS", OlisHttpsStandIn.HOST);
        client = authority.issue("FAKE client", null);
        olisSigner = authority.issue("FAKE OLIS signer", null);
    }

    @Test
    void shouldHandOverTheReport_fromASignedAnswer() throws Exception {
        String message = sodiumReport();
        String xml = content(message);
        OlisXmlAssertions.assertResponse(xml, message);

        OlisSoapResponse response = ask(signed(xml, olisSigner));

        assertThat(response.success()).isTrue();
        assertThat(response.httpStatus()).isEqualTo(200);
        assertThat(response.hl7ResponsePayload()).isEqualTo(message);
        assertThat(response.toString()).doesNotContain(PATIENT_NAME, HEALTH_NUMBER);
        OlisHl7v251ResponseParser.OlisHl7ParseResult read =
                new OlisHl7v251ResponseParser().parse(response.hl7ResponsePayload());
        assertThat(read.reports()).singleElement().satisfies(report -> {
            assertThat(report.patient().lastName()).isEqualTo(PATIENT_NAME);
            assertThat(report.patient().firstName()).isEqualTo("M\u00c9LIE");
            assertThat(report.patient().hin()).isEqualTo(HEALTH_NUMBER);
            assertThat(report.testRequests()).singleElement().satisfies(request ->
                    assertThat(request.observations()).singleElement().satisfies(result -> {
                        assertThat(result.observationCode()).isEqualTo("2951-2");
                        assertThat(result.value()).isEqualTo("138");
                    }));
        });
    }

    @Test
    void shouldHandOverTheConsentWarning_whenOlisHoldsResultsBack() throws Exception {
        String id = "TEST-PAT-17";
        String reply = OlisSyntheticMessages.read("replies/z01-withheld.hl7");
        OlisSoapResponse response = ask(id, "z01-clinician.hl7", signed(id, content(reply), olisSigner));

        assertThat(response.success()).isTrue();
        var read = new OlisHl7v251ResponseParser().parse(response.hl7ResponsePayload());
        assertThat(read.errorCodes()).containsExactly("320");
        assertThat(read.consentWarnings()).singleElement()
                .satisfies(warning -> assertThat(warning.code()).isEqualTo("320"));
        assertThat(read.reports()).isEmpty();
    }

    @Test
    void shouldHandOverThePatientList_forTheIdentityQuery() throws Exception {
        String id = "TEST-MATCH-17";
        String reply = OlisSyntheticMessages.read("replies/z50-candidates.hl7");
        OlisSoapResponse response = ask(id, "z50-identity.hl7", signed(id, content(reply), olisSigner));

        assertThat(response.success()).isTrue();
        assertThat(response.hl7ResponsePayload()).isEqualTo(reply)
                .contains("\rRDT|0000000440|JHN|ON|", "\rRDT|0000000441|JHN|ON|");
        assertThat(new OlisHl7v251ResponseParser().parse(response.hl7ResponsePayload()).reports()).isEmpty();
    }

    /** Accept a UTF-16 declaration with either byte encoding, line-wrapped Base64 and signature first. */
    @Test
    void shouldReadTheAnswer_withAlternateEncodingsAndLayout() throws Exception {
        String message = sodiumReport();
        String declared = "<?xml version=\"1.0\" encoding=\"utf-16\"?>" + content(message);
        for (Charset charset : List.of(
                StandardCharsets.UTF_8, StandardCharsets.UTF_16, StandardCharsets.UTF_16LE)) {
            String data = Base64.getMimeEncoder().encodeToString(sign(declared.getBytes(charset), olisSigner));

            OlisSoapResponse response = ask(soap("<h:HIALResponse xmlns:h=\"http://www.ssha.ca/2005/HIAL\">"
                    + "<SignedResponse><SignedData>\n" + data + "\n</SignedData></SignedResponse><ClientTransactionID>"
                    + TRANSACTION + "</ClientTransactionID></h:HIALResponse>"));

            assertThat(response.hl7ResponsePayload()).as(charset.name()).isEqualTo(message);
        }
    }

    @Test
    void shouldReportTheError_thatOlisPutsInTheSignedMessage() throws Exception {
        for (String errors : List.of(ERRORS, ERRORS.replace(" xmlns=\"\"", ""))) {
            String message = "<Response xmlns=\"http://www.ssha.ca/2005/HIAL\"><Content>" + sodiumReport()
                    .replace("&", "&amp;") + "</Content>" + errors + "</Response>";

            assertRefused(signed(message, olisSigner), "OLIS_ERROR", "OLIS_10009");
        }
    }

    /** A warning alone permits a usable report. An error takes precedence over a warning. */
    @Test
    void shouldHandOverTheReport_whenOlisOnlyWarns() throws Exception {
        String report = sodiumReport();
        String warning = "<Error><Number>10050</Number><Severity>Warning</Severity>"
                + "<Message>FAKE-SECRET</Message></Error>";

        try (LogCapture log = LogCapture.forLogger(OlisSoapEnvelopeCodec.class)) {
            OlisSoapResponse response = ask(signed(withErrors(report, warning), olisSigner));

            assertThat(response.success()).isTrue();
            assertThat(response.hl7ResponsePayload()).isEqualTo(report);
            assertThat(log.messages()).singleElement().asString().contains("OLIS_10050")
                    .doesNotContain("FAKE", PATIENT_NAME, HEALTH_NUMBER);
        }
        String canonical = content(report).replace("</Response>",
                "<Errors>" + warning + ERROR + "</Errors></Response>");
        OlisXmlAssertions.assertResponse(canonical, report, 10050, 10009);
        assertRefused(signed(canonical, olisSigner), "OLIS_ERROR", "OLIS_10009");
        // Also exercise the legacy unqualified errors and incomplete replies through the client.
        assertRefused(signed(withErrors(report, warning + ERROR), olisSigner), "OLIS_ERROR", "OLIS_10009");
        assertRefused(signed(withErrors(report, warning.replace("<Severity>Warning</Severity>", "")), olisSigner),
                "OLIS_ERROR", "OLIS_10050");
        assertRefused(signed(withErrors("", warning), olisSigner), "OLIS_ERROR", "OLIS_10050");
    }

    @Test
    void shouldDetectANonIntegerErrorNumber_inTheResponseFixture() {
        String xml = "<Response xmlns='http://www.ssha.ca/2005/HIAL'><Content>TEST</Content>"
                + "<Errors><Error><Number>10.5</Number><Severity>Error</Severity><Message>Test failure</Message>"
                + "</Error></Errors></Response>";

        assertThatThrownBy(() -> OlisXmlAssertions.assertResponse(xml, "TEST", 10))
                .isInstanceOf(AssertionError.class).hasMessageContaining("10.5");
    }

    private static String withErrors(String message, String errors) {
        return content(message).replace("</Response>", "<Errors xmlns=\"\">" + errors + "</Errors></Response>");
    }

    @Test
    void shouldRefuseAnAnswer_withoutASignature() throws Exception {
        assertRefused(hial(TRANSACTION, "<Payload>MSH|FAKE-SECRET</Payload>"),
                "REPLY_NOT_SIGNED", "SIGNED_DATA_MISSING");
        String bare = Base64.getEncoder().encodeToString(
                content(sodiumReport()).getBytes(StandardCharsets.UTF_8));

        assertRefused(hial(TRANSACTION, "<SignedResponse><SignedData>" + bare + "</SignedData></SignedResponse>"),
                "REPLY_NOT_SIGNED", "SIGNED_DATA_UNREADABLE");
        assertRefused(hial(TRANSACTION, "<SignedResponse/>"), "REPLY_NOT_SIGNED", "SIGNED_DATA_MISSING");
        String noSigner = Base64.getEncoder().encodeToString(new CMSSignedDataGenerator().generate(
                new CMSProcessableByteArray(content(sodiumReport()).getBytes(StandardCharsets.UTF_8)), true)
                .getEncoded());
        assertRefused(hial(TRANSACTION, "<SignedResponse><SignedData>" + noSigner + "</SignedData></SignedResponse>"),
                "REPLY_NOT_SIGNED", "SIGNER_MISSING");
    }

    @Test
    void shouldRefuseAnAnswer_thatWasChangedAfterSigning() throws Exception {
        byte[] original = sign(content(sodiumReport()).getBytes(StandardCharsets.UTF_8), olisSigner);
        String signedText = new String(original, StandardCharsets.ISO_8859_1);
        assertThat(signedText).containsOnlyOnce("Sodium");
        String text = signedText.replace("Sodium", "Sodiux");

        assertRefused(hial(TRANSACTION, "<SignedResponse><SignedData>" + Base64.getEncoder()
                .encodeToString(text.getBytes(StandardCharsets.ISO_8859_1)) + "</SignedData></SignedResponse>"),
                "REPLY_ALTERED", "SIGNATURE_DOES_NOT_MATCH");
    }

    @Test
    void shouldNeverHandOverAnotherText_whereverTheSignedDataIsDamaged() {
        byte[] message = "<Response>FAKE</Response>".getBytes(StandardCharsets.UTF_8);
        byte[] original = sign(message, olisSigner);
        Set<String> categories = new TreeSet<>();
        for (int position = 0; position < original.length; position++) {
            byte[] damaged = original.clone();
            damaged[position] ^= 0x41;
            try {
                // Some bytes, such as the list of digest names, are neither signed nor used.
                assertThat(OlisSignedMessage.open(Base64.getEncoder().encodeToString(damaged),
                        List.of(authority.certificate()), NOW)).as("byte %d", position).isEqualTo(message);
            } catch (OlisTransportException refused) {
                categories.add(refused.getErrorCategory());
            }
        }
        assertThat(categories).contains("REPLY_ALTERED", "REPLY_NOT_SIGNED")
                .isSubsetOf("REPLY_ALTERED", "REPLY_NOT_SIGNED", "REPLY_SIGNER_UNKNOWN", "REPLY_SIGNER_EXPIRED");
    }

    @Test
    void shouldRefuseAnAnswer_ofAnUnknownSigner() throws Exception {
        String message = content(sodiumReport());

        assertRefused(signed(message, OlisTestCertificates.authority("FAKE stranger").issue("FAKE OLIS signer", null)),
                "REPLY_SIGNER_UNKNOWN", "SIGNER_CERTIFICATE_REFUSED");
        // The name of a known authority does not help; its key does.
        assertRefused(signed(message, OlisTestCertificates.authority("FAKE authority").issue("FAKE OLIS signer", null)),
                "REPLY_SIGNER_UNKNOWN", "SIGNER_CERTIFICATE_REFUSED");
    }

    @Test
    void shouldRefuseAnAnswer_ofAnExpiredSigner() throws Exception {
        assertRefused(signed(content(sodiumReport()), authority.issue("FAKE OLIS signer", null,
                NOW.minus(Duration.ofDays(60)), NOW.minus(Duration.ofDays(1)))),
                "REPLY_SIGNER_EXPIRED", "SIGNER_CERTIFICATE_NOT_VALID_TODAY");
    }

    @Test
    void shouldRefuseAnAnswer_toAnotherQuery() throws Exception {
        String message = sodiumReport();
        String data = "<SignedResponse><SignedData>" + Base64.getEncoder().encodeToString(
                sign(content(message).getBytes(StandardCharsets.UTF_8), olisSigner)) + "</SignedData></SignedResponse>";

        assertRefused(hial(OTHER_TRANSACTION, data), "REPLY_TRANSACTION_MISMATCH", "CLIENT_TRANSACTION_ID");
        // The transaction ID stands outside the signature, so the acknowledged message inside it has to fit, too.
        String acknowledgement = "MSA|AA|" + TRANSACTION;
        assertThat(message).containsOnlyOnce(acknowledgement);
        String unrelated = message.replace(acknowledgement, "MSA|AA|" + OTHER_TRANSACTION);
        assertRefused(signed(content(unrelated), olisSigner),
                "REPLY_TRANSACTION_MISMATCH", "MESSAGE_CONTROL_ID");
    }

    @Test
    void shouldRefuseSignedAnswers_outsideTheSoap11Body() throws Exception {
        String answer = signed(content(sodiumReport()), olisSigner);
        assertRefused(answer.replace(OlisSoapEnvelopeCodec.SOAP_11_NS, "http://www.w3.org/2003/05/soap-envelope"),
                "SOAP_INVALID_ENVELOPE", "INVALID_ENVELOPE");
        assertRefused(answer.replace("<soap:Body>", "<soap:Header><soap:Body>")
                        .replace("</soap:Body>", "</soap:Body></soap:Header>"),
                "SOAP_MISSING_BODY", "MISSING_BODY");
        assertRefused(answer.replace("soap:Body", "Body"), "SOAP_MISSING_BODY", "MISSING_BODY");
    }

    @Test
    void shouldAcceptOnlyOneOptionalSoapHeader_beforeTheResponseBody() throws Exception {
        String answer = signed(content(sodiumReport()), olisSigner);
        assertThat(ask(answer.replace("<soap:Body>", "<soap:Header/>\n<!-- response --><soap:Body>"))
                .success()).isTrue();
        assertThat(ask(answer.replace("</soap:Body>", "</soap:Body><extra xmlns='urn:fixture'/>"))
                .success()).isTrue();
        assertRefused(answer.replace("<soap:Body>", "<soap:Header/><soap:Header/><soap:Body>"),
                "SOAP_INVALID_ENVELOPE", "INVALID_ENVELOPE");
        assertRefused(answer.replace("<soap:Body>", "<other/><soap:Body>"),
                "SOAP_INVALID_ENVELOPE", "INVALID_ENVELOPE");
        assertRefused(answer.replace("</soap:Body>", "</soap:Body><soap:Header/>"),
                "SOAP_INVALID_ENVELOPE", "INVALID_ENVELOPE");
    }

    @Test
    void shouldRefuseAnAnswer_withoutAnHl7Message() throws Exception {
        assertRefused(signed("<Response xmlns=\"http://www.ssha.ca/2005/HIAL\"/>", olisSigner),
                "SOAP_MISSING_PAYLOAD", "MISSING_PAYLOAD");
        assertRefused(signed("FAKE-SECRET", olisSigner), "SOAP_XML_PARSE_ERROR", "XML_PARSE_ERROR");
        assertRefused(soap("<other/>"), "SOAP_MISSING_PAYLOAD", "MISSING_PAYLOAD");
    }

    /** From the search of a clinician to the parsed report, with every part of CARLOS except the database. */
    @Test
    void shouldAskAndRead_throughTheWholeExchange() throws Exception {
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        OlisHl7SearchResult answered = search(audit, olisSigner);

        assertThat(answered.completion()).isEqualTo(OlisHl7SearchResult.Completion.COMPLETE);
        assertThat(answered.reports()).hasSize(1);
        verifyLogged(audit, OlisTransactionLog.Outcome.SUCCESS, null, null);
    }

    @Test
    void shouldLogTheRefusalWithItsCategory_forAnAnswerOfAStranger() throws Exception {
        OlisAuditLogService audit = mock(OlisAuditLogService.class);
        OlisHl7SearchResult answered = search(audit, OlisTestCertificates.authority("FAKE stranger"));

        assertThat(answered.completion()).isEqualTo(OlisHl7SearchResult.Completion.STOPPED);
        assertThat(answered.errorCategory()).isEqualTo("REPLY_SIGNER_UNKNOWN");
        assertThat(answered.reports()).isEmpty();
        verifyLogged(audit, OlisTransactionLog.Outcome.SERVER_ERROR,
                "REPLY_SIGNER_UNKNOWN", "SIGNER_CERTIFICATE_REFUSED");
    }

    private static void verifyLogged(OlisAuditLogService audit, OlisTransactionLog.Outcome outcome, String category,
            String code) {
        verify(audit).recordTransaction(eq("101"), eq("101"), eq(7), eq(OlisTransactionLog.Transport.HL7_SOAP),
                eq("Z01"), eq(outcome), eq(200), anyString(), any(), any(), any(), any(), eq(false), anyInt(),
                anyLong(), eq(category), eq(code));
    }

    /** The clinician requests a single patient. Reuse just the patient and result segments of the Z04 report. */
    private static OlisHl7SearchResult search(OlisAuditLogService audit, OlisTestCertificates signer)
            throws Exception {
        OlisFeatureAvailability availability = mock(OlisFeatureAvailability.class);
        when(availability.isAvailable()).thenReturn(true);
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), anyString(), anyString(), any())).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        Provider doctor = new Provider();
        doctor.setProviderNo("101");
        doctor.setLastName("TEST-PINE");
        doctor.setFirstName("ELM");
        doctor.setPractitionerNo("990017");
        doctor.setPractitionerNoType("CPSO");
        LoggedInInfo login = mock(LoggedInInfo.class);
        when(login.getLoggedInProviderNo()).thenReturn("101");
        when(login.getLoggedInProvider()).thenReturn(doctor);
        String report = sodiumReport();
        assertThat(report).containsOnlyOnce("\rPID|");
        String patient = report.substring(report.indexOf("\rPID|"));
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(server, authority, body -> {
            String id = transactionId(body);
            String reply = "MSH|^~\\&|^OLIS^X500|OLIS|^2.16.840.1.113883.3.239.14:TEST77^ISO|CARLOS-TEST|"
                    + "20260115120000-0500||ERP^Z99^ERP_R09|TEST-SEARCH-17|P|2.3.1||||||8859/1\r"
                    + "MSA|AA|" + id + "\rQAK|" + id.replace("-", "")
                    + "|OK|Z01^Retrieve Laboratory Information for Patient^HL70471\r"
                    + "ERQ||R09|@PID.3.1^" + HEALTH_NUMBER + patient;
            return OlisHttpsStandIn.Answer.xml(200, signed(id, content(reply), signer));
        })) {
            OlisCredentialVaultService vault = mock(OlisCredentialVaultService.class);
            when(vault.loadDecryptedSoapCredentials()).thenReturn(new OlisDecryptedSoapCredentials(olis.url(),
                    "2.16.840.1.113883.3.239.14:TEST77", "CARLOS-TEST", null, null,
                    OlisHttpsStandIn.PATIENT_SECONDS, OlisHttpsStandIn.PATIENT_SECONDS, 262144,
                    client.keystoreBytes(), OlisTestCertificates.PASSWORD.toCharArray(), client.keystoreBytes(),
                    OlisTestCertificates.PASSWORD.toCharArray(), authority.pem()));
            return new OlisQueryGateway(availability, mock(OlisConfigDao.class), vault, mock(OlisFhirQueryClient.class),
                    new OlisHl7QueryBuilder(), OlisHttpsStandIn.client(Clock.systemUTC()), audit,
                    mock(OlisConsentOverrideCoordinator.class), rights, mock(ProviderDao.class),
                    new OlisHl7v251ResponseParser(), Clock.systemUTC())
                    .executeHl7ClinicianQuery(login, OlisHl7QueryRequest.builder(OlisHl7QueryProfile.Z01)
                            .demographicNo(7).patientHin(HEALTH_NUMBER).patientDob(LocalDate.of(1996, 2, 29))
                            .patientSex("F").startTimestamp(Instant.parse("2026-01-15T13:00:00Z"))
                            .endTimestamp(Instant.parse("2026-01-15T17:00:00Z")).build());
        }
    }

    private static String transactionId(byte[] request) {
        try {
            Document document = OlisSoapEnvelopeCodec.newHardenedDocumentBuilder()
                    .parse(new ByteArrayInputStream(request));
            return document.getElementsByTagName("ClientTransactionID").item(0).getTextContent();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Test
    void shouldDelegateCreateSocket_whenPinnedAddressListIsEmpty() throws Exception {
        javax.net.ssl.SSLSocketFactory delegate = mock(javax.net.ssl.SSLSocketFactory.class);
        java.net.Socket expected = mock(java.net.Socket.class);
        when(delegate.createSocket()).thenReturn(expected);

        OlisSoapClient.PinnedTlsSocketFactory factory = new OlisSoapClient.PinnedTlsSocketFactory(
                delegate, "olis.example.invalid", new java.net.InetAddress[0], 1000, null);

        assertThat(factory.createSocket()).isSameAs(expected);
        verify(delegate).createSocket();
    }

    @Test
    void shouldThrowTransportException_whenSigningKeystoreLacksCertificateChain() throws Exception {
        java.security.KeyStore emptyStore = java.security.KeyStore.getInstance("PKCS12");
        emptyStore.load(null, "fake-pass".toCharArray());
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        emptyStore.store(bytes, "fake-pass".toCharArray());
        OlisDecryptedSoapCredentials creds = mock(OlisDecryptedSoapCredentials.class);
        when(creds.getWssKeystoreBytes()).thenReturn(bytes.toByteArray());
        when(creds.getWssPassword()).thenReturn("fake-pass".toCharArray());

        assertThatThrownBy(() -> OlisSignedMessage.sign(
                        "<Request/>".getBytes(StandardCharsets.UTF_8), creds))
                .isInstanceOf(OlisTransportException.class)
                .satisfies(ex -> {
                    OlisTransportException transport = (OlisTransportException) ex;
                    assertThat(transport.getErrorCategory()).isEqualTo("TLS_OR_SIGNATURE_ERROR");
                    assertThat(transport.getDiagnosticCode()).isEqualTo("SIGNING_FAILED");
                });
    }

    private static void assertRefused(String body, String category, String code) throws Exception {
        try (LogCapture log = LogCapture.forLogger(OlisSoapClient.class)) {
            OlisSoapResponse response = ask(body);

            assertThat(response.success()).isFalse();
            assertThat(response.faultCategory() + "/" + response.faultCode()).isEqualTo(category + "/" + code);
            assertThat(response.hl7ResponsePayload()).isNull();
            assertThat(String.join("\n", log.messages())).contains(category)
                    .doesNotContain("FAKE-SECRET", PATIENT_NAME, HEALTH_NUMBER, TRANSACTION, OTHER_TRANSACTION);
        }
    }

    private static OlisSoapResponse ask(String body) throws Exception {
        return ask(TRANSACTION, "z04-provider-updates.hl7", body);
    }

    private static OlisSoapResponse ask(String id, String fixture, String body) throws Exception {
        String query = OlisSyntheticMessages.read("queries/" + fixture);
        assertThat(query).contains("|" + id + "|P|2.3.1");
        try (OlisHttpsStandIn olis = new OlisHttpsStandIn(server, authority,
                request -> OlisHttpsStandIn.Answer.xml(200, body));
                OlisDecryptedSoapCredentials credentials =
                        OlisHttpsStandIn.credentials(olis.url(), client, client, authority)) {
            return OlisHttpsStandIn.client(Clock.systemUTC()).send(new OlisSoapRequest(id, query), credentials);
        }
    }

    private static String content(String message) {
        return "<Response xmlns:xsd=\"http://www.w3.org/2001/XMLSchema\" xmlns=\"http://www.ssha.ca/2005/HIAL\">\n"
                + "<Content><![CDATA[" + message + "]]></Content>\n</Response>";
    }

    private static String signed(String responseXml, OlisTestCertificates signer) {
        return signed(TRANSACTION, responseXml, signer);
    }

    private static String signed(String transactionId, String responseXml, OlisTestCertificates signer) {
        return hial(transactionId, "<SignedResponse><SignedData>" + Base64.getEncoder().encodeToString(
                sign(responseXml.getBytes(StandardCharsets.UTF_8), signer)) + "</SignedData></SignedResponse>");
    }

    private static String hial(String transactionId, String rest) {
        return soap("<o:OLISRequestResponse xmlns:o=\"http://www.ssha.ca/2005/HIAL/\"><h:HIALResponse"
                + " xmlns:h=\"http://www.ssha.ca/2005/HIAL\"><ClientTransactionID>" + transactionId
                + "</ClientTransactionID>" + rest + "</h:HIALResponse></o:OLISRequestResponse>");
    }

    private static String soap(String body) {
        return "<?xml version=\"1.0\" encoding=\"utf-8\"?><soap:Envelope"
                + " xmlns:soap=\"http://schemas.xmlsoap.org/soap/envelope/\"><soap:Body>" + body
                + "</soap:Body></soap:Envelope>";
    }

    private static byte[] sign(byte[] content, OlisTestCertificates signer) {
        try {
            CMSSignedDataGenerator generator = new CMSSignedDataGenerator();
            generator.addSignerInfoGenerator(new JcaSignerInfoGeneratorBuilder(
                    new JcaDigestCalculatorProviderBuilder().build())
                    .build(new JcaContentSignerBuilder("SHA1withRSA").build(signer.key()), signer.certificate()));
            generator.addCertificates(new JcaCertStore(List.of(signer.certificate())));
            CMSSignedData signed = generator.generate(new CMSProcessableByteArray(content), true);
            return signed.getEncoded();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static String sodiumReport() throws IOException {
        return OlisSyntheticMessages.read("replies/z04-sodium.hl7");
    }
}
