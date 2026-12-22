/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.ext.DefaultHandler2;
import org.xml.sax.ext.LexicalHandler;
import org.xml.sax.helpers.DefaultHandler;

/**
 * Parses XML into an {@link XmlDocument} with the JDK's own SAX parser, hardened against external
 * entities and document type declarations.
 *
 * <p>The factory is {@link SAXParserFactory#newDefaultInstance()}, never a provider found on the
 * class path. It is namespace aware, not validating and not XInclude aware, with secure processing
 * on (so the JDK's limits on attributes, depth and entity expansion apply) and these features:
 * {@code disallow-doctype-decl} on; external general entities, external parameter entities and
 * external DTD loading off. Any {@code DOCTYPE} is refused before an entity could be resolved, and
 * an entity resolver that refuses everything stands behind that. Every protection is applied, and
 * one parser created, in the constructor: when any of it fails the constructor throws
 * {@link IllegalStateException}, so no caller ever holds a parser without them.
 *
 * <p>Failures reach the caller unchanged and nothing is printed: malformed XML is a
 * {@link SAXParseException} with its line and column; an I/O failure, an unknown declared encoding
 * included, is an {@link IOException}; a well-formed document the tree cannot hold (a namespace
 * {@link XmlNamespace} refuses, a processing instruction target with a colon, a control character
 * that XML 1.1 allows, CDATA that would hold {@code ]]>}) is an {@link IllegalArgumentException}.
 * A {@code null} input is not checked: the JDK parser reports it as a
 * {@link java.net.MalformedURLException}.
 *
 * <p>Text and CDATA become nodes by these rules, which reproduce the reader CARLOS used before:
 * character data collects in one buffer; when a CDATA section's first characters arrive, text
 * already buffered becomes one {@link XmlText}; at the end of every CDATA section the whole buffer
 * becomes one {@link XmlCdata}, even when empty and even when it holds only text that came before
 * an empty section; any other event first turns buffered text into one {@link XmlText}. So
 * {@code <i>x<![CDATA[]]>y</i>} holds {@code XmlCdata("x")} then {@code XmlText("y")}. An empty
 * comment ({@code <!---->}) ends the buffered text like any comment, but is itself dropped, as
 * the old reader dropped it.
 *
 * <p>A new {@link SAXParser} is created for every parse, so a parser is safe to reuse after a
 * failure. It is not thread-safe: never keep one in a static field or in a shared (singleton)
 * object. Not final, so tests can spy on it and mock it.
 *
 * @since 2026-12-21
 */
public class XmlTreeParser {

    private static final String FAILURE = "Failed to configure secure XML parsing";
    private static final String LEXICAL_HANDLER = "http://xml.org/sax/properties/lexical-handler";

    private final SAXParserFactory factory;

    /**
     * Creates a parser with every protection applied.
     *
     * @throws IllegalStateException when a protection cannot be applied or no parser can be created
     */
    public XmlTreeParser() {
        try {
            SAXParserFactory configured = SAXParserFactory.newDefaultInstance();
            configured.setNamespaceAware(true);
            configured.setValidating(false);
            configured.setXIncludeAware(false);
            configured.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            configured.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            configured.setFeature("http://xml.org/sax/features/external-general-entities", false);
            configured.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            configured.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            // A probe, so that every configuration failure surfaces here rather than on first use.
            configured.newSAXParser().getXMLReader().setProperty(LEXICAL_HANDLER, new DefaultHandler2());
            this.factory = configured;
        } catch (ParserConfigurationException | SAXException | RuntimeException e) {
            throw new IllegalStateException(FAILURE, e);
        }
    }

    /**
     * Parses bytes, honouring a byte-order mark and the declared encoding.
     *
     * @param input the XML, read to its end; the caller closes it
     * @return the document
     * @throws IOException when reading fails or the declared encoding is unknown
     * @throws SAXException when the XML is not well formed or breaks a protection
     * @throws IllegalArgumentException when the tree cannot hold a well-formed document
     */
    public XmlDocument parse(InputStream input) throws IOException, SAXException {
        return parse(new InputSource(input));
    }

    /**
     * Parses characters; a declared encoding is ignored.
     *
     * @param input the XML, read to its end; the caller closes it
     * @return the document
     * @throws IOException when reading fails
     * @throws SAXException when the XML is not well formed or breaks a protection
     * @throws IllegalArgumentException when the tree cannot hold a well-formed document
     */
    public XmlDocument parse(Reader input) throws IOException, SAXException {
        return parse(new InputSource(input));
    }

    private XmlDocument parse(InputSource source) throws IOException, SAXException {
        SAXParser parser;
        try {
            parser = factory.newSAXParser();
        } catch (ParserConfigurationException e) {
            throw new IllegalStateException(FAILURE, e);
        }
        XMLReader reader = parser.getXMLReader(); // nosemgrep: xmlreader-xxe, xmlreader-xxe-parameter-entities -- XXE protection applied to the factory in the constructor: DOCTYPE refused, external entities and external DTD loading off
        TreeBuilder builder = new TreeBuilder();
        reader.setContentHandler(builder);
        reader.setProperty(LEXICAL_HANDLER, builder);
        reader.setErrorHandler(builder);
        // nosemgrep: java.lang.security.audit.xml-custom-entityresolver.xml-custom-entityresolver -- this resolver is a protection, not a loader: it refuses every external entity, so nothing is ever fetched
        reader.setEntityResolver((publicId, systemId) -> {
            throw new SAXException("External entities are not permitted");
        });
        reader.parse(source);
        return builder.document;
    }

    /** Builds the tree from SAX events; one per parse. */
    private static final class TreeBuilder extends DefaultHandler implements LexicalHandler {

        private final XmlDocument document = new XmlDocument();
        private final Deque<XmlElement> open = new ArrayDeque<>();
        private final List<XmlNamespace> declarations = new ArrayList<>();
        private final StringBuilder characters = new StringBuilder();
        private boolean inCdata;
        private boolean cdataHasCharacters;

        @Override
        public void startPrefixMapping(String prefix, String uri) {
            declarations.add(XmlNamespace.of(prefix, uri));
        }

        @Override
        public void startElement(String uri, String localName, String qName, Attributes attributes) {
            flushText();
            XmlNamespace namespace = XmlNamespace.of(prefixOf(qName), uri);
            XmlElement element = new XmlElement(localName, namespace);
            for (XmlNamespace declaration : declarations) {
                if (!declaration.equals(namespace)) {
                    element.addNamespaceDeclaration(declaration);
                }
            }
            declarations.clear();
            for (int i = 0; i < attributes.getLength(); i++) {
                XmlNamespace attributeNamespace = XmlNamespace.of(prefixOf(attributes.getQName(i)), attributes.getURI(i));
                element.setAttribute(new XmlAttribute(attributes.getLocalName(i), attributes.getValue(i), attributeNamespace));
            }
            if (open.isEmpty()) {
                document.addContent(element);
            } else {
                open.peek().addContent(element);
            }
            open.push(element);
        }

        @Override
        public void endElement(String uri, String localName, String qName) {
            flushText();
            open.pop();
        }

        @Override
        public void characters(char[] ch, int start, int length) {
            if (length == 0) {
                return;
            }
            if (inCdata && !cdataHasCharacters) {
                cdataHasCharacters = true;
                flushText();
            }
            characters.append(ch, start, length);
        }

        @Override
        public void ignorableWhitespace(char[] ch, int start, int length) {
            characters(ch, start, length);
        }

        @Override
        public void processingInstruction(String target, String data) {
            flushText();
            add(new XmlProcessingInstruction(target, data));
        }

        @Override
        public void comment(char[] ch, int start, int length) {
            flushText();
            // The old reader dropped an empty comment (<!---->) after ending the text before it,
            // so "x<!---->y" is two text nodes and the comment is gone (Appendix D).
            if (length > 0) {
                add(new XmlComment(new String(ch, start, length)));
            }
        }

        @Override
        public void startCDATA() {
            inCdata = true;
            cdataHasCharacters = false;
        }

        @Override
        public void endCDATA() {
            XmlCdata cdata = new XmlCdata(characters.toString());
            characters.setLength(0);
            inCdata = false;
            add(cdata);
        }

        @Override
        public void startDTD(String name, String publicId, String systemId) throws SAXException {
            throw new SAXException("DOCTYPE declarations are not permitted");
        }

        @Override
        public void endDTD() {
            // Unreachable: a DOCTYPE is refused before this event.
        }

        @Override
        public void startEntity(String name) {
            // Predefined and character references are reported as characters.
        }

        @Override
        public void endEntity(String name) {
            // Predefined and character references are reported as characters.
        }

        @Override
        public void warning(SAXParseException e) {
            // Warnings do not stop the parse and are not printed.
        }

        @Override
        public void error(SAXParseException e) throws SAXException {
            throw e;
        }

        @Override
        public void fatalError(SAXParseException e) throws SAXException {
            throw e;
        }

        /** Turns buffered text into one text node of the open element. */
        private void flushText() {
            if (characters.isEmpty()) {
                return;
            }
            XmlText text = new XmlText(characters.toString());
            characters.setLength(0);
            // Outside the root only white space can occur, and the document holds no text.
            if (!open.isEmpty()) {
                open.peek().addContent(text);
            }
        }

        private void add(XmlContent node) {
            if (open.isEmpty()) {
                document.addContent(node);
            } else {
                open.peek().addContent(node);
            }
        }

        private static String prefixOf(String qualifiedName) {
            int colon = qualifiedName.indexOf(':');
            return colon < 0 ? "" : qualifiedName.substring(0, colon);
        }
    }
}
