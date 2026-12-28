/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.ci;

import com.fasterxml.aalto.stax.EventFactoryImpl;
import com.fasterxml.aalto.stax.InputFactoryImpl;
import com.fasterxml.aalto.stax.OutputFactoryImpl;
import io.github.carlos_emr.carlos.utility.xml.BoundedXmlInputFactory;
import java.io.ByteArrayInputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.stream.XMLEventFactory;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.util.StreamReaderDelegate;
import javax.xml.transform.TransformerFactory;
import javax.xml.validation.SchemaFactory;
import org.codehaus.stax2.XMLStreamWriter2;

/**
 * Checks XML provider discovery on the test, WAR or installed Tomcat classpath.
 * Each classpath runs in its own JVM to isolate service discovery.
 *
 * @since 2026-12-28
 */
public final class XmlProviders {
    private XmlProviders() { }

    /**
     * Verifies the JDK XML factories, Aalto StAX providers, native StAX2 raw output
     * and the JDK parser used for bounded input.
     *
     * @param args unused, no arguments are required
     * @throws IllegalStateException if a provider, parser setting or raw output differs from the expected value
     * @throws XMLStreamException if the probe XML cannot be written or read
     */
    public static void main(String[] args) throws XMLStreamException {
        require(DocumentBuilderFactory.newInstance(), DocumentBuilderFactory.newDefaultInstance().getClass());
        require(SAXParserFactory.newInstance(), SAXParserFactory.newDefaultInstance().getClass());
        require(SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI), SchemaFactory.newDefaultInstance().getClass());
        require(TransformerFactory.newInstance(), TransformerFactory.newDefaultInstance().getClass());
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        require(factory, InputFactoryImpl.class);
        if (!Boolean.FALSE.equals(factory.getProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES))
                || !Boolean.FALSE.equals(factory.getProperty(XMLInputFactory.SUPPORT_DTD))) {
            throw new IllegalStateException("StAX input provider did not disable DTDs and external entities");
        }
        require(XMLEventFactory.newFactory(), EventFactoryImpl.class);
        var output = XMLOutputFactory.newFactory();
        require(output, OutputFactoryImpl.class);
        var sink = new StringWriter();
        var writer = output.createXMLStreamWriter(sink);
        try {
            require(writer, XMLStreamWriter2.class);
            writer.writeStartElement("probe");
            ((XMLStreamWriter2) writer).writeRaw("<raw/>");
            writer.writeEndElement();
            writer.writeEndDocument();
        } finally {
            writer.close();
        }
        if (!"<probe><raw/></probe>".equals(sink.toString())) {
            throw new IllegalStateException("StAX2 writer did not preserve raw XML");
        }
        var input = new ByteArrayInputStream("<probe/>".getBytes(StandardCharsets.UTF_8));
        try (var reader = BoundedXmlInputFactory.createReader(input, null)) {
            reader.nextTag();
            var parser = ((StreamReaderDelegate) reader).getParent().getClass();
            System.out.println("Bounded reader " + parser.getName() + " from " + parser.getModule());
            if (!"java.xml".equals(parser.getModule().getName())) {
                throw new IllegalStateException("Bounded XML input must use the JDK parser");
            }
        }
    }

    private static void require(Object provider, Class<?> expected) {
        System.out.println("XML provider " + provider.getClass().getName());
        if (!expected.isInstance(provider)) {
            throw new IllegalStateException("Expected " + expected.getName());
        }
    }
}
