/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import org.w3c.dom.Element;
import org.w3c.dom.Node;

import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import javax.xml.transform.dom.DOMResult;
import java.io.StringReader;
import java.util.Objects;

/** Shared StAX support for the two legacy field-order writers. */
public abstract class XmlWriterSupport implements XMLStreamWriter {
    protected final XMLStreamWriter delegate;

    protected XmlWriterSupport(XMLStreamWriter delegate) {
        this.delegate = Objects.requireNonNull(delegate);
    }

    @Override public void writeStartDocument() throws XMLStreamException { delegate.writeStartDocument(); }
    @Override public void writeStartDocument(String version) throws XMLStreamException { delegate.writeStartDocument(version); }
    @Override public void writeStartDocument(String encoding, String version) throws XMLStreamException {
        delegate.writeStartDocument(encoding, version);
    }

    public static XMLStreamWriter domWriter(Node target) throws XMLStreamException {
        return XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(new DOMResult(target));
    }

    /** Copy one subtree without adding a document declaration or closing the destination. */
    public static void copy(Element element, XMLStreamWriter out) throws XMLStreamException {
        copy(element, out, ignored -> false);
    }

    @FunctionalInterface
    public interface ElementWriter {
        /** Return true if this writer has handled the entire element. */
        boolean write(Element element) throws XMLStreamException;
    }

    /** Copy a subtree, allowing binary-aware writers to replace verified XOP includes. */
    public static void copy(Element element, XMLStreamWriter out, ElementWriter custom) throws XMLStreamException {
        if (custom.write(element)) return;
        start(out, element.getPrefix(), element.getLocalName(), element.getNamespaceURI());
        var attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            var attr = attributes.item(i);
            if (XMLConstants.XMLNS_ATTRIBUTE_NS_URI.equals(attr.getNamespaceURI())) {
                if (attr.getPrefix() == null) out.writeDefaultNamespace(attr.getNodeValue());
                else out.writeNamespace(attr.getLocalName(), attr.getNodeValue());
            } else if (attr.getNamespaceURI() == null) {
                out.writeAttribute(attr.getNodeName(), attr.getNodeValue());
            } else {
                out.writeAttribute(attr.getPrefix(), attr.getNamespaceURI(), attr.getLocalName(), attr.getNodeValue());
            }
        }
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            switch (child.getNodeType()) {
                case Node.ELEMENT_NODE -> copy((Element) child, out, custom);
                case Node.TEXT_NODE -> out.writeCharacters(child.getNodeValue());
                case Node.CDATA_SECTION_NODE -> out.writeCData(child.getNodeValue());
                case Node.COMMENT_NODE -> out.writeComment(child.getNodeValue());
                case Node.PROCESSING_INSTRUCTION_NODE -> out.writeProcessingInstruction(child.getNodeName(), child.getNodeValue());
                default -> throw new XMLStreamException("Unsupported node in SOAP payload");
            }
        }
        out.writeEndElement();
    }

    private static void start(XMLStreamWriter out, String prefix, String local, String namespace) throws XMLStreamException {
        // A namespace-aware DOM writer must populate localName even for unqualified SAAJ elements.
        if (namespace == null || namespace.isEmpty()) out.writeStartElement("", local, "");
        else out.writeStartElement(Objects.requireNonNullElse(prefix, ""), local, namespace);
    }

    /** The order writers buffer only one escaped scalar at a time. */
    protected final void replay(String xml) throws XMLStreamException {
        var factory = XMLInputFactory.newDefaultFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        var reader = factory.createXMLStreamReader(new StringReader(xml));
        try {
            reader.nextTag();
            start(delegate, reader.getPrefix(), reader.getLocalName(), reader.getNamespaceURI());
            for (int i = 0; i < reader.getNamespaceCount(); i++) {
                String prefix = reader.getNamespacePrefix(i);
                if (prefix == null) delegate.writeDefaultNamespace(reader.getNamespaceURI(i));
                else delegate.writeNamespace(prefix, reader.getNamespaceURI(i));
            }
            for (int i = 0; i < reader.getAttributeCount(); i++) {
                String uri = reader.getAttributeNamespace(i);
                if (uri == null) delegate.writeAttribute(reader.getAttributeLocalName(i), reader.getAttributeValue(i));
                else delegate.writeAttribute(reader.getAttributePrefix(i), uri, reader.getAttributeLocalName(i), reader.getAttributeValue(i));
            }
            var text = reader.getElementText();
            if (!text.isEmpty()) delegate.writeCharacters(text);
            delegate.writeEndElement();
        } finally {
            reader.close();
        }
    }
}
