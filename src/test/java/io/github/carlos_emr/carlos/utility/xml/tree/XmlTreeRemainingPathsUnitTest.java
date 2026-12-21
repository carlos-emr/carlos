/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.io.StringReader;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Paths of the XML tree that the main test classes reach only on their common route: removal of
 * content that sits behind other content, refusals of a bad insertion, the shapes of character
 * data the parser hands over, and the writer's trimming of text.
 *
 * @since 2026-12-21
 */
@Tag("unit")
class XmlTreeRemainingPathsUnitTest {

    private static XmlDocument parse(String xml) throws Exception {
        return XmlUtils.createSecureXmlTreeParser().parse(new StringReader(xml));
    }

    @Test
    void shouldKeepOtherContent_whenRootBehindACommentIsDetached() {
        XmlDocument document = new XmlDocument();
        XmlComment comment = new XmlComment("FAKE note");
        XmlElement root = new XmlElement("root");
        document.addContent(comment).addContent(root);

        root.detach();

        assertThat(document.detachRootElement()).isNull();
        XmlElement replacement = new XmlElement("replacement");
        document.setRootElement(replacement);
        assertThat(document.getContent()).containsExactly(comment, replacement);
    }

    @Test
    void shouldKeepSiblings_whenLaterChildIsDetached() {
        XmlElement parent = new XmlElement("parent");
        XmlElement first = new XmlElement("first");
        XmlElement second = new XmlElement("second");
        parent.addContent(new XmlText("FAKE")).addContent(first).addContent(second);

        second.detach();
        new XmlElement("unattached").detach();

        assertThat(parent.getChildren()).containsExactly(first);
        assertThat(parent.getContentSize()).isEqualTo(2);
    }

    @Test
    void shouldInsertInOrder_whenIndexIsAtEitherEndOrBetween() {
        XmlElement parent = new XmlElement("parent");
        parent.addContent(new XmlElement("b"));

        parent.addContent(0, List.of(new XmlElement("a"), new XmlText("FAKE")));
        parent.addContent(parent.getContentSize(), List.of(new XmlElement("c")));

        assertThat(parent.toXml(XmlFormat.raw())).contains("<parent><a />FAKE<b /><c /></parent>");
    }

    @Test
    void shouldRefuseInsertion_whenIndexIsOutsideTheContent() {
        XmlElement parent = new XmlElement("parent");
        parent.addContent(new XmlElement("a"));

        assertThatThrownBy(() -> parent.addContent(-1, List.of(new XmlText("FAKE"))))
                .isInstanceOf(IndexOutOfBoundsException.class);
        assertThatThrownBy(() -> parent.addContent(2, List.of(new XmlText("FAKE"))))
                .isInstanceOf(IndexOutOfBoundsException.class);
        assertThat(parent.getContentSize()).isEqualTo(1);
    }

    @Test
    void shouldRefuseInsertion_whenTheSameElementIsListedTwice() {
        XmlElement parent = new XmlElement("parent");
        XmlElement child = new XmlElement("child");

        assertThatThrownBy(() -> parent.addContent(0, List.of(new XmlText("FAKE"), child, child)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The same element cannot be added twice");
        assertThat(parent.getContentSize()).isZero();
        assertThat(new XmlElement("other").addContent(child).getChildren()).containsExactly(child);
    }

    @Test
    void shouldRemoveOnlyMatchingChildren_whenTextAndOtherElementsSurround() {
        XmlElement parent = new XmlElement("parent");
        parent.addContent(new XmlText("one"))
                .addContent(new XmlElement("drop"))
                .addContent(new XmlElement("keep"))
                .addContent(new XmlText("two"))
                .addContent(new XmlElement("drop"));

        assertThat(parent.removeChildren("drop")).isTrue();
        assertThat(parent.removeChildren("absent")).isFalse();

        assertThat(parent.toXml(XmlFormat.raw())).contains("<parent>one<keep />two</parent>");
    }

    @Test
    void shouldHoldOneCdataNode_whenCdataSpansLinesAndBuffers() throws Exception {
        String body = "line one\nline two\r\nline three a]b]]c] ]>x " + "x".repeat(20_000);
        XmlDocument document = parse("<r><![CDATA[" + body + "]]></r>");

        List<XmlContent> content = document.getRootElement().getContent();
        assertThat(content).hasSize(1);
        assertThat(content.get(0)).isInstanceOf(XmlCdata.class);
        assertThat(content.get(0).getValue()).isEqualTo(body.replace("\r\n", "\n"));
    }

    @Test
    void shouldFoldTextIntoCdata_whenAnEmptyCdataFollowsIt() throws Exception {
        // The reader this tree replaced does the same: text buffered before an empty CDATA section
        // becomes the content of that section (checked on the pre-port tree).
        XmlDocument document = parse("<r>before<![CDATA[inside]]>after<![CDATA[]]></r>");

        List<XmlContent> content = document.getRootElement().getContent();
        assertThat(content).extracting(node -> node.getClass().getSimpleName() + "=" + node.getValue())
                .containsExactly("XmlText=before", "XmlCdata=inside", "XmlCdata=after");
    }

    @Test
    void shouldHoldNoTextOutsideTheRoot_whenWhiteSpaceSurroundsIt() throws Exception {
        XmlDocument document = parse("  <?xml-stylesheet href=\"FAKE\"?>\n<!--FAKE-->\n<r/>\n<!--after-->\n");

        assertThat(document.getContent())
                .extracting(node -> node.getClass().getSimpleName())
                .containsExactly("XmlProcessingInstruction", "XmlComment", "XmlElement", "XmlComment");
    }

    @Test
    void shouldAcceptAttributeNamespace_whenNoneNullOrPrefixed() {
        XmlNamespace prefixed = XmlNamespace.of("x", "urn:fake");

        assertThat(new XmlAttribute("a", "v", null).getNamespace()).isEqualTo(XmlNamespace.NONE);
        assertThat(new XmlAttribute("a", "v", XmlNamespace.NONE).getNamespace()).isEqualTo(XmlNamespace.NONE);
        assertThat(new XmlAttribute("a", "v", prefixed).getNamespace()).isEqualTo(prefixed);
        assertThatThrownBy(() -> new XmlAttribute("a", "v", XmlNamespace.of("", "urn:fake")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("An attribute in a namespace needs a prefix");
    }

    @Test
    void shouldAcceptTargetsThatOnlyLookLikeXml_butRefuseXmlInAnyCase() {
        for (String target : List.of("xmz", "xyz", "abc", "xmls", "xm")) {
            assertThat(new XmlProcessingInstruction(target, "d").target()).isEqualTo(target);
        }
        for (String target : List.of("xml", "XML", "xMl")) {
            assertThatThrownBy(() -> new XmlProcessingInstruction(target, "d"))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void shouldTrimOnlyTheEnds_whenPrettyPrintingTextRuns() {
        XmlElement mixed = new XmlElement("m");
        mixed.addContent(new XmlText(" \n lead "))
                .addContent(new XmlCdata("  keep  "))
                .addContent(new XmlText(" trail \t\n"));
        XmlElement blank = new XmlElement("b");
        blank.setText(" \n\t ");
        XmlElement plain = new XmlElement("p");
        plain.setText("word");

        assertThat(mixed.toXml(XmlFormat.pretty())).isEqualTo("<m>lead <![CDATA[  keep  ]]> trail</m>");
        assertThat(blank.toXml(XmlFormat.pretty())).isEqualTo("<b />");
        assertThat(plain.toXml(XmlFormat.pretty())).isEqualTo("<p>word</p>");
    }

    @Test
    void shouldWriteSupplementaryCharacters_asReferencesOrLiterally() {
        String pair = new String(Character.toChars(0x1F600));
        XmlElement element = new XmlElement("e");
        element.setAttribute("a", "x" + pair);
        element.setText(pair + "y");

        assertThat(element.toXml(XmlFormat.raw())).isEqualTo("<e a=\"x&#x1f600;\">&#x1f600;y</e>");
        assertThat(element.toXml(XmlFormat.raw().withLiteralSupplementaryCharacters()))
                .isEqualTo("<e a=\"x" + pair + "\">" + pair + "y</e>");
    }
}
