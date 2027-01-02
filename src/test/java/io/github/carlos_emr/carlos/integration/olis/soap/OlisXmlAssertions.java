/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * SPDX-FileCopyrightText: 2027 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.soap;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import javax.xml.XMLConstants;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

/** Checks the XML profiles exercised by CARLOS. Keep the expected names independent of the SOAP codec. */
final class OlisXmlAssertions {

    private static final String SOAP = "http://schemas.xmlsoap.org/soap/envelope/";
    private static final String SERVICE = "http://www.ssha.ca/2005/HIAL/";
    private static final String HIAL = "http://www.ssha.ca/2005/HIAL";

    private OlisXmlAssertions() {
    }

    /** R01.33 §11.7.1. Return only the signed data at the expected position in the captured SOAP request. */
    static String signedData(byte[] wire, String transaction) throws Exception {
        Element envelope = root(wire, SOAP, "Envelope");
        List<Element> parts = elements(envelope);
        assertThat(parts).hasSizeBetween(1, 2);
        if (parts.size() == 2) {
            assertName(parts.getFirst(), SOAP, "Header");
            assertThat(text(parts.getFirst())).isBlank();
        }
        assertName(parts.getLast(), SOAP, "Body");
        Element operation = children(parts.getLast(), SERVICE, "OLISRequest").getFirst();
        Element request = children(operation, HIAL, "HIALRequest").getFirst();
        List<Element> fields = children(request, null, "SignedRequest", "ClientTransactionID");
        assertThat(text(fields.getLast())).isEqualTo(transaction);
        return text(children(fields.getFirst(), null, "SignedData").getFirst());
    }

    /** R01.33 §11.7.2.2. XML readers normalize the HL7 carriage returns to line feeds. */
    static void assertRequest(byte[] xml, String query) throws Exception {
        Element request = root(xml, HIAL, "Request");
        assertThat(text(children(request, HIAL, "Content").getFirst())).isEqualTo(query.replace('\r', '\n'));
    }

    /** R01.33 §11.7.7.2. Check the canonical fixtures before signing, separately from compatibility cases. */
    static void assertResponse(String xml, String message, int... errorNumbers) throws Exception {
        Element response = root(xml.getBytes(StandardCharsets.UTF_8), HIAL, "Response");
        List<Element> fields = errorNumbers.length == 0
                ? children(response, HIAL, "Content")
                : children(response, HIAL, "Content", "Errors");
        assertThat(text(fields.getFirst())).isEqualTo(message.replace('\r', '\n'));
        if (errorNumbers.length > 0) {
            List<Element> errors = elements(fields.getLast());
            assertThat(errors).hasSize(errorNumbers.length);
            for (int i = 0; i < errors.size(); i++) {
                assertError(errors.get(i), errorNumbers[i]);
            }
        }
    }

    private static void assertError(Element error, int number) {
        assertName(error, HIAL, "Error");
        List<Element> values = elements(error);
        assertThat(values).hasSizeBetween(3, 4);
        assertName(values.get(0), HIAL, "Number");
        assertThat(text(values.get(0))).isEqualTo(Integer.toString(number));
        assertName(values.get(1), HIAL, "Severity");
        assertThat(text(values.get(1))).isIn("Warning", "Error");
        assertName(values.get(2), HIAL, "Message");
        assertThat(text(values.get(2))).isNotBlank();
        if (values.size() == 4) {
            assertName(values.getLast(), HIAL, "Details");
            assertThat(elements(values.getLast())).isNotEmpty().allSatisfy(detail -> {
                assertName(detail, HIAL, "string");
                assertThat(text(detail)).isNotBlank();
            });
        }
    }

    private static Element root(byte[] xml, String namespace, String name) throws Exception {
        Element root = OlisSoapEnvelopeCodec.newHardenedDocumentBuilder()
                .parse(new ByteArrayInputStream(xml)).getDocumentElement();
        assertName(root, namespace, name);
        return root;
    }

    private static void assertName(Element element, String namespace, String name) {
        assertThat(element.getLocalName()).isEqualTo(name);
        assertThat(element.getNamespaceURI()).as("namespace of %s", name).isEqualTo(namespace);
        for (int i = 0; i < element.getAttributes().getLength(); i++) {
            Node attribute = element.getAttributes().item(i);
            assertThat(attribute.getNamespaceURI()).as("unexpected attribute %s on %s", attribute.getNodeName(), name)
                    .isEqualTo(XMLConstants.XMLNS_ATTRIBUTE_NS_URI);
        }
    }

    private static List<Element> children(Element parent, String namespace, String... names) {
        List<Element> children = elements(parent);
        assertThat(children).as("children of %s", parent.getTagName()).hasSize(names.length);
        for (int i = 0; i < names.length; i++) {
            assertName(children.get(i), namespace, names[i]);
        }
        return children;
    }

    private static List<Element> elements(Element parent) {
        List<Element> result = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element) {
                result.add(element);
            } else if (node.getNodeType() == Node.TEXT_NODE || node.getNodeType() == Node.CDATA_SECTION_NODE) {
                assertThat(node.getNodeValue()).as("unexpected text in %s", parent.getTagName()).isBlank();
            }
        }
        return result;
    }

    private static String text(Element field) {
        for (Node node = field.getFirstChild(); node != null; node = node.getNextSibling()) {
            assertThat(node).as("text in %s", field.getTagName()).isNotInstanceOf(Element.class);
        }
        return field.getTextContent();
    }
}
