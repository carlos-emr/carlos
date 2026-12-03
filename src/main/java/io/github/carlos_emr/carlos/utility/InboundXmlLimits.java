/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;

import org.xml.sax.ErrorHandler;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;

/**
 * The JDK XML parser limits CARLOS states for clinical XML it receives from outside: stored HRM
 * reports, lab upload files that wrap HL7 v2 messages in XML, and HL7 v2 XML messages.
 *
 * <p>Standalone Xerces left the class path in #5466, so these parses run on the JDK's own parser
 * and, unless told otherwise, take its limits from {@code $JAVA_HOME/conf/jaxp.properties}. JDK 25
 * counts every predefined reference ({@code &amp;}, {@code &lt;}, {@code &gt;}, {@code &quot;},
 * {@code &apos;}) of the whole document against {@code jdk.xml.maxGeneralEntitySizeLimit} and
 * {@code jdk.xml.totalEntitySizeLimit}, 100,000 each, so a long report full of escaped text is
 * refused part way through (#6494). Character references such as {@code &#38;} are not counted.
 *
 * <h2>The limits, and why these numbers</h2>
 *
 * <ul>
 *   <li><b>Predefined references: no limit.</b> The parsers that use this class all refuse a
 *       document type declaration ({@code disallow-doctype-decl}), and {@link #applyTo} checks it.
 *       Without a DTD the only entities are those five one-character references: they cannot
 *       expand, and their number grows only with the source, which the caller has already read or
 *       is reading as a stream. This is the CDS readers' rule ({@code docs/cds-xml-providers.md}).</li>
 *   <li><b>Element depth {@value #MAX_ELEMENT_DEPTH}.</b> The JDK 25 default, stated so that a
 *       changed {@code jaxp.properties} or a later JDK does not move it. Measured on JDK 25: the
 *       demo HRM reports nest 7 levels, HAPI's XML for an ORU^R01 lab result 7, and the
 *       Excelleris ON wrapper files 2.</li>
 *   <li><b>{@value #MAX_ATTRIBUTES_PER_ELEMENT} attributes on an element</b>, namespace
 *       declarations included. The JDK 25 default; the same files carry at most 3.</li>
 *   <li><b>Names of {@value #MAX_XML_NAME_LENGTH} characters.</b> The JDK 25 default; the longest
 *       name in the same files has 27.</li>
 * </ul>
 *
 * <p>Of these limits, synthetic input of a realistic shape reached only the reference count: the
 * demo HRM report with a narrative of 100,001 escaped characters, a lab batch of 2,000 escaped
 * messages (362,000 references) and HAPI's XML for an ORU^R01 with 12,000 OBX segments (108,001)
 * were each refused at the JDK 25 defaults, and are read whole with these limits. The tests at and
 * past each limit are {@code InboundXmlLimitsUnitTest}, {@code HRMReportParserXmlLimitsUnitTest},
 * {@code BoundedHl7XmlParserUnitTest}, {@code PhsStarHandlerXmlBoundaryUnitTest},
 * {@code LabUploadXmlLimitsUnitTest} and {@code ConnectionXmlLimitsUnitTest} (PathNet).</p>
 *
 * <p>The entity expansion and replacement limits are left alone: with no document type nothing
 * can declare or expand an entity.</p>
 *
 * <h2>Reporting a refusal</h2>
 *
 * <p>A parser message quotes the document (an element name, for instance), so callers never log
 * it. {@link #exceededLimit(Throwable)} reads the JDK's message code from the failure and returns
 * the name of the limit that refused it, and {@link #describe(String)} gives fixed text for the log
 * line. Neither carries any part of the document.</p>
 *
 * @since 2026-12-03
 */
public final class InboundXmlLimits {

    /** {@code jdk.xml.maxElementDepth}: the JDK 25 default. */
    public static final int MAX_ELEMENT_DEPTH = 100;

    /** {@code jdk.xml.elementAttributeLimit}: the JDK 25 default. */
    public static final int MAX_ATTRIBUTES_PER_ELEMENT = 200;

    /** {@code jdk.xml.maxXMLNameLimit}: the JDK 25 default. */
    public static final int MAX_XML_NAME_LENGTH = 1_000;

    /** The JDK's "no limit" value. */
    static final int NO_LIMIT = 0;

    public static final String ELEMENT_DEPTH = "jdk.xml.maxElementDepth";
    public static final String ATTRIBUTES_PER_ELEMENT = "jdk.xml.elementAttributeLimit";
    public static final String XML_NAME_LENGTH = "jdk.xml.maxXMLNameLimit";
    public static final String GENERAL_ENTITY_SIZE = "jdk.xml.maxGeneralEntitySizeLimit";
    public static final String TOTAL_ENTITY_SIZE = "jdk.xml.totalEntitySizeLimit";
    static final String ENTITY_EXPANSION = "jdk.xml.entityExpansionLimit";
    static final String ENTITY_REPLACEMENT = "jdk.xml.entityReplacementLimit";

    private static final String DISALLOW_DOCTYPE = "http://apache.org/xml/features/disallow-doctype-decl";

    /**
     * The JDK's message code for each limit. The text after the code differs between limits and
     * names where the value came from ("jaxp.properties", "property" or the property name), so the
     * code is what identifies the limit. Codes measured on JDK 25.
     */
    private static final Map<String, String> LIMIT_BY_MESSAGE_CODE = Map.of(
            "JAXP00010001", ENTITY_EXPANSION,
            "JAXP00010002", ATTRIBUTES_PER_ELEMENT,
            "JAXP00010003", GENERAL_ENTITY_SIZE,
            "JAXP00010004", TOTAL_ENTITY_SIZE,
            "JAXP00010005", XML_NAME_LENGTH,
            "JAXP00010006", ELEMENT_DEPTH,
            "JAXP00010007", ENTITY_REPLACEMENT);

    private static final Pattern MESSAGE_CODE = Pattern.compile("\\bJAXP0001000[1-7]\\b");

    /** How far down a cause chain to look: JAXB and HAPI wrap the parser's exception twice at most. */
    private static final int MAX_CAUSE_DEPTH = 16;

    private InboundXmlLimits() {
    }

    /**
     * Sets the limits on a factory.
     *
     * @param factory a factory that refuses a document type declaration, such as
     *                {@link XmlUtils#createSecureDocumentBuilderFactory()}
     * @return {@code factory}
     * @throws ParserConfigurationException if the factory accepts a document type, since lifting the
     *         reference count is safe only without one, or does not support a limit
     */
    public static DocumentBuilderFactory applyTo(DocumentBuilderFactory factory) throws ParserConfigurationException {
        if (!factory.getFeature(DISALLOW_DOCTYPE)) {
            throw new ParserConfigurationException("inbound XML limits need a parser that refuses a DOCTYPE");
        }
        try {
            factory.setAttribute(ELEMENT_DEPTH, String.valueOf(MAX_ELEMENT_DEPTH));
            factory.setAttribute(ATTRIBUTES_PER_ELEMENT, String.valueOf(MAX_ATTRIBUTES_PER_ELEMENT));
            factory.setAttribute(XML_NAME_LENGTH, String.valueOf(MAX_XML_NAME_LENGTH));
            factory.setAttribute(GENERAL_ENTITY_SIZE, String.valueOf(NO_LIMIT));
            factory.setAttribute(TOTAL_ENTITY_SIZE, String.valueOf(NO_LIMIT));
        } catch (IllegalArgumentException unsupported) {
            ParserConfigurationException failure =
                    new ParserConfigurationException("the XML parser does not support the inbound XML limits");
            failure.initCause(unsupported);
            throw failure;
        }
        return factory;
    }

    /**
     * Sets the limits on a SAX reader, such as the one inside {@link XmlUtils#createSecureJaxbSource}.
     *
     * @param reader a reader that refuses a document type declaration
     * @return {@code reader}
     * @throws SAXException if the reader accepts a document type or does not support a limit
     */
    public static XMLReader applyTo(XMLReader reader) throws SAXException {
        if (!reader.getFeature(DISALLOW_DOCTYPE)) {
            throw new SAXException("inbound XML limits need a parser that refuses a DOCTYPE");
        }
        reader.setProperty(ELEMENT_DEPTH, String.valueOf(MAX_ELEMENT_DEPTH));
        reader.setProperty(ATTRIBUTES_PER_ELEMENT, String.valueOf(MAX_ATTRIBUTES_PER_ELEMENT));
        reader.setProperty(XML_NAME_LENGTH, String.valueOf(MAX_XML_NAME_LENGTH));
        reader.setProperty(GENERAL_ENTITY_SIZE, String.valueOf(NO_LIMIT));
        reader.setProperty(TOTAL_ENTITY_SIZE, String.valueOf(NO_LIMIT));
        return reader;
    }

    /**
     * A DOM builder for inbound clinical XML: {@link XmlUtils#createSecureDocumentBuilderFactory()}
     * with these limits. A fatal error is thrown and nothing is printed; the default handler would
     * print the parser's message, which quotes the document, to standard error.
     *
     * @param namespaceAware whether the DOM keeps namespaces
     * @return a new builder; not thread-safe
     * @throws ParserConfigurationException if the protections or limits cannot be set
     */
    public static DocumentBuilder newDocumentBuilder(boolean namespaceAware) throws ParserConfigurationException {
        DocumentBuilderFactory factory = applyTo(XmlUtils.createSecureDocumentBuilderFactory());
        factory.setNamespaceAware(namespaceAware);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(QUIET_FATAL_ONLY);
        return builder;
    }

    /**
     * The limit that refused a parse, read from the JDK's message code anywhere in the cause chain
     * ({@code SAXParseException}, or one wrapped by JAXB, HAPI or a caller).
     *
     * @param failure what the parse threw; may be {@code null}
     * @return the {@code jdk.xml.*} property name of the limit, or empty when no limit refused it
     */
    public static Optional<String> exceededLimit(Throwable failure) {
        IdentityHashMap<Throwable, Boolean> seen = new IdentityHashMap<>();
        Throwable current = failure;
        while (current != null && seen.size() < MAX_CAUSE_DEPTH && seen.put(current, Boolean.TRUE) == null) {
            String message = current.getMessage();
            if (message != null) {
                Matcher code = MESSAGE_CODE.matcher(message);
                if (code.find()) {
                    return Optional.of(LIMIT_BY_MESSAGE_CODE.get(code.group()));
                }
            }
            current = next(current);
        }
        return Optional.empty();
    }

    /**
     * Fixed log text for a refusal: the limit's name and the value CARLOS sets for it.
     *
     * @param limit a property name from {@link #exceededLimit(Throwable)}
     * @return for example {@code "the XML parser limit jdk.xml.maxElementDepth (100)"}
     */
    public static String describe(String limit) {
        String value = switch (limit) {
            case ELEMENT_DEPTH -> String.valueOf(MAX_ELEMENT_DEPTH);
            case ATTRIBUTES_PER_ELEMENT -> String.valueOf(MAX_ATTRIBUTES_PER_ELEMENT);
            case XML_NAME_LENGTH -> String.valueOf(MAX_XML_NAME_LENGTH);
            // Unlimited here; reaching one means the parse did not come through this class.
            case GENERAL_ENTITY_SIZE, TOTAL_ENTITY_SIZE -> "JDK default; CARLOS sets no limit";
            default -> "JDK default";
        };
        return "the XML parser limit " + limit + " (" + value + ")";
    }

    private static Throwable next(Throwable failure) {
        if (failure.getCause() != null) {
            return failure.getCause();
        }
        // SAXException predates exception chaining and may hold the parser's exception here only.
        if (failure instanceof SAXException sax) {
            return sax.getException();
        }
        return null;
    }

    private static final ErrorHandler QUIET_FATAL_ONLY = new ErrorHandler() {
        @Override
        public void warning(SAXParseException e) {
            // Ignored, as the default handler ignores it apart from printing it.
        }

        @Override
        public void error(SAXParseException e) {
            // Ignored, as the default handler ignores it apart from printing it: without a DTD or a
            // schema a non-validating parse has no recoverable errors that change the result.
        }

        @Override
        public void fatalError(SAXParseException e) throws SAXException {
            throw e;
        }
    };
}
