/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import javax.xml.XMLConstants;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Shared XML parser limits for inbound REST entities and SOAP envelopes. */
public final class BoundedXmlInputFactory {
    private BoundedXmlInputFactory() { }

    /** Closing a handle also closes the request source, including on an early JAXB exit. */
    public interface ReaderHandle extends XMLStreamReader, AutoCloseable {
        @Override void close() throws XMLStreamException;
    }

    /**
     * The declaration names an XML version this parser does not read. A transport that otherwise
     * treats a parse failure as an unfinished prefix must not do so for this one.
     *
     * @since 2026-12-29
     */
    public static final class UnsupportedVersionException extends XMLStreamException {
        private static final long serialVersionUID = 1L;

        private UnsupportedVersionException() {
            super("Unsupported XML version");
        }
    }

    /**
     * Opens a bounded reader, taking ownership of the source even if initialization fails.
     * Close the returned handle to release both parser and input.
     *
     * @param input InputStream containing one XML entity
     * @param charset String HTTP charset override, or null for XML encoding detection
     * @return ReaderHandle positioned at the start of the document
     * @throws XMLStreamException if the source cannot be decoded or parsed
     */
    public static ReaderHandle createReader(InputStream input, String charset) throws XMLStreamException {
        return createReader(input, charset, XmlLimits.DEFAULT);
    }

    static ReaderHandle createReader(InputStream input, String charset, XmlLimits limits) throws XMLStreamException {
        Reader decoded;
        try {
            decoded = XmlDecoder.open(input, charset);
        } catch (IOException | IllegalArgumentException failure) {
            closeAfterFailure(input, failure);
            throw new XMLStreamException("Cannot decode XML input", failure);
        }
        return createReader(decoded, limits);
    }

    /**
     * Applies the same policy to already decoded input. Initialization failure closes
     * the source. On success the caller must close the handle to release the source.
     *
     * @param input Reader containing one decoded XML entity
     * @return ReaderHandle positioned at the start of the document
     * @throws XMLStreamException if the document cannot be opened
     */
    public static ReaderHandle createReader(Reader input) throws XMLStreamException {
        return createReader(input, XmlLimits.DEFAULT);
    }

    // FindSecBugs XXE_XMLSTREAMREADER: create() verifies JDK DTD denial, disabled external
    // entities and empty external DTD access before constructing the reader.
    @SuppressFBWarnings(value = "XXE_XMLSTREAMREADER", justification = "create() verifies jdk.xml.dtd.support=deny, "
            + "disabled external entities and empty ACCESS_EXTERNAL_DTD before reader creation")
    static ReaderHandle createReader(Reader input, XmlLimits limits) throws XMLStreamException {
        var source = new BoundedXmlReader(input, limits);
        try {
            var reader = create(limits).createXMLStreamReader(source);
            var handle = new BoundedXmlStreamReader(reader, limits, source);
            finishDeclaration(input, handle);
            return handle;
        } catch (XMLStreamException failure) {
            closeAfterFailure(source, failure);
            throw BoundedXmlStreamReader.classify(failure);
        } catch (RuntimeException failure) {
            closeAfterFailure(source, failure);
            throw failure;
        }
    }

    private static void finishDeclaration(Reader input, ReaderHandle handle) throws XMLStreamException {
        try {
            // JDK-8343885: in XML 1.1, Java misses the end of CDATA after "]]]>". It then misreads the
            // text, and BoundedXmlReader no longer sees which markup Java is parsing.
            if ("1.1".equals(handle.getVersion())) throw new UnsupportedVersionException();
            if (input instanceof XmlDecoder.DeclarationReader declaration) {
                declaration.selectEncoding(handle.getCharacterEncodingScheme());
            }
        } catch (XMLStreamException | RuntimeException failure) {
            closeAfterFailure(handle, failure);
            throw failure;
        }
    }

    private static void closeAfterFailure(AutoCloseable source, Throwable failure) {
        try {
            source.close();
        } catch (Exception cleanup) {
            failure.addSuppressed(cleanup);
        }
    }

    private static XMLInputFactory create(XmlLimits limits) {
        var factory = XMLInputFactory.newDefaultFactory();
        require(factory, "jdk.xml.dtd.support", "deny");
        require(factory, XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        require(factory, XMLConstants.ACCESS_EXTERNAL_DTD, "");
        require(factory, "jdk.xml.maxElementDepth", Integer.toString(limits.depth()));
        require(factory, "jdk.xml.elementAttributeLimit", Integer.toString(limits.attributes()));
        // Java 25 charges even predefined escapes such as &amp; against these
        // budgets. With DTDs denied they can never expand beyond the source.
        String characters = Integer.toString(limits.characters());
        require(factory, "jdk.xml.maxGeneralEntitySizeLimit", characters);
        require(factory, "jdk.xml.totalEntitySizeLimit", characters);
        // The JDK applies its XML name limit to namespace URI values too.
        require(factory, "jdk.xml.maxXMLNameLimit", Integer.toString(XmlLimits.DEFAULT.attributeSize()));
        // The StAX-to-SAAJ bridge copies CHARACTERS but drops distinct CDATA events.
        require(factory, "http://java.sun.com/xml/stream/properties/report-cdata-event", false);
        return factory;
    }

    private static void require(XMLInputFactory factory, String property, Object value) {
        factory.setProperty(property, value);
        if (!value.equals(factory.getProperty(property))) {
            throw new IllegalStateException("Cannot enforce XML property " + property);
        }
    }
}
