/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assumptions.assumeThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.model.Message;
import ca.uhn.hl7v2.parser.DefaultXMLParser;
import ca.uhn.hl7v2.parser.GenericParser;
import ca.uhn.hl7v2.parser.Parser;
import ca.uhn.hl7v2.parser.PipeParser;
import ca.uhn.hl7v2.validation.impl.NoValidation;
import io.github.carlos_emr.carlos.test.hl7.HostileHl7Xml;

/**
 * HL7 v2 XML messages at and past each XML parser limit, through {@link Hl7XmlMessageValidator}
 * and {@link BoundedHl7XmlParser} (#6494).
 *
 * <p>The large message is a synthetic ORU^R01 lab result with many OBX segments of escaped result
 * text, encoded to XML by HAPI itself. HAPI's own XML parser builds its DOM at the JDK defaults and
 * refuses it once it passes 100,000 escaped characters; the validator and the bounded parser read
 * it whole. Refusals carry fixed text naming the limit and nothing from the message.
 */
@Tag("unit")
@Tag("security")
@Tag("hl7")
@DisplayName("BoundedHl7XmlParser and Hl7XmlMessageValidator limits")
class BoundedHl7XmlParserUnitTest {

    /** Escaped characters per OBX: each {@code <} and {@code >} becomes {@code &lt;} or {@code &gt;}. */
    private static final int REFERENCES_PER_OBX = 100;
    private static final String OBX_TEXT = "<>".repeat(REFERENCES_PER_OBX / 2);

    private HostileHl7Xml hostile;
    private Parser generic;
    private BoundedHl7XmlParser bounded;

    @BeforeEach
    void setUp() throws Exception {
        hostile = HostileHl7Xml.start();
        generic = new GenericParser();
        generic.setValidationContext(new NoValidation());
        bounded = new BoundedHl7XmlParser();
        bounded.setValidationContext(new NoValidation());
    }

    @AfterEach
    void tearDown() throws Exception {
        hostile.close();
    }

    /** A synthetic ORU^R01 with {@code observations} OBX segments of escaped text, pipe-encoded. */
    private static String oruPipe(int observations) {
        StringBuilder message = new StringBuilder(observations * 140)
                .append("MSH|^~\\&|LAB|FACILITY|CARLOS|CLINIC|20260101120000||ORU^R01|MSG0001|P|2.3\r")
                .append("PID|1||FAKE-1^^^TEST^MR||").append(HostileHl7Xml.FAMILY_NAME).append("^JOHN||19800101|M\r")
                .append("OBR|1|ORD1|FIL1|CBC^Complete blood count\r");
        for (int i = 1; i <= observations; i++) {
            message.append("OBX|").append(i).append("|TX|NOTE^Note||").append(OBX_TEXT).append("||||||F\r");
        }
        return message.toString();
    }

    private static String toXml(String pipe) throws HL7Exception {
        return new DefaultXMLParser().encode(new PipeParser().parse(pipe));
    }

    private static long predefinedReferences(String xml) {
        return xml.split("&(amp|lt|gt|quot|apos);", -1).length - 1L;
    }

    /**
     * HAPI's message with {@code extra} attributes on the root, after its HL7 namespace declaration:
     * HAPI finds the version by searching the text for {@code MSH.12} under the prefix of the first
     * {@code xmlns} it sees, so a declaration placed first would hide the version from HAPI itself.
     */
    private String validXmlWithRoot(String extra) throws HL7Exception {
        String hl7Namespace = "xmlns=\"urn:hl7-org:v2xml\"";
        String xml = hostile.validXml();
        assertThat(xml).contains("<ADT_A01 " + hl7Namespace);
        return xml.replace("<ADT_A01 " + hl7Namespace, "<ADT_A01 " + hl7Namespace + extra);
    }

    @Test
    @DisplayName("should read a lab result past 100,000 escaped characters whole, where HAPI's own XML parser refuses it")
    void shouldReadLabResult_withEscapedTextAboveJdkDefault() throws Exception {
        String pipe = oruPipe(1_001);
        String xml = toXml(pipe);
        assertThat(predefinedReferences(xml)).isGreaterThan(100_000);

        assertThatCode(() -> Hl7XmlMessageValidator.requireNoDocumentType(generic, xml)).doesNotThrowAnyException();
        Message parsed = bounded.parse(xml);

        // Every OBX and every escaped character survives: re-encoding gives back the original message.
        PipeParser pipeParser = new PipeParser();
        assertThat(pipeParser.encode(parsed)).isEqualTo(pipeParser.encode(pipeParser.parse(pipe)));
    }

    @Test
    @DisplayName("should show HAPI's own XML parser refuses the same lab result on JDK 24 and later (the regression this fixes)")
    void shouldShowGenericParserRefuses_whenEscapedTextIsAboveJdkDefault() throws Exception {
        assumeThat(Runtime.version().feature()).isGreaterThanOrEqualTo(24);
        String xml = toXml(oruPipe(1_001));

        assertThatThrownBy(() -> generic.parse(xml))
                .isInstanceOf(HL7Exception.class)
                .satisfies(e -> assertThat(InboundXmlLimits.exceededLimit(e)).isPresent());
    }

    @Test
    @DisplayName("should read the same message as GenericParser below the JDK default")
    void shouldReadMessage_likeGenericParser() throws Exception {
        String xml = toXml(oruPipe(10));
        PipeParser pipeParser = new PipeParser();
        assertThat(pipeParser.encode(bounded.parse(xml))).isEqualTo(pipeParser.encode(generic.parse(xml)));
    }

    @Test
    @DisplayName("should accept nesting to depth 100 and refuse 101, naming jdk.xml.maxElementDepth and nothing from the message")
    void shouldRefuseMessage_whenNestedDeeperThan100() throws Exception {
        String xml = hostile.validXml();
        int fieldDepth = depthOf(xml, "<XPN.1>");
        int fits = InboundXmlLimits.MAX_ELEMENT_DEPTH - fieldDepth;
        String atLimit = nestInFamilyName(xml, fits);
        String pastLimit = nestInFamilyName(xml, fits + 1);

        assertThatCode(() -> Hl7XmlMessageValidator.requireNoDocumentType(generic, atLimit)).doesNotThrowAnyException();
        assertThatCode(() -> Hl7XmlMessageValidator.parseDocument(atLimit)).doesNotThrowAnyException();
        assertRefused(pastLimit, InboundXmlLimits.ELEMENT_DEPTH);
    }

    @Test
    @DisplayName("should accept 200 attributes on an element and refuse 201, naming jdk.xml.elementAttributeLimit")
    void shouldRefuseMessage_whenElementHasMoreThan200Attributes() throws Exception {
        // HAPI's root carries one attribute already: its default namespace.
        String atLimit = validXmlWithRoot(namespaceDeclarations(InboundXmlLimits.MAX_ATTRIBUTES_PER_ELEMENT - 1));
        String pastLimit = validXmlWithRoot(namespaceDeclarations(InboundXmlLimits.MAX_ATTRIBUTES_PER_ELEMENT));

        assertThatCode(() -> Hl7XmlMessageValidator.requireNoDocumentType(generic, atLimit)).doesNotThrowAnyException();
        assertThat(bounded.parse(atLimit)).isNotNull();
        assertRefused(pastLimit, InboundXmlLimits.ATTRIBUTES_PER_ELEMENT);
    }

    @Test
    @DisplayName("should accept a 1,000-character name and refuse 1,001, naming jdk.xml.maxXMLNameLimit")
    void shouldRefuseMessage_whenNameIsLongerThan1000Characters() throws Exception {
        // An unprefixed attribute: the validator's parse is not namespace-aware and limits the whole
        // qualified name, while the namespace-aware DOM limits prefix and local name separately.
        String atLimit = validXmlWithRoot(" " + "a".repeat(InboundXmlLimits.MAX_XML_NAME_LENGTH) + "=\"v\"");
        String pastLimit = validXmlWithRoot(" " + "a".repeat(InboundXmlLimits.MAX_XML_NAME_LENGTH + 1) + "=\"v\"");

        assertThatCode(() -> Hl7XmlMessageValidator.requireNoDocumentType(generic, atLimit)).doesNotThrowAnyException();
        assertThat(bounded.parse(atLimit)).isNotNull();
        assertRefused(pastLimit, InboundXmlLimits.XML_NAME_LENGTH);
    }

    @Test
    @DisplayName("should refuse a DOCTYPE in the bounded parser too, without expanding or fetching anything")
    void shouldRefuseDocumentType_inBoundedParser() throws Exception {
        for (String message : new String[] {hostile.harmlessInternalEntity(), hostile.externalFileEntity(),
                hostile.externalHttpEntity()}) {
            assertThatThrownBy(() -> bounded.parse(message))
                    .isInstanceOf(HL7Exception.class)
                    .hasMessage(Hl7XmlMessageValidator.NOT_WELL_FORMED)
                    .hasMessageNotContaining(HostileHl7Xml.MARKER);
        }
        assertThat(hostile.requestCount()).isZero();
    }

    private void assertRefused(String message, String limit) {
        String expected = "HL7 XML message rejected: it exceeds " + InboundXmlLimits.describe(limit);
        assertThatThrownBy(() -> Hl7XmlMessageValidator.requireNoDocumentType(generic, message))
                .isInstanceOf(HL7Exception.class)
                .hasMessage(expected)
                .satisfies(e -> assertThat(InboundXmlLimits.exceededLimit(e)).contains(limit));
        assertThatThrownBy(() -> bounded.parse(message))
                .isInstanceOf(HL7Exception.class)
                .hasMessageContaining(expected)
                .hasMessageNotContaining(HostileHl7Xml.FAMILY_NAME);
    }

    private static String namespaceDeclarations(int count) {
        StringBuilder declarations = new StringBuilder();
        for (int i = 0; i < count; i++) {
            declarations.append(" xmlns:p").append(i).append("=\"urn:synthetic:").append(i).append('"');
        }
        return declarations.toString();
    }

    private static String nestInFamilyName(String xml, int levels) {
        String family = "<XPN.1>" + HostileHl7Xml.FAMILY_NAME + "</XPN.1>";
        assertThat(xml).contains(family);
        return xml.replace(family, "<XPN.1>" + "<n>".repeat(levels) + HostileHl7Xml.FAMILY_NAME
                + "</n>".repeat(levels) + "</XPN.1>");
    }

    /** Depth of the first {@code tag}, counting the root as 1, from HAPI's indented, element-only encoding. */
    private static int depthOf(String xml, String tag) throws Exception {
        org.w3c.dom.Document document = Hl7XmlMessageValidator.parseDocument(xml);
        org.w3c.dom.Node node = document.getElementsByTagNameNS("*", tag.substring(1, tag.length() - 1)).item(0);
        int depth = 0;
        for (org.w3c.dom.Node n = node; n != null && n.getNodeType() == org.w3c.dom.Node.ELEMENT_NODE; n = n.getParentNode()) {
            depth++;
        }
        return depth;
    }
}
