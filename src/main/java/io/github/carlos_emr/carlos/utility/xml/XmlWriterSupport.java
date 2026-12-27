/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility.xml;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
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

    private static void start(XMLStreamWriter out, String prefix, String local, String namespace) throws XMLStreamException {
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
