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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.olis.config.OlisTransportException;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;
import java.util.regex.Pattern;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.apache.logging.log4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

/**
 * Hardened SOAP 1.1 {@code HIALRequest} / {@code HIALResponse} XML codec for the HL7 interface of
 * Ontario Health's OLIS (Interface Specification R01.33, 11.5 to 11.7).
 *
 * <p>All DOM parsers disable DOCTYPE declarations ({@code disallow-doctype-decl=true}), external
 * general/parameter entities, external DTD loading, XInclude, and entity expansion, and enforce
 * bounded payload ceilings (default 10 MiB, hard maximum 25 MiB).</p>
 *
 * @since 2026-12-20
 */
public final class OlisSoapEnvelopeCodec {

    /** SOAP 1.1 envelope XML namespace. */
    public static final String SOAP_11_NS = "http://schemas.xmlsoap.org/soap/envelope/";

    /** Namespace of the OLIS web service operation; it differs from {@link #HIAL_NS} by the closing slash. */
    static final String SERVICE_NS = "http://www.ssha.ca/2005/HIAL/";

    /** Namespace of the messages inside the operation. */
    public static final String HIAL_NS = "http://www.ssha.ca/2005/HIAL";

    /** Required SOAP 1.1 {@code SOAPAction} header for OLIS requests. */
    public static final String OLIS_SOAP_ACTION = "http://www.ssha.ca/2005/HIAL/OLIS/OLISRequest";

    /** Default maximum inbound SOAP response payload size (10 MiB). */
    public static final int DEFAULT_MAX_RESPONSE_BYTES = 10 * 1024 * 1024;

    /** Hard ceiling for inbound SOAP response payload size (25 MiB). */
    public static final int HARD_MAX_RESPONSE_BYTES = 25 * 1024 * 1024;

    private static final Logger LOGGER = MiscUtils.getLogger();

    private static final Pattern ERROR_NUMBER = Pattern.compile("[0-9]{1,9}");

    /** The severity of an entry in the error list that leaves the answer valid; the other one is {@code Error}. */
    private static final String WARNING = "Warning";

    private static final Pattern UTF_16_DECLARATION =
            Pattern.compile("encoding\\s*=\\s*[\"'](?i:utf-16)");

    private OlisSoapEnvelopeCodec() {
    }

    /**
     * Writes the {@code Request} message that is signed (specification R01.33, 11.7.2). The specification requires
     * the CDATA section.
     *
     * @param hl7 String HL7 query
     * @return byte[] XML in UTF-8
     */
    static byte[] requestMessage(String hl7) {
        String text = stripIllegalXml10Chars(hl7).replace("]]>", "]]]]><![CDATA[>");
        return ("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Request xmlns=\"" + HIAL_NS + "\"><Content><![CDATA["
                + text + "]]></Content></Request>").getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Builds the SOAP 1.1 request of the web service description (specification R01.33, 11.7.1): the elements
     * inside {@code HIALRequest} are in no namespace.
     *
     * @param clientTransactionId String transaction ID, equal to MSH-10 of the query
     * @param signedRequest       byte[] PKCS#7 signed data around the {@code Request} message
     * @return Document SOAP 1.1 DOM document
     */
    static Document buildSoap11RequestDocument(String clientTransactionId, byte[] signedRequest) {
        Document doc = newHardenedDocumentBuilder().newDocument();
        Element envelope = doc.createElementNS(SOAP_11_NS, "soapenv:Envelope");
        envelope.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:soapenv", SOAP_11_NS);
        envelope.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:olis", SERVICE_NS);
        envelope.setAttributeNS(XMLConstants.XMLNS_ATTRIBUTE_NS_URI, "xmlns:hial", HIAL_NS);
        doc.appendChild(envelope);

        Element header = doc.createElementNS(SOAP_11_NS, "soapenv:Header");
        envelope.appendChild(header);

        Element body = doc.createElementNS(SOAP_11_NS, "soapenv:Body");
        envelope.appendChild(body);

        Element operation = doc.createElementNS(SERVICE_NS, "olis:OLISRequest");
        body.appendChild(operation);
        Element hialRequest = doc.createElementNS(HIAL_NS, "hial:HIALRequest");
        operation.appendChild(hialRequest);

        Element signed = doc.createElementNS(null, "SignedRequest");
        hialRequest.appendChild(signed);
        appendChildText(doc, signed, "SignedData", Base64.getEncoder().encodeToString(signedRequest));
        appendChildText(doc, hialRequest, "ClientTransactionID", clientTransactionId);

        return doc;
    }

    /**
     * Reads the outer layer of a SOAP 1.1 answer using a hardened, XXE-proof DOM parser while enforcing the
     * configured payload byte cap (never exceeding {@value #HARD_MAX_RESPONSE_BYTES}).
     *
     * @param rawBytes         byte[] raw SOAP XML bytes
     * @param maxResponseBytes int caller-configured byte ceiling (bounded to hard cap)
     * @return OlisSoapReply SOAP fault or still unchecked signed message
     * @throws OlisTransportException if payload exceeds cap, contains DOCTYPE/XXE, is malformed XML, or is neither
     */
    public static OlisSoapReply parseSoap11Response(byte[] rawBytes, int maxResponseBytes) {
        int effectiveCap = maxResponseBytes <= 0
                ? DEFAULT_MAX_RESPONSE_BYTES
                : Math.min(maxResponseBytes, HARD_MAX_RESPONSE_BYTES);
        if (rawBytes == null || rawBytes.length == 0) {
            throw new OlisTransportException("SOAP_EMPTY_RESPONSE", "EMPTY_RESPONSE",
                    "OLIS SOAP response body was empty");
        }
        if (rawBytes.length > effectiveCap) {
            throw new OlisTransportException(OlisFailureCause.RESPONSE_TOO_LARGE, "RESPONSE_TOO_LARGE",
                    "OLIS SOAP response exceeded configured size cap");
        }

        return readBoundedResponse(new InputSource(new ByteArrayInputStream(rawBytes)));
    }

    /** Read only after the HTTP entity has passed the byte cap, without reserializing Metro's SOAP envelope. */
    @SuppressFBWarnings(
            value = "XXE_DOCUMENT",
            justification = "newHardenedDocumentBuilder() disables DOCTYPE, external entities, and external DTD/schema")
    static OlisSoapReply readBoundedResponse(InputSource response) {
        Document doc;
        try {
            doc = newHardenedDocumentBuilder().parse(response);
        } catch (SAXException | IOException ex) {
            throw new OlisTransportException("SOAP_XML_PARSE_ERROR", "XML_PARSE_ERROR",
                    "OLIS SOAP XML response could not be parsed safely", ex);
        }

        Element root = doc.getDocumentElement();
        if (root == null || !"Envelope".equals(root.getLocalName()) || !SOAP_11_NS.equals(root.getNamespaceURI())) {
            throw new OlisTransportException("SOAP_INVALID_ENVELOPE", "INVALID_ENVELOPE",
                    "Expected an OLIS SOAP 1.1 Envelope");
        }

        NodeList bodies = root.getElementsByTagNameNS(SOAP_11_NS, "Body");
        if (bodies.getLength() != 1 || bodies.item(0).getParentNode() != root) {
            throw new OlisTransportException("SOAP_MISSING_BODY", "MISSING_BODY",
                    "Expected one SOAP 1.1 Body directly inside the OLIS Envelope");
        }
        Element body = (Element) bodies.item(0);

        Element fault = findFirstElementByLocalName(body, "Fault");
        if (fault != null) {
            String faultCode = extractTextByLocalName(fault, "faultcode");
            return new OlisSoapReply(sanitizeNonPhiToken(
                    faultCode == null ? null : faultCode.substring(faultCode.lastIndexOf(':') + 1),
                    OlisFailureCause.SOAP_FAULT), null, null);
        }

        Element hialResponse = findFirstElementByLocalName(body, "HIALResponse");
        if (hialResponse == null) {
            throw missingPayload();
        }
        return new OlisSoapReply(null,
                extractTextByLocalName(hialResponse, "ClientTransactionID"),
                extractTextByLocalName(hialResponse, "SignedData"));
    }

    /**
     * Reads the {@code Response} message that was inside the signature (specification R01.33, 11.7.7).
     *
     * @param message byte[] XML whose signature was checked
     * @return String HL7 message with carriage returns between its segments, as OLIS wrote it
     * @throws OlisTransportException when OLIS reports an error, or when there is no HL7 message
     */
    @SuppressFBWarnings(
            value = "XXE_DOCUMENT",
            justification = "newHardenedDocumentBuilder() disables DOCTYPE, external entities, and external DTD/schema")
    static String hl7Of(byte[] message) {
        Element response;
        try {
            // newHardenedDocumentBuilder() refuses DOCTYPE and external entities (XXE_DOCUMENT).
            response = newHardenedDocumentBuilder().parse(sourceOf(message)).getDocumentElement();
        } catch (SAXException | IOException ex) {
            throw new OlisTransportException("SOAP_XML_PARSE_ERROR", "XML_PARSE_ERROR",
                    "The signed message of OLIS could not be parsed safely", ex);
        }
        // The errors decide: the content beside them may be the query that OLIS sends back. A warning decides nothing.
        NodeList errors = response.getElementsByTagNameNS("*", "Error");
        for (int i = 0; i < errors.getLength(); i++) {
            Element error = (Element) errors.item(i);
            String severity = extractTextByLocalName(error, "Severity");
            if (severity == null || !WARNING.equals(severity.trim())) {
                throw reported(error);
            }
            LOGGER.warn("OLIS answered with a warning: code={}", codeOf(error));
        }
        String content = extractTextByLocalName(response, "Content");
        if (content == null || !content.stripLeading().startsWith("MSH")) {
            throw errors.getLength() > 0 ? reported((Element) errors.item(0)) : missingPayload();
        }
        // An XML reader turns every line end into a line feed; HL7 separates segments with a carriage return.
        return content.strip().replace("\r\n", "\r").replace('\n', '\r') + "\r";
    }

    /** Whether {@code MSA-2} names the query with the given {@code MSH-10}; the field is mandatory in every answer. */
    static boolean acknowledges(String hl7, String messageControlId) {
        for (String segment : hl7.split("\r")) {
            if (segment.startsWith("MSA|")) {
                String[] fields = segment.split("\\|", -1);
                return fields.length > 2 && messageControlId.equals(fields[2].trim());
            }
        }
        return false;
    }

    /**
     * The specification prints an XML declaration that names UTF-16. A text that was written as UTF-8 may still carry
     * it, and an XML reader that gets the bytes believes the declaration, so the text is decoded here.
     */
    private static InputSource sourceOf(byte[] message) throws CharacterCodingException {
        if (message.length > 1 && (message[0] == 0 || message[1] == 0
                || (message[0] == (byte) 0xFE && message[1] == (byte) 0xFF)
                || (message[0] == (byte) 0xFF && message[1] == (byte) 0xFE))) {
            Charset utf16 = message[1] == 0 ? StandardCharsets.UTF_16LE : StandardCharsets.UTF_16;
            return new InputSource(new StringReader(new String(message, utf16)));
        }
        String start = new String(message, 0, Math.min(message.length, 80), StandardCharsets.ISO_8859_1);
        if (!UTF_16_DECLARATION.matcher(start).find()) {
            return new InputSource(new ByteArrayInputStream(message));
        }
        String text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(message)).toString();
        return new InputSource(new StringReader(text.startsWith("\uFEFF") ? text.substring(1) : text));
    }

    private static OlisTransportException reported(Element error) {
        return new OlisTransportException(
                OlisFailureCause.OLIS_ERROR, codeOf(error), "OLIS reported an error with the message");
    }

    private static String codeOf(Element error) {
        String number = extractTextByLocalName(error, "Number");
        return number != null && ERROR_NUMBER.matcher(number.trim()).matches()
                ? "OLIS_" + number.trim() : "OLIS_UNNUMBERED";
    }

    private static OlisTransportException missingPayload() {
        return new OlisTransportException("SOAP_MISSING_PAYLOAD", "MISSING_PAYLOAD",
                "The answer of OLIS did not contain an HL7 message");
    }

    /**
     * Serializes a DOM {@link Document} to UTF-8 XML bytes using a secure {@link TransformerFactory}.
     *
     * @param document Document DOM document to serialize
     * @return byte[] UTF-8 XML bytes
     */
    public static byte[] serializeDocument(Document document) {
        Objects.requireNonNull(document, "document");
        try {
            TransformerFactory tf = TransformerFactory.newInstance();
            tf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            tf.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
            Transformer transformer = tf.newTransformer();
            transformer.setOutputProperty(OutputKeys.ENCODING, StandardCharsets.UTF_8.name());
            transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            transformer.transform(new DOMSource(document), new StreamResult(out));
            return out.toByteArray();
        } catch (TransformerException ex) {
            throw new OlisTransportException("SOAP_XML_SERIALIZE_ERROR", "XML_SERIALIZE_ERROR",
                    "Failed to serialize OLIS SOAP XML document", ex);
        }
    }

    /**
     * Creates a namespace-aware, XXE-hardened {@link DocumentBuilder}.
     *
     * @return DocumentBuilder hardened JAXP builder
     */
    public static DocumentBuilder newHardenedDocumentBuilder() {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setNamespaceAware(true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder();
        } catch (ParserConfigurationException ex) {
            throw new IllegalStateException("Hardened XML parser configuration unavailable", ex);
        }
    }

    private static void appendChildText(Document doc, Element parent, String name, String text) {
        Element el = doc.createElementNS(null, name);
        el.appendChild(doc.createTextNode(stripIllegalXml10Chars(text)));
        parent.appendChild(el);
    }

    private static String stripIllegalXml10Chars(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); ) {
            int cp = raw.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == 0x9 || cp == 0xA || cp == 0xD
                    || (cp >= 0x20 && cp <= 0xD7FF)
                    || (cp >= 0xE000 && cp <= 0xFFFD)
                    || (cp >= 0x10000 && cp <= 0x10FFFF)) {
                sb.appendCodePoint(cp);
            }
        }
        return sb.toString();
    }

    private static Element findFirstElementByLocalName(Element parent, String localName) {
        NodeList children = parent.getElementsByTagNameNS("*", localName);
        if (children.getLength() > 0 && children.item(0) instanceof Element el) {
            return el;
        }
        NodeList fallback = parent.getElementsByTagName(localName);
        for (int i = 0; i < fallback.getLength(); i++) {
            Node n = fallback.item(i);
            if (n instanceof Element el) {
                return el;
            }
        }
        return null;
    }

    private static String extractTextByLocalName(Element parent, String localName) {
        Element el = findFirstElementByLocalName(parent, localName);
        return el == null ? null : el.getTextContent();
    }

    static String sanitizeNonPhiToken(String raw, String fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 64) {
            trimmed = trimmed.substring(0, 64);
        }
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (Character.isLetterOrDigit(ch) || ch == '-' || ch == '_' || ch == '.' || ch == ':') {
                sb.append(ch);
            }
        }
        return sb.isEmpty() ? fallback : sb.toString();
    }
}
