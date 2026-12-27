/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.wsdl.WSDLException;
import javax.xml.namespace.QName;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static javax.xml.XMLConstants.W3C_XML_SCHEMA_NS_URI;
import static javax.xml.XMLConstants.XMLNS_ATTRIBUTE_NS_URI;

/**
 * The published documents already specify the lexical spelling CARLOS clients expect.
 * Keep their prefixes and indentation only after checking the live EasyWSDL model, including
 * ordered children, attributes and namespace-qualified references. Never mask a changed model.
 */
final class PublishedLayout {
    private static final String SOAP = "http://schemas.xmlsoap.org/wsdl/soap/";
    private static final Set<String> REFERENCES = Set.of(
            "type", "element", "binding", "message", "base", "ref", "itemType", "substitutionGroup");

    private PublishedLayout() {
    }

    static Document render(Document template, Document model) throws WSDLException {
        Document copy = (Document) template.cloneNode(true);
        compare(copy.getDocumentElement(), model.getDocumentElement(), true);
        // CXF's existing schema serializer repeats inherited namespaces and adds indentation
        // to the whitespace already present inside the single inline schema.
        Element schema = (Element) copy.getElementsByTagNameNS(W3C_XML_SCHEMA_NS_URI, "schema").item(0);
        var rootAttributes = copy.getDocumentElement().getAttributes();
        for (int i = 0; i < rootAttributes.getLength(); i++) {
            var attribute = rootAttributes.item(i);
            if (XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())
                    && !schema.hasAttributeNS(XMLNS_ATTRIBUTE_NS_URI, attribute.getLocalName())) {
                schema.setAttributeNS(XMLNS_ATTRIBUTE_NS_URI, attribute.getNodeName(), attribute.getNodeValue());
            }
        }
        indentSchema(schema);
        return copy;
    }

    static void assertEquivalent(Document reference, Document model) throws WSDLException {
        compare(reference.getDocumentElement(), model.getDocumentElement(), false);
    }

    // JSR 110 exposes messages and ports through maps. Snapshot source order differs
    // from the writer's iteration order for just those two collections. The frozen
    // writer test separately pins their actual output order.
    static void assertSnapshot(Document original, Document candidate) throws WSDLException {
        var expected = (Document) original.cloneNode(true);
        var actual = (Document) candidate.cloneNode(true);
        for (String local : List.of("message", "port")) {
            sortByName(expected, local);
            sortByName(actual, local);
        }
        assertEquivalent(expected, actual);
    }

    private static void sortByName(Document document, String local) {
        var nodes = document.getElementsByTagNameNS("http://schemas.xmlsoap.org/wsdl/", local);
        if (nodes.getLength() < 2) return;
        var elements = new ArrayList<Element>();
        for (int i = 0; i < nodes.getLength(); i++) elements.add((Element) nodes.item(i));
        var first = elements.getFirst();
        var parent = first.getParentNode();
        var marker = parent.insertBefore(document.createComment("order"), first);
        elements.sort(java.util.Comparator.comparing(item -> item.getAttribute("name")));
        for (var element : elements) parent.insertBefore(element, marker);
        parent.removeChild(marker);
    }

    private static void compare(Element expected, Element actual, boolean updateLocation) throws WSDLException {
        if (!name(expected).equals(name(actual))) throw mismatch(expected, actual.getNodeName());
        var attributes = expected.getAttributes();
        int count = 0;
        for (int i = 0; i < attributes.getLength(); i++) {
            var attribute = (Attr) attributes.item(i);
            if (XMLNS_ATTRIBUTE_NS_URI.equals(attribute.getNamespaceURI())) continue;
            count++;
            var value = actual.getAttributeNodeNS(attribute.getNamespaceURI(), attribute.getLocalName());
            if (value == null) throw mismatch(expected, attribute.getName());
            if (updateLocation && SOAP.equals(expected.getNamespaceURI()) && "address".equals(expected.getLocalName())
                    && "location".equals(attribute.getName())) {
                attribute.setValue(value.getValue());
            } else if (!resolved(attribute).equals(resolved(value))) {
                throw mismatch(expected, attribute.getName() + " = " + value.getValue());
            }
        }
        for (int i = 0; i < actual.getAttributes().getLength(); i++) {
            if (!XMLNS_ATTRIBUTE_NS_URI.equals(actual.getAttributes().item(i).getNamespaceURI())) count--;
        }
        if (count != 0) throw mismatch(expected, "additional attribute");
        var left = children(expected);
        var right = children(actual);
        if (left.size() != right.size()) throw mismatch(expected, "child count");
        for (int i = 0; i < left.size(); i++) {
            if (left.get(i) instanceof Element a && right.get(i) instanceof Element b) {
                compare(a, b, updateLocation);
            } else if (!left.get(i).isEqualNode(right.get(i))) {
                throw mismatch(expected, "content");
            }
        }
    }

    private static QName name(Element element) {
        return new QName(element.getNamespaceURI(), element.getLocalName());
    }

    private static Object resolved(Attr attribute) throws WSDLException {
        String value = attribute.getValue();
        if (!REFERENCES.contains(attribute.getName())) return value;
        int index = value.indexOf(':');
        String prefix = index < 0 ? null : value.substring(0, index);
        Element owner = attribute.getOwnerElement();
        String uri = owner.lookupNamespaceURI(prefix);
        if (index >= 0 && uri == null) throw mismatch(owner, "unbound prefix " + prefix);
        return new QName(uri, value.substring(index + 1));
    }

    private static List<Node> children(Element parent) {
        var result = new ArrayList<Node>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node.getNodeType() == Node.COMMENT_NODE) continue;
            if (node.getNodeType() == Node.TEXT_NODE && node.getNodeValue().isBlank()) continue;
            result.add(node);
        }
        return result;
    }

    private static void indentSchema(Element element) {
        for (Node node = element.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element child) {
                indentSchema(child);
            } else if (node.getNodeType() == Node.TEXT_NODE && node.getNodeValue().isBlank()) {
                node.setNodeValue(node.getNodeValue().repeat(2));
            }
        }
    }

    private static WSDLException mismatch(Element parent, String reason) {
        return new WSDLException(WSDLException.INVALID_WSDL, "Model mismatch at " + parent.getNodeName() + " (" + reason + ")");
    }
}
