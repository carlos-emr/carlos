/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.SAXParseException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import ca.uhn.hl7v2.HL7Exception;
import jakarta.xml.bind.UnmarshalException;

/**
 * {@link InboundXmlLimits} at and just past each limit, through both the DOM builder the lab
 * upload handlers use and a SAX reader as HRM's JAXB source and the HL7 XML validator use (#6494).
 */
@Tag("unit")
@Tag("fast")
@Tag("security")
@DisplayName("InboundXmlLimits")
class InboundXmlLimitsUnitTest {

    /** Parses through one of the two kinds of parser the production code limits. */
    @FunctionalInterface
    interface LimitedParse {
        void parse(String xml) throws Exception;
    }

    static final LimitedParse DOM = xml ->
            InboundXmlLimits.newDocumentBuilder(true).parse(new InputSource(new StringReader(xml)));

    static final LimitedParse SAX = xml -> {
        XMLReader reader = XmlUtils.createSecureSAXParserFactory().newSAXParser().getXMLReader();
        InboundXmlLimits.applyTo(reader);
        reader.setErrorHandler(new DefaultHandler());
        reader.parse(new InputSource(new StringReader(xml)));
    };

    static Stream<Arguments> parsers() {
        return Stream.of(Arguments.of("DOM", DOM), Arguments.of("SAX", SAX));
    }

    /** {@code count} predefined references spread over many elements, as a narrative or a batch has them. */
    static String predefinedReferences(int count) {
        StringBuilder xml = new StringBuilder(count * 6 + 64).append("<report><line>");
        String[] references = {"&amp;", "&lt;", "&gt;", "&quot;", "&apos;"};
        for (int i = 0; i < count; i++) {
            xml.append(references[i % references.length]);
            if (i % 500 == 499) {
                xml.append("</line><line>");
            }
        }
        return xml.append("</line></report>").toString();
    }

    static String nestedTo(int depth) {
        return "<e>".repeat(depth) + "</e>".repeat(depth);
    }

    static String withAttributes(int count) {
        StringBuilder xml = new StringBuilder("<e");
        for (int i = 0; i < count; i++) {
            xml.append(" a").append(i).append("=\"v\"");
        }
        return xml.append("/>").toString();
    }

    static String namedWithLength(int length) {
        return "<" + "n".repeat(length) + "/>";
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    @DisplayName("should accept predefined references at and far above the JDK 25 default of 100,000")
    void shouldAcceptPredefinedReferences_atAndAboveJdkDefault(String kind, LimitedParse parser) {
        for (int count : new int[] {100_000, 100_001, 1_000_000}) {
            String xml = predefinedReferences(count);
            assertThatCode(() -> parser.parse(xml)).as("%d references", count).doesNotThrowAnyException();
        }
    }

    @Test
    @DisplayName("should keep every escaped character, so lifting the count loses no text")
    void shouldKeepEveryEscapedCharacter_forOneMillionReferences() throws Exception {
        Document document = InboundXmlLimits.newDocumentBuilder(false)
                .parse(new InputSource(new StringReader(predefinedReferences(1_000_000))));
        String text = document.getDocumentElement().getTextContent();
        assertThat(text).hasSize(1_000_000);
        assertThat(text.chars().filter(c -> c == '&').count()).isEqualTo(200_000);
    }

    @Test
    @DisplayName("should show the JDK refuses 100,001 references without the limits (the regression this fixes)")
    void shouldShowJdkDefaultRefuses_withoutInboundLimits() {
        // JDK 24 introduced the 100,000 default in jaxp.properties; CARLOS runs on JDK 25.
        assumeThat(Runtime.version().feature()).isGreaterThanOrEqualTo(24);
        assertThatThrownBy(() -> XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder()
                .parse(new InputSource(new StringReader(predefinedReferences(100_001)))))
                .isInstanceOf(SAXParseException.class)
                .satisfies(e -> assertThat(InboundXmlLimits.exceededLimit(e))
                        .contains(InboundXmlLimits.GENERAL_ENTITY_SIZE));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    @DisplayName("should accept depth 100 and refuse depth 101, naming jdk.xml.maxElementDepth")
    void shouldRefuseDepth_aboveLimit(String kind, LimitedParse parser) {
        assertThatCode(() -> parser.parse(nestedTo(InboundXmlLimits.MAX_ELEMENT_DEPTH))).doesNotThrowAnyException();
        assertRefusedBy(parser, nestedTo(InboundXmlLimits.MAX_ELEMENT_DEPTH + 1), InboundXmlLimits.ELEMENT_DEPTH);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    @DisplayName("should accept 200 attributes and refuse 201, naming jdk.xml.elementAttributeLimit")
    void shouldRefuseAttributes_aboveLimit(String kind, LimitedParse parser) {
        assertThatCode(() -> parser.parse(withAttributes(InboundXmlLimits.MAX_ATTRIBUTES_PER_ELEMENT)))
                .doesNotThrowAnyException();
        assertRefusedBy(parser, withAttributes(InboundXmlLimits.MAX_ATTRIBUTES_PER_ELEMENT + 1),
                InboundXmlLimits.ATTRIBUTES_PER_ELEMENT);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    @DisplayName("should accept a 1,000-character name and refuse 1,001, naming jdk.xml.maxXMLNameLimit")
    void shouldRefuseName_aboveLimit(String kind, LimitedParse parser) {
        assertThatCode(() -> parser.parse(namedWithLength(InboundXmlLimits.MAX_XML_NAME_LENGTH)))
                .doesNotThrowAnyException();
        assertRefusedBy(parser, namedWithLength(InboundXmlLimits.MAX_XML_NAME_LENGTH + 1),
                InboundXmlLimits.XML_NAME_LENGTH);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parsers")
    @DisplayName("should still refuse a DOCTYPE, which is what makes the lifted reference count safe")
    void shouldRefuseDoctype_withLimitsApplied(String kind, LimitedParse parser) {
        String xml = "<!DOCTYPE r [<!ENTITY a \"aaaaaaaaaa\"><!ENTITY b \"&a;&a;&a;&a;&a;&a;&a;&a;&a;&a;\">]><r>&b;</r>";
        assertThatThrownBy(() -> parser.parse(xml))
                .isInstanceOf(SAXParseException.class)
                .hasMessageContaining("DOCTYPE");
    }

    @Test
    @DisplayName("should refuse to lift the reference count on a factory that accepts a DOCTYPE")
    void shouldRefuseFactory_whenItAcceptsDoctype() {
        DocumentBuilderFactory permissive = DocumentBuilderFactory.newDefaultInstance();
        assertThatThrownBy(() -> InboundXmlLimits.applyTo(permissive))
                .isInstanceOf(ParserConfigurationException.class)
                .hasMessageContaining("DOCTYPE");
    }

    @Test
    @DisplayName("should refuse to lift the reference count on a reader that accepts a DOCTYPE")
    void shouldRefuseReader_whenItAcceptsDoctype() throws Exception {
        XMLReader permissive = SAXParserFactory.newDefaultInstance().newSAXParser().getXMLReader();
        assertThatThrownBy(() -> InboundXmlLimits.applyTo(permissive))
                .isInstanceOf(SAXException.class)
                .hasMessageContaining("DOCTYPE");
    }

    @Test
    @ResourceLock(Resources.SYSTEM_ERR)
    @DisplayName("should print nothing to standard error when the DOM builder refuses a document")
    void shouldPrintNothing_whenDomBuilderRefuses() throws Exception {
        PrintStream original = System.err;
        ByteArrayOutputStream captured = new ByteArrayOutputStream();
        System.setErr(new PrintStream(captured, true, StandardCharsets.UTF_8));
        try {
            assertThatThrownBy(() -> DOM.parse("<SYNTHETIC-PATIENT-NAME>" + nestedTo(101) + "</SYNTHETIC-PATIENT-NAME>"))
                    .isInstanceOf(SAXParseException.class);
        } finally {
            System.setErr(original);
        }
        assertThat(captured.toString(StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    @DisplayName("should map each JDK message code to the limit it reports")
    void shouldMapEachMessageCode_toItsLimit() {
        assertThat(limitOf("JAXP00010001: more than 2500 entity expansions")).contains("jdk.xml.entityExpansionLimit");
        assertThat(limitOf("JAXP00010002:  Element \"e\" has more than \"200\" attributes"))
                .contains(InboundXmlLimits.ATTRIBUTES_PER_ELEMENT);
        assertThat(limitOf("JAXP00010003: The length of entity \"[xml]\" is \"100,001\""))
                .contains(InboundXmlLimits.GENERAL_ENTITY_SIZE);
        assertThat(limitOf("JAXP00010004: The accumulated size of entities")).contains(InboundXmlLimits.TOTAL_ENTITY_SIZE);
        // Same text as JAXP00010003 apart from the code: the code is what tells them apart.
        assertThat(limitOf("JAXP00010005: The length of entity \"[xml]\" is \"1,001\"")).contains(InboundXmlLimits.XML_NAME_LENGTH);
        assertThat(limitOf("JAXP00010006: The element \"e\" has a depth of \"101\"")).contains(InboundXmlLimits.ELEMENT_DEPTH);
        assertThat(limitOf("JAXP00010007: The total number of nodes in entity references"))
                .contains("jdk.xml.entityReplacementLimit");
        assertThat(limitOf("Content is not allowed in prolog.")).isEmpty();
        assertThat(InboundXmlLimits.exceededLimit(null)).isEmpty();
    }

    @Test
    @DisplayName("should find the limit through JAXB, HAPI and SAX wrappers")
    void shouldFindLimit_throughWrappingExceptions() {
        SAXParseException parse = new SAXParseException("JAXP00010006: The element \"e\" has a depth of \"101\"", null);
        UnmarshalException jaxb = new UnmarshalException(parse);
        HL7Exception hapi = new HL7Exception("Exception parsing XML", new RuntimeException(parse));
        SAXException legacySax = new SAXException(new IllegalStateException("wrapped", parse));

        assertThat(InboundXmlLimits.exceededLimit(jaxb)).contains(InboundXmlLimits.ELEMENT_DEPTH);
        assertThat(InboundXmlLimits.exceededLimit(hapi)).contains(InboundXmlLimits.ELEMENT_DEPTH);
        assertThat(InboundXmlLimits.exceededLimit(legacySax)).contains(InboundXmlLimits.ELEMENT_DEPTH);
    }

    @Test
    @DisplayName("should stop on a cause cycle")
    void shouldReturnEmpty_forCauseCycle() {
        Exception first = new Exception("first");
        Exception second = new Exception("second", first);
        first.initCause(second);
        assertThat(InboundXmlLimits.exceededLimit(first)).isEmpty();
    }

    @Test
    @DisplayName("should describe a limit by its name and CARLOS value only")
    void shouldDescribeLimit_byNameAndValue() {
        assertThat(InboundXmlLimits.describe(InboundXmlLimits.ELEMENT_DEPTH))
                .isEqualTo("the XML parser limit jdk.xml.maxElementDepth (100)");
        assertThat(InboundXmlLimits.describe(InboundXmlLimits.ATTRIBUTES_PER_ELEMENT))
                .isEqualTo("the XML parser limit jdk.xml.elementAttributeLimit (200)");
        assertThat(InboundXmlLimits.describe(InboundXmlLimits.XML_NAME_LENGTH))
                .isEqualTo("the XML parser limit jdk.xml.maxXMLNameLimit (1000)");
        assertThat(InboundXmlLimits.describe(InboundXmlLimits.GENERAL_ENTITY_SIZE))
                .contains("jdk.xml.maxGeneralEntitySizeLimit").contains("no limit");
    }

    private static java.util.Optional<String> limitOf(String message) {
        return InboundXmlLimits.exceededLimit(new SAXParseException(message, null));
    }

    private static void assertRefusedBy(LimitedParse parser, String xml, String limit) {
        assertThatThrownBy(() -> parser.parse(xml))
                .isInstanceOf(SAXParseException.class)
                .satisfies(e -> assertThat(InboundXmlLimits.exceededLimit(e)).contains(limit));
    }
}
