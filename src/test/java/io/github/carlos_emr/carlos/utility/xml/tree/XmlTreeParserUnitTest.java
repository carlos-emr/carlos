/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.PrintStream;
import java.io.Reader;
import java.io.StringReader;
import java.io.UnsupportedEncodingException;
import java.net.MalformedURLException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.xml.sax.SAXParseException;

/**
 * The parser's tree and failures: document order, node kinds, encodings, and the parse failures
 * and text/CDATA nodes of Appendices C and D of the JDOM2 removal plan. Uses synthetic XML only.
 */
@Tag("unit")
@Isolated
@DisplayName("XML tree parser")
class XmlTreeParserUnitTest {

    private final XmlTreeParser parser = new XmlTreeParser();

    /** Appendix D: each input is a whole document; the nodes are the root's content. */
    static Stream<Arguments> textAndCdataDocuments() {
        return Stream.of(
                Arguments.of("<i>x<![CDATA[]]>y</i>", "Cdata(x) | Text(y)"),
                Arguments.of("<i>x<![CDATA[]]></i>", "Cdata(x)"),
                Arguments.of("<i><![CDATA[]]>y</i>", "Cdata() | Text(y)"),
                Arguments.of("<i><![CDATA[]]></i>", "Cdata()"),
                Arguments.of("<i><![CDATA[a]]><![CDATA[b]]></i>", "Cdata(a) | Cdata(b)"),
                Arguments.of("<i><![CDATA[a]]><![CDATA[]]>b</i>", "Cdata(a) | Cdata() | Text(b)"),
                Arguments.of("<i>a<![CDATA[b]]>c</i>", "Text(a) | Cdata(b) | Text(c)"),
                Arguments.of("<i><![CDATA[a]]>b<![CDATA[c]]></i>", "Cdata(a) | Text(b) | Cdata(c)"),
                Arguments.of("<i>a<![CDATA[]]><![CDATA[b]]>c</i>", "Cdata(a) | Cdata(b) | Text(c)"),
                Arguments.of("<i>x<![CDATA[]]><e/>y</i>", "Cdata(x) | Element(e) | Text(y)"),
                Arguments.of("<i>x<![CDATA[]]><!--c-->y</i>", "Cdata(x) | Comment(c) | Text(y)"),
                Arguments.of("<i>a&amp;<![CDATA[]]>&lt;b</i>", "Cdata(a&) | Text(<b)"),
                Arguments.of("<i><![CDATA[a]]>&amp;</i>", "Cdata(a) | Text(&)"),
                Arguments.of("<i>x<![CDATA[ ]]>y</i>", "Text(x) | Cdata( ) | Text(y)"),
                Arguments.of("<i>  <![CDATA[]]>  </i>", "Cdata(  ) | Text(  )"),
                Arguments.of("<i>a<![CDATA[]]>b<![CDATA[]]>c</i>", "Cdata(a) | Cdata(b) | Text(c)"),
                Arguments.of("<i>a\r\nb<![CDATA[c\r\nd]]></i>", "Text(a\nb) | Cdata(c\nd)"),
                Arguments.of("<e>]]&gt;<![CDATA[x]]></e>", "Text(]]>) | Cdata(x)"),
                Arguments.of("<e>]]&gt;</e>", "Text(]]>)"),
                // an empty comment ends the text before it and is itself dropped
                Arguments.of("<i>x<!---->y</i>", "Text(x) | Text(y)"),
                Arguments.of("<i>x<!----><![CDATA[]]>y</i>", "Text(x) | Cdata() | Text(y)"),
                Arguments.of("<i>x<![CDATA[]]><!---->y</i>", "Cdata(x) | Text(y)"),
                Arguments.of("<e>]]&gt;<!----><![CDATA[]]></e>", "Text(]]>) | Cdata()"),
                Arguments.of("<i><!-- --><!----></i>", "Comment( )"));
    }

    @Test
    @DisplayName("should keep attributes and content in document order")
    void shouldKeepDocumentOrder_forAttributesAndContent() throws Exception {
        String xml = "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"n\" display_name=\"d\" zeta=\"1\" alpha=\"2\" "
                + "xmlns:x=\"urn:x\" x:b=\"3\"><item value_name=\"v\" measurement_type=\"A1C\" display_name=\"dd\"/></flowsheet>";

        XmlElement root = parser.parse(new StringReader(xml)).getRootElement();

        assertThat(root.getNamespace()).isEqualTo(XmlNamespace.of("flowsheets.oscarehr.org"));
        assertThat(root.getAttributes()).extracting(XmlAttribute::getQualifiedName)
                .containsExactly("name", "display_name", "zeta", "alpha", "x:b");
        assertThat(root.getAttributes().get(4).getNamespace()).isEqualTo(XmlNamespace.of("x", "urn:x"));
        XmlElement item = root.getChildren().getFirst();
        assertThat(item.getNamespaceURI()).isEqualTo("flowsheets.oscarehr.org");
        assertThat(item.getAttributes()).extracting(XmlAttribute::getName)
                .containsExactly("value_name", "measurement_type", "display_name");
        assertThat(root.toXml(XmlFormat.raw())).isEqualTo("<flowsheet xmlns=\"flowsheets.oscarehr.org\" xmlns:x=\"urn:x\" "
                + "name=\"n\" display_name=\"d\" zeta=\"1\" alpha=\"2\" x:b=\"3\"><item value_name=\"v\" measurement_type=\"A1C\" "
                + "display_name=\"dd\" /></flowsheet>");
    }

    @Test
    @DisplayName("should keep CDATA, comments and processing instructions as separate nodes")
    void shouldKeepCdataCommentsAndInstructions_asSeparateNodes() throws Exception {
        String xml = "<r>line1\nline2\r\nline3 &lt; &amp; &gt; &quot; &apos; &#65; &#x1F600; "
                + "<![CDATA[<raw> & ]]>tail<!--c--><?pi data?><e/><e></e><e> </e></r>";

        List<XmlContent> content = parser.parse(new StringReader(xml)).getRootElement().getContent();

        assertThat(content).extracting(node -> node.getClass().getSimpleName()).containsExactly("XmlText", "XmlCdata",
                "XmlText", "XmlComment", "XmlProcessingInstruction", "XmlElement", "XmlElement", "XmlElement");
        assertThat(content.get(0)).isEqualTo(new XmlText("line1\nline2\nline3 < & > \" ' A \uD83D\uDE00 "));
        assertThat(content.get(1)).isEqualTo(new XmlCdata("<raw> & "));
        assertThat(content.get(3)).isEqualTo(new XmlComment("c"));
        assertThat(content.get(4)).isEqualTo(new XmlProcessingInstruction("pi", "data"));
        assertThat(((XmlElement) content.get(7)).getContent()).containsExactly(new XmlText(" "));
    }

    @Test
    @DisplayName("should merge adjacent character events into one text node")
    void shouldMergeAdjacentCharacters_intoOneTextNode() throws Exception {
        XmlElement root = parser.parse(new StringReader("<r>a&amp;b&#65;c</r>")).getRootElement();

        assertThat(root.getContent()).containsExactly(new XmlText("a&bAc"));
    }

    @Test
    @DisplayName("should put comments and instructions outside the root into the document")
    void shouldKeepTopLevelCommentsAndInstructions_inTheDocument() throws Exception {
        XmlDocument document = parser.parse(new StringReader("<!--before--><?pi x?><r/><!--after-->"));

        assertThat(document.getContent()).hasSize(4);
        assertThat(document.getContent().get(0)).isEqualTo(new XmlComment("before"));
        assertThat(document.getContent().get(1)).isEqualTo(new XmlProcessingInstruction("pi", "x"));
        assertThat(document.getContent().get(2)).isSameAs(document.getRootElement());
        assertThat(document.getContent().get(3)).isEqualTo(new XmlComment("after"));
    }

    @Test
    @DisplayName("should drop an empty comment, as the old reader did, inside and outside the root")
    void shouldDropEmptyComments_asTheOldReaderDid() throws Exception {
        XmlDocument document = parser.parse(new StringReader("<!----><!--y--><r><!----></r><!----><!--z-->"));

        assertThat(document.getContent()).hasSize(3);
        assertThat(document.getContent().get(0)).isEqualTo(new XmlComment("y"));
        assertThat(document.getContent().get(2)).isEqualTo(new XmlComment("z"));
        assertThat(document.getRootElement().getContent()).isEmpty();
    }

    @Test
    @DisplayName("Review Focus 5: should honour a declared encoding and a byte-order mark for byte input")
    void shouldHonourDeclaredEncodingAndByteOrderMark_forByteInput() throws Exception {
        byte[] utf8Bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF, '<', 'a', '/', '>'};
        byte[] utf16LeBom = {(byte) 0xFF, (byte) 0xFE, '<', 0, 'a', 0, '/', 0, '>', 0};
        byte[] latin1 = "<?xml version='1.0' encoding='ISO-8859-1'?><a>\u00e9</a>".getBytes(StandardCharsets.ISO_8859_1);

        assertThat(parser.parse(new ByteArrayInputStream(utf8Bom)).getRootElement().getName()).isEqualTo("a");
        assertThat(parser.parse(new ByteArrayInputStream(utf16LeBom)).getRootElement().getName()).isEqualTo("a");
        assertThat(latin1).contains((byte) 0xE9);
        assertThat(parser.parse(new ByteArrayInputStream(latin1)).getRootElement().getText()).isEqualTo("\u00e9");
    }

    @Test
    @DisplayName("C10: a null stream or reader fails in the JDK parser with MalformedURLException")
    void shouldThrowMalformedUrl_whenInputIsNull() {
        assertThatThrownBy(() -> parser.parse((InputStream) null)).isInstanceOf(MalformedURLException.class);
        assertThatThrownBy(() -> parser.parse((Reader) null)).isInstanceOf(MalformedURLException.class);
    }

    @Test
    @DisplayName("C6: an unknown declared encoding is an UnsupportedEncodingException, not wrapped")
    void shouldPassUnsupportedEncodingThrough_whenDeclaredEncodingIsUnknown() {
        byte[] xml = "<?xml version='1.0' encoding='FAKE-ENC'?><a/>".getBytes(StandardCharsets.US_ASCII);

        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(xml))).isExactlyInstanceOf(UnsupportedEncodingException.class);
    }

    @Test
    @DisplayName("C1: malformed XML is a SAXParseException with the line and column")
    void shouldThrowSaxParseExceptionWithPosition_whenXmlIsMalformed() {
        assertPosition("<a><b></a>", 1, 9);
        assertPosition("<flowsheet>\n<item></flowsheet>", 2, 9);
        assertPosition("", 1, 1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "<a:b/>", "<a>&nbsp;</a>", "<a/><b/>", "<a>&#1;</a>", "<a>\u00C3\u0028</a>",
            "<a xmlns='http://www.w3.org/XML/1998/namespace'/>", "<a xmlns:x='http://www.w3.org/2000/xmlns/'/>"})
    @DisplayName("C1: XML that is not well formed is refused with a SAXParseException")
    void shouldRefuse_whenXmlIsNotWellFormed(String xml) {
        // ISO-8859-1 turns each char into one byte, so the C3 28 case reaches the parser as invalid UTF-8.
        byte[] bytes = xml.getBytes(StandardCharsets.ISO_8859_1);

        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(bytes))).isInstanceOf(SAXParseException.class);
    }

    @Test
    @DisplayName("C5: bytes that are not the declared encoding fail where and as the old reader reported")
    void shouldReportEncodingErrors_asTheOldReaderDid() {
        java.util.Locale original = java.util.Locale.getDefault();
        java.util.Locale.setDefault(java.util.Locale.ROOT);
        try {
            assertFailure(new byte[] {'<', 'a', '>', (byte) 0xC3, 0x28, '<', '/', 'a', '>'}, 1, 1,
                    "Invalid byte 2 of 2-byte UTF-8 sequence.");
            assertFailure(new byte[] {'<', 'a', '>', (byte) 0xE2, (byte) 0x82}, 1, 1, "Expected byte 3 of 3-byte UTF-8 sequence.");
            assertFailure("<?xml version='1.0' encoding='UTF-16'?><a/>".getBytes(StandardCharsets.UTF_8), 1, 40,
                    "Content is not allowed in prolog.");
        } finally {
            java.util.Locale.setDefault(original);
        }
    }

    @Test
    @DisplayName("C9: an XML 1.1 document with a C0 control reference is refused with an unchecked exception")
    void shouldThrowIllegalArgument_whenXml11DocumentHoldsAControlCharacter() {
        assertThatThrownBy(() -> parser.parse(new StringReader("<?xml version='1.1'?><a>&#1;</a>")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<a xmlns='1abc'/>", "<a xmlns='$x'/>", "<a xmlns='-x'/>", "<a xmlns=' x'/>", "<p:a xmlns:p='1x'/>",
            "<?xml version='1.1'?><p:a xmlns:p='urn:x'><b xmlns:p=''/></p:a>", "<a><?a:b d?></a>",
            "<?xml version='1.1'?><a>&#1;</a>", "<?xml version='1.1'?><a xmlns='urn:&#1;x'/>",
            "<e>]]&gt;<![CDATA[]]></e>", "<a xmlns:q='1x'/>"})
    @DisplayName("C7 to C9: well-formed XML the old reader refused is refused with IllegalArgumentException")
    void shouldThrowIllegalArgument_whereTheOldReaderRefusedWellFormedXml(String xml) {
        assertThatThrownBy(() -> parser.parse(new StringReader(xml))).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @MethodSource("textAndCdataDocuments")
    @DisplayName("Appendix D: text and CDATA become the nodes the old reader built")
    void shouldBuildTextAndCdataNodes_asTheOldReaderDid(String xml, String nodes) throws Exception {
        List<XmlContent> content = parser.parse(new StringReader(xml)).getRootElement().getContent();

        assertThat(content.stream().map(XmlTreeParserUnitTest::describe).collect(Collectors.joining(" | "))).isEqualTo(nodes);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<a xmlns='x y'/>", "<xmlfoo:a xmlns:xmlfoo='urn:x'/>", "<XMLa:a xmlns:XMLa='urn:x'/>",
            "<XML:a xmlns:XML='urn:x'/>", "<Xmlns:a xmlns:Xmlns='urn:x'/>", "<a><?xml-stylesheet href='x'?></a>",
            "<?xml version='1.1'?><a>&#x85;\u2028</a>"})
    @DisplayName("should accept what the old reader accepted")
    void shouldAccept_whatTheOldReaderAccepted(String xml) throws Exception {
        assertThat(parser.parse(new StringReader(xml)).getRootElement()).isNotNull();
    }

    @Test
    @DisplayName("should print nothing to the standard streams when parsing fails")
    void shouldPrintNothingToStandardError_whenParsingFails() {
        PrintStream originalErr = System.err;
        PrintStream originalOut = System.out;
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
            System.setOut(new PrintStream(out, true, StandardCharsets.UTF_8));
            assertThatThrownBy(() -> parser.parse(new StringReader("<a"))).isInstanceOf(SAXParseException.class);
            assertThatThrownBy(() -> parser.parse(new StringReader("<!DOCTYPE a><a/>"))).isInstanceOf(SAXParseException.class);
        } finally {
            System.setErr(originalErr);
            System.setOut(originalOut);
        }

        assertThat(err.toByteArray()).isEmpty();
        assertThat(out.toByteArray()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/oscar/prevention/PreventionItems.xml",
            "/oscar/prevention/PreventionConfigSets.xml",
            "/io/github/carlos_emr/carlos/lab/ca/all/upload/message_config.xml",
            "/io/github/carlos_emr/carlos/lab/ca/all/parsers/message_config.xml",
            "/oscar/encounter/oscarMeasurements/flowsheets/diabetesFlowsheet.xml",
            "/oscar/encounter/oscarMeasurements/flowsheets/healthTracker.xml"
    })
    @DisplayName("should parse every bundled clinical configuration the old reader accepted")
    void shouldParseEveryBundledResource_theOldReaderAccepted(String resource) throws Exception {
        try (InputStream input = XmlTreeParserUnitTest.class.getResourceAsStream(resource)) {
            assertThat(input).as("Bundled resource %s", resource).isNotNull();
            assertThat(parser.parse(input).getRootElement()).isNotNull();
        }
    }

    private void assertPosition(String xml, int line, int column) {
        assertThatThrownBy(() -> parser.parse(new StringReader(xml)))
                .isInstanceOfSatisfying(SAXParseException.class, e -> {
                    assertThat(e.getLineNumber()).as("line of %s", xml).isEqualTo(line);
                    assertThat(e.getColumnNumber()).as("column of %s", xml).isEqualTo(column);
                });
    }

    private void assertFailure(byte[] xml, int line, int column, String message) {
        assertThatThrownBy(() -> parser.parse(new ByteArrayInputStream(xml)))
                .isInstanceOfSatisfying(SAXParseException.class, e -> {
                    assertThat(e.getLineNumber()).isEqualTo(line);
                    assertThat(e.getColumnNumber()).isEqualTo(column);
                    assertThat(e.getMessage()).isEqualTo(message);
                });
    }

    private static String describe(XmlContent node) {
        return switch (node) {
            case XmlText text -> "Text(" + text.text() + ")";
            case XmlCdata cdata -> "Cdata(" + cdata.text() + ")";
            case XmlComment comment -> "Comment(" + comment.text() + ")";
            case XmlProcessingInstruction instruction -> "Instruction(" + instruction.target() + ")";
            case XmlElement element -> "Element(" + element.getQualifiedName() + ")";
        };
    }
}
