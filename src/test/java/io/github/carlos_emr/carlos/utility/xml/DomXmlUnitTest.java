/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.io.StringReader;
import javax.xml.transform.TransformerException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

@Tag("unit")
class DomXmlUnitTest {
    private static final String XML = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";

    private static Document parse(String xml, boolean aware) throws Exception {
        var factory = XmlUtils.createSecureDocumentBuilderFactory();
        factory.setNamespaceAware(aware);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

    @Test
    void shouldIncludeInheritedNamespaces_whenSourceIsElement() throws Exception {
        String xml = "<r xmlns='a' xmlns:z='z' xmlns:b='b'><z:p b:x='1'><n/></z:p></r>";
        var aware = parse(xml, true).getDocumentElement().getFirstChild();
        var plain = parse(xml, false).getDocumentElement().getFirstChild();
        assertThat(DomXml.serialize(aware, false)).isEqualTo(XML
                + "<z:p xmlns=\"a\" xmlns:b=\"b\" xmlns:z=\"z\" b:x=\"1\"><n/></z:p>");
        assertThat(DomXml.serialize(plain, false)).isEqualTo(XML
                + "<z:p xmlns=\"\" xmlns:b=\"b\" xmlns:z=\"z\" b:x=\"1\"><n/></z:p>");
    }

    @Test
    void shouldSelectXmlForHtmlNames_inOrdinaryNamespaces() throws Exception {
        String xml = "<comments><html xmlns='urn:medical'>value &amp; text</html></comments>";
        for (boolean aware : new boolean[]{false, true}) {
            var child = parse(xml, aware).getDocumentElement().getFirstChild();
            String expected = "<html xmlns=\"urn:medical\">value &amp; text</html>";
            assertThat(DomXml.serialize(child, false)).isEqualTo(XML + expected);
            assertThat(DomXml.serialize(child, true)).isEqualTo(XML + "\n" + expected + "\n");
            var implicit = parse("<comments><xml:html>note</xml:html></comments>", aware);
            assertThat(DomXml.serialize(implicit.getDocumentElement().getFirstChild(), false))
                    .isEqualTo(XML + "<xml:html>note</xml:html>");
            var reset = parse("<r xmlns='urn:medical'><html xmlns=''/></r>", aware);
            assertThatThrownBy(() -> DomXml.serialize(reset.getDocumentElement().getFirstChild(), false))
                    .isInstanceOf(TransformerException.class);
        }
        var inherited = parse("<r xmlns='urn:medical'><HTML><entry/></HTML></r>", true);
        assertThat(DomXml.serialize(inherited.getDocumentElement().getFirstChild(), false))
                .isEqualTo(XML + "<HTML xmlns=\"urn:medical\"><entry/></HTML>");
        assertThat(DomXml.serialize(parse("<html xmlns='urn:medical'/>", false), false))
                .isEqualTo(XML + "<html xmlns=\"urn:medical\"/>");
    }

    @Test
    void shouldKeepTheLegacyXhtmlFormat_forInlineComments() throws Exception {
        String start = "<html xmlns=\"http://www.w3.org/1999/xhtml\">";
        for (boolean aware : new boolean[]{true, false}) {
            var doc = parse(start + "note</html>", aware);
            assertThat(DomXml.serialize(doc, true)).isEqualTo(XML + start + "note</html>");
            doc = parse(start + "<b>note</b><br/><i/></html>", aware);
            String markup = aware ? "<b>note</b><br /><i></i>"
                    : "<b xmlns=\"\">note</b><br xmlns=\"\"></br><i xmlns=\"\"></i>";
            assertThat(DomXml.serialize(doc, false)).isEqualTo(XML + start + markup + "</html>");
            assertThat(DomXml.serialize(parse(start + "</html>", aware), false))
                    .isEqualTo(XML + start + "</html>");
            assertThatThrownBy(() -> DomXml.serialize(parse(start + "<head/></html>", aware), false))
                    .isInstanceOf(TransformerException.class);
        }
        var prefixed = parse("<h:html xmlns:h='http://www.w3.org/1999/xhtml'><h:br/></h:html>", true);
        assertThat(DomXml.serialize(prefixed, false))
                .isEqualTo(XML + "<h:html xmlns:h=\"http://www.w3.org/1999/xhtml\"><h:br /></h:html>");
        var uppercase = parse("<HTML xmlns='http://www.w3.org/1999/xhtml'/>", true);
        assertThat(DomXml.serialize(uppercase, false)).isEqualTo(XML + "<HTML xmlns=\"http://www.w3.org/1999/xhtml\"/>");
        var nonempty = parse(start + "<br>text</br></html>", true);
        assertThat(DomXml.serialize(nonempty, false)).isEqualTo(XML + start + "<br>text</br></html>");
        for (String text : new String[]{"first\nsecond", "word ".repeat(20)}) {
            var doc = parse(start + text + "</html>", true);
            assertThatThrownBy(() -> DomXml.serialize(doc, true)).isInstanceOf(TransformerException.class);
            assertThat(DomXml.serialize(doc, false)).isEqualTo(XML + start + text + "</html>");
        }
    }

    @Test
    void shouldReturnOnlyDeclaration_forEmptyDocument() throws Exception {
        Document empty = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
        assertThat(DomXml.serialize(empty, false)).isEqualTo(XML);
    }

    @Test
    void shouldOmitUndeclaredPrefixes_whenWritingXml10() throws Exception {
        String xml = "<?xml version='1.1'?><r xmlns:p='urn:p'><x xmlns:p=''><y/>"
                + "<p:z xmlns:p='urn:new'/></x><p:sibling/></r>";
        for (boolean aware : new boolean[]{true, false}) {
            var doc = parse(xml, aware);
            var x = doc.getDocumentElement().getFirstChild();
            String subtree = "<x><y/><p:z xmlns:p=\"urn:new\"/></x>";
            String expected = XML + "<r xmlns:p=\"urn:p\">" + subtree + "<p:sibling/></r>";
            assertThat(DomXml.serialize(doc, false)).isEqualTo(expected);
            assertThat(DomXml.serialize(x, false)).isEqualTo(XML + subtree);
            assertThat(DomXml.serialize(x.getFirstChild(), false)).isEqualTo(XML + "<y/>");
            var roundTrip = parse(DomXml.serialize(doc, true), true);
            assertThat(roundTrip.getElementsByTagNameNS("urn:new", "z").getLength()).isOne();
            assertThat(roundTrip.getElementsByTagNameNS("urn:p", "sibling").getLength()).isOne();
        }
    }

    @Test
    void shouldKeepDefaultNamespaceReset_whenReplacingIndentation() throws Exception {
        var doc = parse("<r xmlns='urn:r'> \t\n&#xD;<x xmlns=''><y/></x> </r>", true);
        assertThat(DomXml.serialize(doc, true)).isEqualTo(XML + """

                <r xmlns="urn:r">
                   <x xmlns="">
                      <y/>
                   </x>
                </r>
                """);
        assertThat(DomXml.serialize(parse("<r xmlns=''/>", true), false)).isEqualTo(XML + "<r/>");
    }

    @Test
    void shouldIndentAroundMixedContent_whenSpacePreserveIsSet() throws Exception {
        var doc = parse("<!--a--><?input data?><r><!--first--><e>left<b/>right</e>"
                + "<p xml:space='preserve'>  <a/> <b/>  </p><!--last--></r><?end?>", true);
        assertThat(DomXml.serialize(doc, true)).isEqualTo("""
                <?xml version="1.0" encoding="UTF-8"?>
                <!--a-->
                <?input data?>
                <r><!--first-->
                   <e>left<b/>right</e>
                   <p xml:space="preserve">  <a/> <b/>  </p>
                   <!--last-->
                </r>
                <?end?>
                """);
    }

    @Test
    void shouldWrapLongAttributes_atLegacyWidth() throws Exception {
        for (int length : new int[]{61, 62}) {
            String value = "x".repeat(length);
            var doc = parse("<r><risk b='2' a='" + value + "'/></r>", false);
            String separator = length == 61 ? " " : "\n         ";
            assertThat(DomXml.serialize(doc, true)).isEqualTo(XML + "\n<r>\n   <risk a=\"" + value + "\""
                    + separator + "b=\"2\"/>\n</r>\n");
        }
    }

    @Test
    void shouldRefuseSerialization_whenSourceOrSurrogateIsUnsupported() throws Exception {
        var doc = parse("<r><a/>before</r>", false);
        assertThatThrownBy(() -> DomXml.serialize(null, false)).isInstanceOf(TransformerException.class);
        var entity = doc.createEntityReference("unresolved");
        doc.getDocumentElement().appendChild(entity);
        assertThatThrownBy(() -> DomXml.serialize(doc, false)).isInstanceOf(TransformerException.class);
        doc.getDocumentElement().removeChild(entity);
        assertThatThrownBy(() -> DomXml.serialize(doc.createDocumentFragment(), false))
                .isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.serialize(parse("<html/>", true), false))
                .isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.serialize(parse("<HTML/>", true), false))
                .isInstanceOf(TransformerException.class);
        doc.getDocumentElement().appendChild(doc.createTextNode("after\ud800"));
        assertThatThrownBy(() -> DomXml.serialize(doc, false)).isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.utf8(doc, false)).isInstanceOf(TransformerException.class);
    }

    @Test
    void shouldRejectUnpairedHighSurrogates_inCommentsAndProcessingInstructions() throws Exception {
        var doc = parse("<r><!--😀--><?note 😀?></r>", true);
        assertThat(DomXml.serialize(doc, false)).isEqualTo(XML + "<r><!--😀--><?note 😀?></r>");
        var root = doc.getDocumentElement();
        for (var node = root.getFirstChild(); node != null; node = node.getNextSibling()) {
            node.setNodeValue("\ud800a");
            for (boolean indent : new boolean[]{false, true}) {
                assertThatThrownBy(() -> DomXml.serialize(doc, indent)).isInstanceOf(TransformerException.class);
                assertThatThrownBy(() -> DomXml.utf8(doc, indent)).isInstanceOf(TransformerException.class);
            }
            node.setNodeValue("😀");
        }
    }

    @Test
    void shouldApplyIndentedTextRules_whenLayoutIsSuppressedByXmlSpace() throws Exception {
        var doc = parse("<r xml:space='preserve'><child/></r>", true);
        doc.getDocumentElement().getFirstChild().setTextContent("\ud800a&");
        assertThat(DomXml.serialize(doc, false)).isEqualTo(XML
                + "<r xml:space=\"preserve\"><child>②&amp;</child></r>");
        assertThatThrownBy(() -> DomXml.serialize(doc, true)).isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.utf8(doc, true)).isInstanceOf(TransformerException.class);
    }

    @Test
    void shouldRefuseInvalidAttributeSurrogatePair_withTransformerException() throws Exception {
        var doc = parse("<r/>", false);
        doc.getDocumentElement().setAttribute("v", "\udbff\uffff");
        assertThatThrownBy(() -> DomXml.serialize(doc, false))
                .isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.utf8(doc, false))
                .isInstanceOf(TransformerException.class);
    }

    @Test
    void shouldCombineStrayLowSurrogates_whenSameValueContainsSupplementaryText() throws Exception {
        var doc = parse("<r/>", false);
        var root = doc.getDocumentElement();
        root.setTextContent("😀\udc00a");
        root.setAttribute("v", "\udc00a&😀");
        // The legacy result for DC00 followed by 'a' is U+102461.
        String combined = Character.toString(0x102461);
        String body = "<r v=\"" + combined + "&amp;😀\">😀" + combined + "</r>";
        for (boolean indent : new boolean[]{false, true}) {
            String expected = XML + (indent ? "\n" + body + "\n" : body);
            assertThat(DomXml.serialize(doc, indent)).isEqualTo(expected);
            assertThat(DomXml.utf8(doc, indent)).isEqualTo(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
    }

    @Test
    void shouldKeepSurrogateHandlingLocal_toEachDomValue() throws Exception {
        var doc = parse("<r/>", false);
        var root = doc.getDocumentElement();
        root.appendChild(doc.createTextNode("😀"));
        root.appendChild(doc.createTextNode("\udc00a"));
        assertThat(DomXml.serialize(doc, false)).isEqualTo(XML + "<r>😀\udc00a</r>");
        assertThatThrownBy(() -> DomXml.utf8(doc, false)).isInstanceOf(TransformerException.class);
    }

    @Test
    void shouldPreserveLegacyPairing_whenCompactTextNeedsEscapingOrAttributeStartsWithLowSurrogate() throws Exception {
        var doc = parse("<r/>", false);
        var root = doc.getDocumentElement();
        root.setAttribute("v", "\udc00\ud800");
        root.setTextContent("\ud800a&");
        String expected = XML + "<r v=\"" + Character.toString(0x10fc00) + "\">②&amp;</r>";
        assertThat(DomXml.serialize(doc, false)).isEqualTo(expected);
        assertThat(DomXml.utf8(doc, false)).isEqualTo(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThatThrownBy(() -> DomXml.serialize(doc, true)).isInstanceOf(TransformerException.class);
    }

    @Test
    void shouldRejectIncompleteOrOutOfRangePairs_whenCombiningSurrogates() throws Exception {
        var doc = parse("<r/>", false);
        for (String value : new String[]{"😀\udc00", "😀\udfffa", "\ud800\ud800"}) {
            doc.getDocumentElement().setTextContent(value);
            assertThatThrownBy(() -> DomXml.serialize(doc, false)).isInstanceOf(TransformerException.class);
            assertThatThrownBy(() -> DomXml.utf8(doc, false)).isInstanceOf(TransformerException.class);
        }
    }

    static String[][] recoveredText() {
        return new String[][]{
            {"\ud800&&", "\u2426&amp;"},
            {"\ud800&<", "\u2426&lt;"},
            {"\ud800&\r", "\u2426&#xD;"},
            {"\ud800&\u2028", "\u2426&#x2028;"},
            {"\ud800&\0&\0&", "\u2426&amp;&amp;"},
            {"A&B \ud800<", "A&amp;B \u243c"},
            {"\ud800<tag>&tail", "\u243ctag&gt;&amp;tail"},
            {"\ud800\0&", "\u2400&amp;"}
        };
    }

    @ParameterizedTest(name = "recoverable text case {index}")
    @MethodSource("recoveredText")
    void shouldCombineMalformedPair_whenAnotherCharacterNeedsEscaping(String value, String escaped) throws Exception {
        var doc = parse("<r/>", true);
        doc.getDocumentElement().setTextContent(value);
        String expected = XML + "<r>" + escaped + "</r>";
        assertThat(DomXml.serialize(doc, false)).isEqualTo(expected);
        assertThat(DomXml.utf8(doc, false)).isEqualTo(expected.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertThatThrownBy(() -> DomXml.utf8(doc, true)).isInstanceOf(TransformerException.class);
    }

    static String[][] malformedText() {
        return new String[][]{
            {"<", "&lt;"}, {"&", "&amp;"}, {"&\t\n", "&amp;\t\n"}, {">", "&gt;"}, {"\r", "&#xD;"},
            {"\001", "&#x1;"}, {"\u007f", "&#x7f;"}, {"\u0085", "&#x85;"}, {"\u2028", "&#x2028;"},
            {"\0", ""}, {"\n", "\n"}, {"\t", "\t"}, {"\"", "\""}
        };
    }

    @ParameterizedTest(name = "malformed text case {index}")
    @MethodSource("malformedText")
    void shouldEscapeFollowingCharacter_afterUnpairedHighSurrogate(String following, String escaped) throws Exception {
        var doc = parse("<r/>", false);
        doc.getDocumentElement().setTextContent("\ud800" + following + "tail");
        assertThat(DomXml.serialize(doc, false)).isEqualTo(XML + "<r>\ud800" + escaped + "tail</r>");
        assertThatThrownBy(() -> DomXml.serialize(doc, true))
                .isInstanceOf(TransformerException.class);
        for (boolean indent : new boolean[]{false, true}) {
            assertThatThrownBy(() -> DomXml.utf8(doc, indent))
                    .isInstanceOf(TransformerException.class);
        }
    }

    @Test
    void shouldRefuseUnprefixedNamespacedAttribute_withTransformerException() throws Exception {
        var doc = parse("<r xmlns='urn:root'/>", true);
        doc.getDocumentElement().setAttributeNS("urn:attr", "a", "1");
        assertThatThrownBy(() -> DomXml.serialize(doc, false))
                .isInstanceOf(TransformerException.class);
    }

    @Test
    void shouldSerializeNullNodeValues_withoutThrowingNullPointerException() throws Exception {
        var doc = parse("<r/>", false);
        var root = doc.getDocumentElement();
        root.appendChild(doc.createTextNode(null));
        root.appendChild(doc.createComment(null));
        root.appendChild(doc.createProcessingInstruction("pi", null));
        assertThat(DomXml.serialize(doc, false))
                .isEqualTo(XML + "<r><!----><?pi?></r>");
    }

    @Test
    void shouldStripNulAndContinueEscapingMarkup_inTextAndAttributes() throws Exception {
        var doc = parse("<r/>", false);
        var root = doc.getDocumentElement();
        root.setAttribute("a", "x\0\"<evil>&");
        root.setTextContent("before\0<injected>&after\0<more>");
        String serialized = DomXml.serialize(doc, false);
        assertThat(serialized)
                .isEqualTo(XML + "<r a=\"x&#34;&lt;evil&gt;&amp;\">before&lt;injected&gt;&amp;after&lt;more&gt;</r>");
        assertThat(DomXml.utf8(doc, false))
                .isEqualTo(serialized.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void shouldRejectInvalidCommentAndProcessingInstructionDelimiters_withTransformerException() throws Exception {
        var doubleHyphenDoc = parse("<r/>", false);
        doubleHyphenDoc.getDocumentElement().appendChild(doubleHyphenDoc.createComment("a--b"));
        assertThatThrownBy(() -> DomXml.serialize(doubleHyphenDoc, false))
                .isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.utf8(doubleHyphenDoc, false))
                .isInstanceOf(TransformerException.class);

        var trailingHyphenDoc = parse("<r/>", false);
        trailingHyphenDoc.getDocumentElement().appendChild(trailingHyphenDoc.createComment("trailing-"));
        assertThatThrownBy(() -> DomXml.serialize(trailingHyphenDoc, false))
                .isInstanceOf(TransformerException.class);

        var piDoc = parse("<r/>", false);
        piDoc.getDocumentElement().appendChild(piDoc.createProcessingInstruction("pi", "data?>evil"));
        assertThatThrownBy(() -> DomXml.serialize(piDoc, false))
                .isInstanceOf(TransformerException.class);
    }
}
