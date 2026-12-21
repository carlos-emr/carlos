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

/** The document rows of the tree semantics (Appendix B23 and B24 of the JDOM2 removal plan). */
@Tag("unit")
@DisplayName("XML tree: documents")
class XmlDocumentUnitTest {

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
    @DisplayName("B23: only comments, processing instructions and one element belong at the top level")
    void shouldRefuseTextAtTopLevel_andKeepOrder() {
        XmlComment before = new XmlComment("before");
        XmlProcessingInstruction instruction = new XmlProcessingInstruction("pi", "x");
        XmlElement root = new XmlElement("r");
        XmlDocument document = new XmlDocument().addContent(before).addContent(instruction).addContent(root)
                .addContent(new XmlComment("after"));

        assertThat(document.getContent()).containsExactly(before, instruction, root, new XmlComment("after"));
        assertThat(document.getRootElement()).isSameAs(root);
        assertThatThrownBy(() -> document.addContent(new XmlText("x"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> document.addContent(new XmlCdata("x"))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> document.addContent(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> document.getContent().clear()).isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    @DisplayName("B24: detachRootElement, removeContent and setRootElement do as named")
    void shouldDetachRemoveAndReplace_asNamed() {
        XmlElement report = new XmlElement("report");
        XmlComment comment = new XmlComment("c");
        XmlDocument document = new XmlDocument().addContent(comment).addContent(report);

        XmlElement detached = document.detachRootElement();
        assertThat(detached).isSameAs(report);
        assertThat(document.getContent()).containsExactly(comment);
        assertThat(document.detachRootElement()).isNull();

        XmlElement list = new XmlElement("report-list").setContent(detached);
        assertThat(list.getChildren()).containsExactly(report);
        assertThat(document.removeContent()).containsExactly(comment);
        assertThat(document.getContent()).isEmpty();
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
