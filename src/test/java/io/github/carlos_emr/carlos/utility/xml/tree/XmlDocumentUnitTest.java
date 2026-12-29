/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The document rows of the tree semantics (Appendix B23, B23a and B24 of the JDOM2 removal plan). */
@Tag("unit")
@DisplayName("XML tree: documents")
class XmlDocumentUnitTest {

    private static final String DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\r\n";

    @Test
    @DisplayName("B23: a document with no root says so, and refuses a second root")
    void shouldRefuseSecondRoot_andReportMissingRoot() {
        XmlDocument empty = new XmlDocument();
        XmlDocument document = new XmlDocument(new XmlElement("r"));

        assertThatThrownBy(empty::getRootElement).isInstanceOf(IllegalStateException.class).hasMessage("Root element not set");
        assertThatThrownBy(() -> document.addContent(new XmlElement("s"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(document.getContent()).hasSize(1);
        assertThat(document.getRootElement().getName()).isEqualTo("r");
    }

    @Test
    @DisplayName("B23: comments, processing instructions, white space and one element belong at the top level, in order")
    void shouldKeepTopLevelContent_inOrder() {
        XmlComment before = new XmlComment("before");
        XmlProcessingInstruction instruction = new XmlProcessingInstruction("pi", "x");
        XmlText space = new XmlText(" \t\r\n");
        XmlElement root = new XmlElement("r");
        XmlDocument document = new XmlDocument().addContent(before).addContent(space).addContent(instruction)
                .addContent(root).addContent(new XmlComment("after"));

        assertThat(document.getContent()).containsExactly(before, space, instruction, root, new XmlComment("after"));
        assertThat(document.getRootElement()).isSameAs(root);
        assertThatThrownBy(() -> document.addContent(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> document.getContent().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t", "\r", "\n", " \t\r\n"})
    @DisplayName("B23a: text made only of space, TAB, CR and LF can sit outside the root, before or after it")
    void shouldAcceptWhiteSpaceText_atTopLevel(String text) {
        XmlDocument document = new XmlDocument().addContent(new XmlText(text)).addContent(new XmlElement("r"))
                .addContent(new XmlText(text));

        assertThat(document.getContent()).hasSize(3);
        assertThat(new XmlDocument().addContent(new XmlText(null)).addContent(new XmlElement("r")).getContent()).hasSize(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"x", " x ", "\u00a0", "\u0085", "\u2028"})
    @DisplayName("B23a: other text, and CDATA of any kind, cannot sit outside the root")
    void shouldRefuseOtherTextAndCdata_atTopLevel(String text) {
        XmlDocument document = new XmlDocument(new XmlElement("r"));

        assertThatThrownBy(() -> document.addContent(new XmlText(text))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> document.addContent(new XmlCdata(text))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> document.addContent(new XmlCdata(""))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> document.addContent(new XmlCdata(" "))).isInstanceOf(IllegalArgumentException.class);
        assertThat(document.getContent()).hasSize(1);
    }

    @Test
    @DisplayName("B23: the content of a document with no root element cannot be read, whatever else it holds")
    void shouldThrowIllegalState_whenContentIsReadWithoutRoot() {
        XmlDocument empty = new XmlDocument();
        XmlDocument commentOnly = new XmlDocument().addContent(new XmlComment("c"));
        XmlDocument detached = new XmlDocument(new XmlElement("r")).addContent(new XmlComment("c"));
        detached.detachRootElement();
        XmlDocument emptied = new XmlDocument(new XmlElement("r"));
        emptied.removeContent();

        for (XmlDocument document : List.of(empty, commentOnly, detached, emptied)) {
            assertThatThrownBy(document::getContent).isInstanceOf(IllegalStateException.class).hasMessage("Root element not set");
        }
        assertThat(commentOnly.toXml(XmlFormat.raw())).isEqualTo(DECLARATION + "<!--c-->\r\n");
        assertThat(detached.toXml(XmlFormat.pretty())).isEqualTo(DECLARATION + "<!--c-->\r\n");
        assertThat(emptied.toXml(XmlFormat.raw())).isEqualTo(DECLARATION);
    }

    @Test
    @DisplayName("B23: a document created with a null root is a document with no root")
    void shouldCreateDocumentWithoutRoot_whenRootIsNull() {
        XmlDocument document = new XmlDocument(null);

        assertThatThrownBy(document::getRootElement).isInstanceOf(IllegalStateException.class).hasMessage("Root element not set");
        assertThat(document.toXml(XmlFormat.raw())).isEqualTo(DECLARATION);
        assertThat(document.detachRootElement()).isNull();
        assertThat(document.removeContent()).isEmpty();
        assertThatThrownBy(() -> document.setRootElement(null)).isInstanceOf(NullPointerException.class);
        XmlElement root = new XmlElement("r");
        assertThat(document.setRootElement(root).getContent()).containsExactly(root);
    }

    @Test
    @DisplayName("B24: detachRootElement, removeContent and setRootElement do as named")
    void shouldDetachRemoveAndReplace_asNamed() {
        XmlElement report = new XmlElement("report");
        XmlComment comment = new XmlComment("c");
        XmlDocument document = new XmlDocument().addContent(comment).addContent(report);

        XmlElement detached = document.detachRootElement();
        assertThat(detached).isSameAs(report);
        assertThat(document.toXml(XmlFormat.raw())).isEqualTo(DECLARATION + "<!--c-->\r\n");
        assertThat(document.detachRootElement()).isNull();

        XmlElement list = new XmlElement("report-list").setContent(detached);
        assertThat(list.getChildren()).containsExactly(report);
        assertThat(document.removeContent()).containsExactly(comment);
        assertThat(document.toXml(XmlFormat.raw())).isEqualTo(DECLARATION);
        assertThat(document.removeContent()).isEmpty();

        assertThat(document.setRootElement(list)).isSameAs(document);
        assertThat(document.getRootElement()).isSameAs(list);
        assertThat(document.getContent()).containsExactly(list);
    }

    @Test
    @DisplayName("B24: setRootElement replaces the root in place, and the old root can be added elsewhere")
    void shouldReplaceRootInPlace_whenSettingRoot() {
        XmlElement first = new XmlElement("r");
        XmlElement second = new XmlElement("s");
        XmlDocument document = new XmlDocument().addContent(new XmlComment("b")).addContent(first)
                .addContent(new XmlComment("a"));

        document.setRootElement(second);

        assertThat(document.getContent()).containsExactly(new XmlComment("b"), second, new XmlComment("a"));
        assertThat(new XmlElement("host").addContent(first).getChildren()).containsExactly(first);
        assertThatThrownBy(() -> new XmlDocument().setRootElement(second)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("B24: removeContent frees the root for another document")
    void shouldFreeTheRoot_whenContentIsRemoved() {
        XmlElement root = new XmlElement("r");
        XmlDocument document = new XmlDocument(root);

        List<XmlContent> removed = document.removeContent();

        assertThat(removed).containsExactly(root);
        assertThat(new XmlDocument(root).getRootElement()).isSameAs(root);
        assertThatThrownBy(() -> removed.add(new XmlComment("x"))).isInstanceOf(UnsupportedOperationException.class);
    }
}
