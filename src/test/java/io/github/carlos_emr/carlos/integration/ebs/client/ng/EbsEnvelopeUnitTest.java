/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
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
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ebs.client.ng;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import javax.xml.stream.XMLStreamException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** WSS4J action detection for Ontario encrypted bodies and attachments (#3868). */
@Tag("unit")
@Tag("mcedt")
@DisplayName("EbsEnvelope")
class EbsEnvelopeUnitTest {

    private static final String SOAP_NS = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String WSSE_NS =
            "http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd";
    private static final String XENC_NS = "http://www.w3.org/2001/04/xmlenc#";

    private BufferedInputStream replay;
    private String contentType;
    private int limit = EbsEnvelope.DEFAULT_MAX_SCAN_BYTES;

    private void givenContent(String content) {
        givenContent(content.getBytes(StandardCharsets.UTF_8));
    }

    private void givenContent(byte[] content) {
        replay = new BufferedInputStream(new ByteArrayInputStream(content));
    }

    private int inspect() throws IOException, XMLStreamException {
        return EbsEnvelope.inspect(replay, contentType, limit).encryptions();
    }

    // ---------------------------------------------------------------- action list

    @Test
    @DisplayName("should configure Timestamp and Signature only when no EncryptedKey is present")
    void shouldConfigureTimestampAndSignatureOnly_whenNoEncryptedKeyPresent() throws Exception {
        givenContent(envelope(0, false));

        assertThat(inspect()).isZero();
    }

    @Test
    @DisplayName("should configure one Encrypt action when one EncryptedKey is present")
    void shouldConfigureOneEncryptAction_whenOneEncryptedKeyPresent() throws Exception {
        givenContent(envelope(1, true));

        assertThat(inspect()).isEqualTo(1);
    }

    @Test
    @DisplayName("should configure two Encrypt actions when two EncryptedKeys are present")
    void shouldConfigureTwoEncryptActions_whenTwoEncryptedKeysPresent() throws Exception {
        givenContent(envelope(2, true));

        assertThat(inspect()).isEqualTo(2);
    }

    @ParameterizedTest(name = "{0} EncryptedKeys")
    @ValueSource(ints = {3, 4, 6, 11, EbsEnvelope.MAX_ENCRYPTED_KEYS})
    @DisplayName("should configure N Encrypt actions for N EncryptedKeys")
    void shouldConfigureNEncryptActions_forNEncryptedKeys(int keys) throws Exception {
        givenContent(envelope(keys, true));

        assertThat(inspect()).isEqualTo(keys);
    }

    @Test
    @DisplayName("should fall back to one Encrypt action when EncryptedData has no EncryptedKey")
    void shouldFallBackToOneEncryptAction_whenEncryptedDataHasNoEncryptedKey() throws Exception {
        givenContent(envelope(0, true));

        assertThat(inspect()).isEqualTo(1);
    }

    @Test
    @DisplayName("should count EncryptedKeys in the MTOM root part of a multipart response")
    void shouldCountEncryptedKeys_inMtomRootPart() throws Exception {
        String boundary = "uuid:6b4a1d7e-0e0b-4c1f-9d7c-3f1b1c2d3e4f";
        String mime = "--" + boundary + "\r\n"
                + "Content-Type: application/xop+xml; charset=UTF-8; type=\"text/xml\"\r\n"
                + "Content-Transfer-Encoding: binary\r\n"
                + "Content-ID: <root.message@example.invalid>\r\n"
                + "\r\n"
                + envelope(3, true)
                + "\r\n--" + boundary + "\r\n"
                + "Content-Type: application/octet-stream\r\n"
                + "Content-Transfer-Encoding: binary\r\n"
                + "Content-ID: <attachment-1>\r\n"
                + "\r\n"
                // Ciphertext is arbitrary bytes; it must never be handed to the XML parser.
                + "<<not xml <xenc:EncryptedKey <xenc:EncryptedKey \u0000\u0001"
                + "\r\n--" + boundary + "--\r\n";
        givenContent(mime);

        assertThat(inspect()).isEqualTo(3);
    }

    @Test
    @DisplayName("should locate the MTOM root part after a preamble using the Content-Type boundary")
    void shouldLocateRootPart_whenPreamblePrecedesFirstDelimiter() throws Exception {
        contentType = "multipart/related; type=\"application/xop+xml\"; boundary=\"MIMEBoundary_abc\"; "
                        + "start=\"<root>\"; start-info=\"text/xml\"";
        givenContent("This is a multi-part message in MIME format.\r\n"
                + "--MIMEBoundary_abc\r\n"
                + "Content-Type: application/xop+xml\r\n"
                + "Content-ID: <root>\r\n\r\n"
                + envelope(4, true)
                + "\r\n--MIMEBoundary_abc--\r\n");

        assertThat(inspect()).isEqualTo(4);
    }

    @Test
    @DisplayName("should tolerate bare LF line endings in the MIME package")
    void shouldLocateRootPart_withBareLfLineEndings() throws Exception {
        givenContent("--b1\nContent-Type: application/xop+xml\n\n"
                + envelope(2, true)
                + "\n--b1\nContent-Type: application/octet-stream\n\n<<binary>>\n--b1--\n");

        assertThat(inspect()).isEqualTo(2);
    }

    // ---------------------------------------------------------------- review follow-ups (PR #3898)

    @Test
    @DisplayName("should scan the first part when the start parameter names a later part, as the SOAP decoder does")
    void shouldUseFirstPart_whenStartNamesLaterPart() throws Exception {
        // the SOAP decoder's AttachmentDeserializer ignores start and always treats the FIRST part as the
        // envelope, so the key count must come from the first part, whatever start says.
        contentType = "multipart/related; boundary=b1; type=\"application/xop+xml\"; start=\"<soap-root@carlos>\"";
        givenContent("--b1\r\n"
                + "Content-Type: application/octet-stream\r\n"
                + "Content-ID: <attachment-1>\r\n\r\n"
                + envelope(9, true)
                + "\r\n--b1\r\n"
                + "Content-Type: application/xop+xml\r\n"
                + "Content-ID: <soap-root@carlos>\r\n\r\n"
                + envelope(3, true)
                + "\r\n--b1--");

        assertThat(inspect()).isEqualTo(9);
    }

    @Test
    @DisplayName("should accept a first part whose Content-ID differs from the start parameter")
    void shouldUseFirstPart_whenStartDiffersFromFirstPartContentId() throws Exception {
        // A gateway may label its root part differently from start; the SOAP decoder accepts that, so must we.
        contentType = "multipart/related; boundary=b1; start=\"<rootpart@soapui.org>\"";
        givenContent("--b1\r\nContent-Type: application/xop+xml\r\n"
                + "Content-ID: <root.message@example.invalid>\r\n\r\n"
                + envelope(2, true)
                + "\r\n--b1--\r\n");

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should accept a first part with no Content-ID when start is present")
    void shouldUseFirstPart_whenRootPartHasNoContentId() throws Exception {
        contentType = "multipart/related; boundary=b1; start=\"<root>\"";
        givenContent("--b1\r\nContent-Type: application/xop+xml\r\n\r\n" + envelope(3, true) + "\r\n--b1--\r\n");

        assertThat(inspect()).isEqualTo(3);
    }

    @Test
    @DisplayName("should scan the first part with an unquoted start parameter and a folded Content-ID")
    void shouldUseFirstPart_withUnquotedStartAndFoldedContentId() throws Exception {
        contentType = "Multipart/Related;BOUNDARY=b1;start=soap-root@carlos";
        givenContent("--b1\r\n"
                + "Content-Type: application/xop+xml\r\n"
                + "content-id:\r\n <soap-root@carlos>\r\n\r\n"
                + envelope(2, true)
                + "\r\n--b1\r\n"
                + "Content-ID: <other>\r\n\r\n"
                + "binary\r\n"
                + "--b1--\r\n");

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should configure WSS4J and restore every byte when an attachment after the root is truncated")
    void shouldLeaveAttachmentValidationToDecoder_whenAttachmentAfterRootIsTruncated() throws Exception {
        // Contract: only the root part is validated here; the SOAP decoder's AttachmentDeserializer and WSS4J
        // reject broken attachments downstream, so they must still receive the original bytes.
        String mime = "--b1\r\nContent-Type: application/xop+xml\r\n\r\n"
                + envelope(2, true)
                + "\r\n--b1\r\nContent-Type: application/octet-stream\r\n\r\n<<truncated ciphertext";
        contentType = "multipart/related; boundary=b1";
        givenContent(mime);

        assertThat(inspect()).isEqualTo(2);
        assertThat(replay.readAllBytes()).isEqualTo(mime.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("should use the first part when the start parameter is absent")
    void shouldUseFirstPart_whenStartParameterAbsent() throws Exception {
        contentType = "multipart/related; boundary=\"b1\"";
        givenContent("--b1\r\nContent-ID: <x>\r\n\r\n"
                + envelope(1, true)
                + "\r\n--b1\r\nContent-ID: <y>\r\n\r\n"
                + envelope(5, true)
                + "\r\n--b1--\r\n");

        assertThat(inspect()).isEqualTo(1);
    }

    @Test
    @DisplayName("should scan the first part when no part matches the start parameter")
    void shouldUseFirstPart_whenNoPartMatchesStartParameter() throws Exception {
        contentType = "multipart/related; boundary=b1; start=\"<missing>\"";
        givenContent("--b1\r\nContent-ID: <root>\r\n\r\n" + envelope(1, true) + "\r\n--b1--\r\n");

        assertThat(inspect()).isEqualTo(1);
    }

    @Test
    @DisplayName("should not treat a line that only starts with the delimiter as a delimiter")
    void shouldKeepRootPartIntact_whenLineOnlyStartsWithDelimiter() throws Exception {
        String rootWithLookalikes = envelope(2, true).replace("<s:Body>",
                "<s:Body><note>\r\n--b1-not-a-delimiter\r\n--b1--x\r\n--b1 x\r\n</note>");
        givenContent("--b1-preamble-lookalike\r\n"
                + "--b1\r\nContent-Type: application/xop+xml\r\n\r\n"
                + rootWithLookalikes
                + "\r\n--b1 \t\r\n"
                + "Content-Type: application/octet-stream\r\n\r\n<<binary>>\r\n--b1--");
        contentType = "multipart/related; boundary=b1";

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should reject non-whitespace content after a plain SOAP Envelope")
    void shouldRejectMessage_whenContentFollowsPlainEnvelope() throws Exception {
        givenContent(envelope(1, true) + "\r\ntrailing-garbage");

        assertThatThrownBy(this::inspect).isInstanceOfAny(IOException.class, XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject a second element after a plain SOAP Envelope")
    void shouldRejectMessage_whenElementFollowsPlainEnvelope() throws Exception {
        givenContent(envelope(1, true) + "<extra/>");

        assertThatThrownBy(this::inspect).isInstanceOfAny(IOException.class, XMLStreamException.class);
    }

    @Test
    @DisplayName("should accept whitespace and comments after a plain SOAP Envelope")
    void shouldAcceptXmlEpilog_afterPlainEnvelope() throws Exception {
        givenContent(envelope(2, true) + "\r\n  <!-- epilog -->\r\n<?pi data?>\n");

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should use the Content-Type boundary when the MIME preamble starts with an angle bracket")
    void shouldParseMime_whenPreambleStartsWithAngleBracket() throws Exception {
        contentType = "multipart/related; boundary=b1";
        givenContent("<not the envelope, just a preamble>\r\n"
                + "--b1\r\nContent-Type: application/xop+xml\r\n\r\n"
                + envelope(3, true)
                + "\r\n--b1--\r\n");

        assertThat(inspect()).isEqualTo(3);
    }

    @Test
    @DisplayName("should use the Content-Type boundary when the MIME preamble starts with dashes")
    void shouldParseMime_whenPreambleStartsWithDashes() throws Exception {
        contentType = "multipart/related; boundary=b1";
        givenContent("--- preamble text ---\r\n"
                + "--b1\r\nContent-Type: application/xop+xml\r\n\r\n"
                + envelope(2, true)
                + "\r\n--b1--\r\n");

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should not sniff MIME when the Content-Type says plain XML")
    void shouldRejectMessage_whenPlainContentTypeBodyLooksLikeMime() throws Exception {
        contentType = "text/xml; charset=UTF-8";
        givenContent("--b1\r\nContent-Type: application/xop+xml\r\n\r\n" + envelope(1, true) + "\r\n--b1--\r\n");

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("should treat XML content as the already-extracted root when a multipart type has no delimiter")
    void shouldScanXml_whenMultipartTypeButStreamIsAlreadyRootPart() throws Exception {
        contentType = "multipart/related; boundary=b1; start=\"<root>\"";
        givenContent(envelope(2, true));

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should reject a multipart Content-Type without a boundary")
    void shouldRejectMessage_whenMultipartContentTypeHasNoBoundary() throws Exception {
        contentType = "multipart/related; type=\"application/xop+xml\"";
        givenContent("--b1\r\n\r\n" + envelope(1, true) + "\r\n--b1--\r\n");

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("should strip only the real start parameter before handing the type to Jakarta")
    void shouldKeepQuotedParameters_whenIgnoringGatewayStart() throws Exception {
        String before = "multipart/related; boundary=\"b;start=inside\"; type=\"application/xop+xml\"";
        String after = "; start-info=\"text/xml; note=\\\"x;y\\\"\"";
        var parsed = EbsEnvelope.parseContentType(before + "; StArT = soap-root@carlos" + after + "; start=\"<r>\"");

        assertThat(parsed.withoutStart()).isEqualTo(before + after);
        var mime = new jakarta.activation.MimeType(parsed.withoutStart());
        assertThat(mime.getParameter("boundary")).isEqualTo("b;start=inside");
        assertThat(mime.getParameter("start-info")).isEqualTo("text/xml; note=\"x;y\"");
        assertThat(mime.getParameter("start")).isNull();
    }

    @Test
    @DisplayName("should leave unrelated invalid parameters for Jakarta to reject")
    void shouldRetainInvalidType_whenIgnoringGatewayStart() throws Exception {
        var parsed = EbsEnvelope.parseContentType("multipart/related; start=root@carlos; type=a@b; boundary=b1");

        assertThat(parsed.withoutStart()).isEqualTo("multipart/related; type=a@b; boundary=b1");
        assertThatThrownBy(() -> new jakarta.activation.MimeType(parsed.withoutStart()))
                .isInstanceOf(jakarta.activation.MimeTypeParseException.class);
    }

    @Test
    @DisplayName("should not split Content-Type parameters on quoted separators")
    void shouldParseQuotedParameters_withEmbeddedSeparators() throws Exception {
        Map<String, String> params = EbsEnvelope.parseContentTypeParameters(
                "multipart/related; type=\"a; boundary=wrong\"; Boundary=\"right\\\"q\"; start=<r>");

        assertThat(params)
                .containsEntry("type", "a; boundary=wrong")
                .containsEntry("boundary", "right\"q")
                .containsEntry("start", "<r>");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "multipart/related; boundary=\"b1",
            "multipart/related; boundary=\"b1\\\"",
            "multipart/related; start=\"<root>; boundary=b1",
            "multipart/related; boundary=\""})
    @DisplayName("should reject a Content-Type whose quoted parameter has no closing quote")
    void shouldRejectContentType_whenQuotedParameterIsUnterminated(String contentType) throws Exception {
        assertThatThrownBy(() -> EbsEnvelope.parseContentTypeParameters(contentType))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("unterminated quoted parameter");
    }

    @Test
    @DisplayName("should parse a quoted boundary and one with an escaped quote")
    void shouldParseQuotedBoundary_withAndWithoutEscapedQuote() throws Exception {
        assertThat(EbsEnvelope.parseContentTypeParameters("multipart/related; boundary=\"b1\""))
                .containsEntry("boundary", "b1");
        assertThat(EbsEnvelope.parseContentTypeParameters(
                "multipart/related; boundary=\"b\\\"1\"; start=\"<r>\""))
                .containsEntry("boundary", "b\"1")
                .containsEntry("start", "<r>");
    }

    @Test
    @DisplayName("should reject the message when its multipart boundary quote is unterminated")
    void shouldRejectMessage_whenBoundaryQuoteIsUnterminated() throws Exception {
        contentType = "multipart/related; boundary=\"b1";
        givenContent("--b1\r\nContent-Type: application/xop+xml\r\n\r\n" + envelope(1, true)
                + "\r\n--b1--\r\n");

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class)
                .hasMessageContaining("unterminated quoted parameter");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "multipart/related; foo; boundary=b1",
            "multipart/related;foo;boundary=b1",
            "multipart/related; foo ;; bar; boundary=b1; baz",
            "multipart/related; boundary=b1; foo"})
    @DisplayName("should skip parameters without '=' and terminate")
    void shouldSkipParametersWithoutAssignment_forMalformedContentType(String contentType) throws Exception {
        Map<String, String> params = assertTimeoutPreemptively(Duration.ofSeconds(5),
                () -> EbsEnvelope.parseContentTypeParameters(contentType));

        assertThat(params).containsOnlyKeys("boundary").containsEntry("boundary", "b1");
    }

    @Test
    @DisplayName("should detect keys when the Content-Type has a parameter without '='")
    void shouldCountEncryptedKeys_whenContentTypeHasParameterWithoutAssignment() throws Exception {
        contentType = "multipart/related; foo; boundary=b1";
        givenContent("--b1\r\nContent-Type: application/xop+xml\r\n\r\n" + envelope(2, true)
                + "\r\n--b1--\r\n");

        int count = assertTimeoutPreemptively(Duration.ofSeconds(5), this::inspect);

        assertThat(count).isEqualTo(2);
    }

    @Test
    @DisplayName("should ignore EncryptedKey text in comments, CDATA, the Body and foreign namespaces")
    void shouldIgnoreNonElementEncryptedKeyMarkers_forRobustCounting() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<s:Envelope xmlns:s=\"" + SOAP_NS + "\">"
                + "<s:Header><w:Security xmlns:w=\"" + WSSE_NS + "\" xmlns:e=\"" + XENC_NS + "\">"
                + "<!-- <xenc:EncryptedKey> -->"
                + "<note><![CDATA[<xenc:EncryptedKey>]]></note>"
                + "<other:EncryptedKey xmlns:other=\"urn:not-xenc\"/>"
                + "<e:EncryptedKey Id=\"EK-1\"><e:CipherData/>"
                + "<e:ReferenceList><e:DataReference URI=\"#ED-1\"/></e:ReferenceList></e:EncryptedKey>"
                + "</w:Security></s:Header>"
                + "<s:Body><e:EncryptedKey xmlns:e=\"" + XENC_NS + "\"/></s:Body>"
                + "</s:Envelope>";
        givenContent(xml);

        assertThat(inspect()).isEqualTo(1);
    }

    @Test
    @DisplayName("should count a header EncryptedData with an embedded key once, not the nested key")
    void shouldCountHeaderEncryptedDataNotNestedKey_whenKeyIsEmbeddedInKeyInfo() throws Exception {
        // WSS4J dispatches the direct EncryptedData (one result, via its embedded key) and the
        // direct EncryptedKey with references (one result). The nested key is never dispatched.
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<s:Envelope xmlns:s=\"" + SOAP_NS + "\">"
                + "<s:Header><w:Security xmlns:w=\"" + WSSE_NS + "\" xmlns:e=\"" + XENC_NS + "\">"
                + "<e:EncryptedData Id=\"ED-hdr\"><ds:KeyInfo xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\">"
                + "<e:EncryptedKey Id=\"EK-nested\"/></ds:KeyInfo></e:EncryptedData>"
                + "<e:EncryptedKey Id=\"EK-top\"><e:CipherData/>"
                + "<e:ReferenceList><e:DataReference URI=\"#ED-body\"/></e:ReferenceList></e:EncryptedKey>"
                + "</w:Security></s:Header>"
                + "<s:Body><e:EncryptedData xmlns:e=\"" + XENC_NS + "\" Id=\"ED-body\"/></s:Body>"
                + "</s:Envelope>";
        givenContent(xml);

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should not count a key-transport-only EncryptedKey that has no ReferenceList")
    void shouldNotCountEncryptedKey_whenItHasNoReferenceList() throws Exception {
        // WSS4J skips an Encrypt result with no data references (WSHandler.checkReceiverResultsAnyOrder).
        String xml = envelope(1, true).replace("</wsse:Security>",
                "<xenc:EncryptedKey Id=\"EK-transport\"><xenc:CipherData/></xenc:EncryptedKey></wsse:Security>");
        givenContent(xml);

        assertThat(inspect()).isEqualTo(1);
    }

    @Test
    @DisplayName("should not count an EncryptedKey whose ReferenceList is wrapped in another element")
    void shouldNotCountEncryptedKey_whenReferenceListIsWrapped() throws Exception {
        // EncryptedKeyProcessor reads ReferenceList only as a direct child of the key, so a
        // wrapped list decrypts nothing: WSS4J skips the key, and no Encrypt action may be
        // configured for it. No EncryptedData anywhere, so the legacy fallback stays off.
        String xml = envelope(0, false).replace("</wsse:Security>",
                "<xenc:EncryptedKey Id=\"EK-wrapped\"><xenc:CipherData/>"
                + "<wrap><xenc:ReferenceList><xenc:DataReference URI=\"#ED-0\"/></xenc:ReferenceList></wrap>"
                + "</xenc:EncryptedKey></wsse:Security>");
        givenContent(xml);

        assertThat(inspect()).isZero();
    }

    @Test
    @DisplayName("should not treat a DataReference nested below the list's children as a reference")
    void shouldNotCountNestedDataReference_whenItIsNotAListChild() throws Exception {
        // decryptDataRefs walks the list's direct children only.
        String xml = envelope(0, false).replace("</wsse:Security>",
                "<xenc:EncryptedKey Id=\"EK-deep\"><xenc:CipherData/>"
                + "<xenc:ReferenceList><note><xenc:DataReference URI=\"#ED-0\"/></note></xenc:ReferenceList>"
                + "</xenc:EncryptedKey></wsse:Security>");
        givenContent(xml);

        assertThat(inspect()).isZero();
    }

    @Test
    @DisplayName("should read only the first ReferenceList of an EncryptedKey, as WSS4J does")
    void shouldIgnoreSecondReferenceList_whenKeyHasTwoLists() throws Exception {
        // getDirectChildElement returns the first list only. The key decrypts the body via that
        // list (one result); the second list's reference to the header EncryptedData is never
        // followed, so WSS4J dispatches that EncryptedData separately (a second result).
        String xml = envelope(0, true).replace("</wsse:Security>",
                "<xenc:EncryptedKey Id=\"EK-two-lists\"><xenc:CipherData/>"
                + "<xenc:ReferenceList><xenc:DataReference URI=\"#ED-0\"/></xenc:ReferenceList>"
                + "<xenc:ReferenceList><xenc:DataReference URI=\"#ED-extra\"/></xenc:ReferenceList>"
                + "</xenc:EncryptedKey>"
                + "<xenc:EncryptedData Id=\"ED-extra\"><ds:KeyInfo xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\"/>"
                + "</xenc:EncryptedData></wsse:Security>");
        givenContent(xml);

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should count a standalone ReferenceList in the Security header")
    void shouldCountStandaloneReferenceList_whenKeyCarriesNoReferences() throws Exception {
        String xml = envelope(0, true).replace("</wsse:Security>",
                "<xenc:EncryptedKey Id=\"EK-transport\"><xenc:CipherData/></xenc:EncryptedKey>"
                + "<xenc:ReferenceList><xenc:DataReference URI=\"#ED-0\"/></xenc:ReferenceList></wsse:Security>");
        givenContent(xml);

        assertThat(inspect()).isEqualTo(1);
    }

    @Test
    @DisplayName("should count a header EncryptedData that no key references, but not one that is referenced")
    void shouldCountUnreferencedHeaderEncryptedData_whenNoKeyReferencesIt() throws Exception {
        // envelope(3): three keys, and the two attachment EncryptedData in the header are
        // referenced by keys 1 and 2 (removed by WSS4J after decryption, so never dispatched).
        // An extra unreferenced one is dispatched to EncryptedDataProcessor: one more result.
        String xml = envelope(3, true).replace("</wsse:Security>",
                "<xenc:EncryptedData Id=\"ED-extra\"><ds:KeyInfo xmlns:ds=\"http://www.w3.org/2000/09/xmldsig#\"/>"
                + "</xenc:EncryptedData></wsse:Security>");
        givenContent(xml);

        assertThat(inspect()).isEqualTo(4);
    }

    @Test
    void shouldIgnoreEmptyReferenceList_whenNoDataIsEncrypted() throws Exception {
        givenContent(envelope(0, false).replace("</wsse:Security>",
                "<xenc:ReferenceList/></wsse:Security>"));

        assertThat(inspect()).isZero();
    }

    @Test
    void shouldIgnoreNestedDataReference_whenItIsNotAListChild() throws Exception {
        givenContent(envelope(0, false).replace("</wsse:Security>",
                "<xenc:EncryptedKey><xenc:EncryptionProperties><xenc:DataReference URI=\"#ignored\"/>"
                + "</xenc:EncryptionProperties></xenc:EncryptedKey></wsse:Security>"));

        assertThat(inspect()).isZero();
    }

    @Test
    void shouldRejectExcessiveReferenceLists_whenTheirResultsWouldBeEmpty() throws Exception {
        givenContent(envelope(0, false).replace("</wsse:Security>",
                "<xenc:ReferenceList/>".repeat(EbsEnvelope.MAX_ENCRYPTED_KEYS + 1)
                + "</wsse:Security>"));

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    @Test
    void shouldIgnoreLaterKeyReferenceLists_whenTheFirstListIsEmpty() throws Exception {
        givenContent(envelope(0, false).replace("</wsse:Security>",
                "<xenc:EncryptedKey><xenc:ReferenceList/>"
                + "<xenc:ReferenceList><xenc:DataReference URI=\"#ignored\"/></xenc:ReferenceList>"
                + "</xenc:EncryptedKey></wsse:Security>"));

        assertThat(inspect()).isZero();
    }

    // ---------------------------------------------------------------- stream handling

    @Test
    @DisplayName("should restore a readable copy of the message stream for the SOAP decoder")
    void shouldRestoreMessageStream_afterDetection() throws Exception {
        String xml = envelope(2, true);
        givenContent(xml);

        inspect();

        assertThat(new String(replay.readAllBytes(), StandardCharsets.UTF_8)).isEqualTo(xml);
    }

    @Test
    void shouldRejectEmptyResponse() throws Exception {
        givenContent("   ");
        assertThatThrownBy(this::inspect).isInstanceOf(IOException.class);
    }

    // ---------------------------------------------------------------- bound and fail-fast

    @Test
    @DisplayName("should reject the message when EncryptedKeys exceed the bound")
    void shouldRejectMessage_whenEncryptedKeysExceedBound() throws Exception {
        givenContent(envelope(EbsEnvelope.MAX_ENCRYPTED_KEYS + 1, true));

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class)
                .hasMessageContaining("maximum of " + EbsEnvelope.MAX_ENCRYPTED_KEYS);
    }

    @Test
    @DisplayName("should reject the message when key-transport-only EncryptedKeys exceed the bound")
    void shouldRejectMessage_whenUncountedEncryptedKeysExceedBound() throws Exception {
        // A key without a ReferenceList predicts no Encrypt result, but WSS4J still performs an
        // RSA unwrap for each direct key, so the DoS bound must count them too.
        StringBuilder keys = new StringBuilder();
        for (int i = 0; i <= EbsEnvelope.MAX_ENCRYPTED_KEYS; i++) {
            keys.append("<xenc:EncryptedKey Id=\"EK-transport-").append(i).append("\"><xenc:CipherData/></xenc:EncryptedKey>");
        }
        givenContent(envelope(0, false).replace("</wsse:Security>", keys + "</wsse:Security>"));

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class)
                .hasMessageContaining("maximum of " + EbsEnvelope.MAX_ENCRYPTED_KEYS);
    }

    @Test
    @DisplayName("should reject the message when the XML is not well-formed")
    void shouldRejectMessage_whenXmlIsMalformed() throws Exception {
        givenContent("<s:Envelope xmlns:s=\"" + SOAP_NS + "\"><s:Header><unclosed></s:Header></s:Envelope>");

        assertThatThrownBy(this::inspect)
                .isInstanceOf(XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject the message when the Envelope is truncated")
    void shouldRejectMessage_whenEnvelopeIsTruncated() throws Exception {
        String full = envelope(2, true);
        givenContent(full.substring(0, full.indexOf("</s:Header>")));

        assertThatThrownBy(this::inspect).isInstanceOfAny(IOException.class, XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject the message when the root element is not a SOAP Envelope")
    void shouldRejectMessage_whenRootIsNotSoapEnvelope() throws Exception {
        givenContent("<html><body>Service unavailable</body></html>");

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("should reject the message when it contains a DOCTYPE")
    void shouldRejectMessage_whenDoctypePresent() throws Exception {
        givenContent("<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY e \"EncryptedKey\">]>"
                + envelope(1, true).replace("<?xml version=\"1.0\" encoding=\"UTF-8\"?>", ""));

        assertThatThrownBy(this::inspect).isInstanceOfAny(IOException.class, XMLStreamException.class);
    }

    @Test
    @DisplayName("should reject the message when the content is neither XML nor MIME")
    void shouldRejectMessage_whenContentIsNeitherXmlNorMime() throws Exception {
        givenContent("HTTP garbage");

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("should reject the message when the MIME root part is not terminated")
    void shouldRejectMessage_whenMimeRootPartIsUnterminated() throws Exception {
        givenContent("--boundary\r\nContent-Type: application/xop+xml\r\n\r\n" + envelope(1, true));

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("should reject the message when the MIME boundary line is malformed")
    void shouldRejectMessage_whenMimeBoundaryIsMalformed() throws Exception {
        givenContent("--" + "x".repeat(200) + "\r\n\r\n" + envelope(1, true));

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("should reject the message when reading the stream fails")
    void shouldRejectMessage_whenStreamReadFails() throws Exception {
        InputStream failing = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("connection reset");
            }
        };
        replay = new BufferedInputStream(failing);

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class);
    }

    // ---------------------------------------------------------------- scan limit and replay cache

    @Test
    @DisplayName("should reject a plain envelope larger than the scan limit without echoing content")
    void shouldRejectMessage_whenPlainEnvelopeExceedsScanLimit() throws Exception {
        limit = 256;
        givenContent(envelope(1, true));

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class)
                .hasMessageContaining("scan size limit")
                .hasMessageNotContaining("Envelope")
                .hasMessageNotContaining("EK-");
    }

    @Test
    void shouldCountUtf8BomTowardScanLimit_whenReadingPlainXml() throws Exception {
        String xml = "\uFEFF" + envelope(1, true);
        limit = xml.getBytes(StandardCharsets.UTF_8).length - 1;
        givenContent(xml);

        assertThatThrownBy(this::inspect).isInstanceOf(IOException.class).hasMessageContaining("scan size limit");
    }

    @Test
    void shouldSkipOnlyTheXmlBom_whenAttachmentStartsWithTheSameBytes() throws Exception {
        String header = "--b1\r\nContent-Type: application/xop+xml\r\n\r\n";
        String xml = envelope(2, true);
        String tail = "\r\n--b1\r\nContent-Type: application/octet-stream\r\n\r\n\uFEFFdata\r\n--b1--\r\n";
        givenContent(header + "\uFEFF" + xml + tail);

        var inspection = EbsEnvelope.inspect(replay, "multipart/related; boundary=b1", limit);

        assertThat(inspection.encryptions()).isEqualTo(2);
        try (var stream = inspection.replay()) {
            assertThat(stream.readAllBytes()).containsExactly((header + xml + tail).getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    @DisplayName("should accept a plain envelope that exactly fills the scan limit")
    void shouldAcceptEnvelope_whenEntityExactlyFillsScanLimit() throws Exception {
        String xml = envelope(2, true);
        limit = xml.getBytes(StandardCharsets.UTF_8).length;
        givenContent(xml);

        assertThat(inspect()).isEqualTo(2);
    }

    @Test
    @DisplayName("should reject a MIME package whose root part does not end within the scan limit")
    void shouldRejectMessage_whenMimeRootPartExceedsScanLimit() throws Exception {
        limit = 256;
        contentType = "multipart/related; boundary=b1";
        givenContent("--b1\r\nContent-Type: application/xop+xml\r\n\r\n" + envelope(1, true)
                + "\r\n--b1--\r\n");

        assertThatThrownBy(this::inspect)
                .isInstanceOf(IOException.class)
                .hasMessageContaining("scan size limit")
                .hasMessageNotContaining("EK-");
    }

    @Test
    @DisplayName("should detect keys and replay every byte when an attachment extends beyond the scan limit")
    void shouldDetectKeysAndReplayEveryByte_whenAttachmentExtendsBeyondScanLimit() throws Exception {
        limit = 4096;
        byte[] mime = mimeWithBinaryAttachment(3, 256 * 1024);
        contentType = "multipart/related; boundary=b1";
        givenContent(mime);

        assertThat(inspect()).isEqualTo(3);
        try (InputStream stream = replay) {
            assertThat(stream.readAllBytes()).isEqualTo(mime);
        }
    }

    private static byte[] mimeWithBinaryAttachment(int keys, int attachmentSize) {
        byte[] attachment = new byte[attachmentSize];
        new Random(3868).nextBytes(attachment);
        byte[] head = ("--b1\r\nContent-Type: application/xop+xml\r\nContent-ID: <root>\r\n\r\n"
                + envelope(keys, true)
                + "\r\n--b1\r\nContent-Type: application/octet-stream\r\nContent-ID: <att1>\r\n\r\n")
                .getBytes(StandardCharsets.UTF_8);
        byte[] tail = "\r\n--b1--\r\n".getBytes(StandardCharsets.UTF_8);
        byte[] all = Arrays.copyOf(head, head.length + attachment.length + tail.length);
        System.arraycopy(attachment, 0, all, head.length, attachment.length);
        System.arraycopy(tail, 0, all, head.length + attachment.length, tail.length);
        return all;
    }

    /**
     * Builds a synthetic MCEDT-shaped response: {@code keys} EncryptedKey blocks in the Security
     * header (the first for the body, the rest for attachments), each with a ReferenceList to its
     * EncryptedData; the attachments' EncryptedData sit in the Security header (SwA profile) and
     * the body's in the Body, when requested. No real data.
     */
    private static String envelope(int keys, boolean encryptedBody) {
        StringBuilder sb = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
                .append("<s:Envelope xmlns:s=\"").append(SOAP_NS).append("\">")
                .append("<s:Header>")
                .append("<wsse:Security xmlns:wsse=\"").append(WSSE_NS)
                .append("\" xmlns:xenc=\"").append(XENC_NS).append("\" s:mustUnderstand=\"1\">")
                .append("<wsu:Timestamp xmlns:wsu=\"urn:wsu\"/>");
        for (int i = 0; i < keys; i++) {
            sb.append("<xenc:EncryptedKey Id=\"EK-").append(i).append("\">")
                    .append("<xenc:CipherData><xenc:CipherValue>AAAA</xenc:CipherValue></xenc:CipherData>")
                    .append("<xenc:ReferenceList><xenc:DataReference URI=\"#ED-").append(i)
                    .append("\"/></xenc:ReferenceList>")
                    .append("</xenc:EncryptedKey>");
            if (i > 0) {
                sb.append("<xenc:EncryptedData Id=\"ED-").append(i)
                        .append("\" Type=\"http://docs.oasis-open.org/wss/oasis-wss-SwAProfile-1.1#Attachment-Content-Only\"/>");
            }
        }
        sb.append("</wsse:Security></s:Header><s:Body>");
        if (encryptedBody) {
            sb.append("<xenc:EncryptedData xmlns:xenc=\"").append(XENC_NS).append("\" Id=\"ED-0\"/>");
        }
        return sb.append("</s:Body></s:Envelope>").toString();
    }
}
