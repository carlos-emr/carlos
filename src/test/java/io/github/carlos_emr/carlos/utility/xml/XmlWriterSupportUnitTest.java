/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.xml.sax.InputSource;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import java.io.StringReader;
import java.io.StringWriter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("xml")
class XmlWriterSupportUnitTest {
    @Test
    void shouldPreserveMixedContentAndNamespaces_whenReplacingOnlyTheSelectedElement() throws Exception {
        var factory = XmlUtils.createSecureDocumentBuilderFactory();
        factory.setNamespaceAware(true);
        var parser = factory.newDocumentBuilder();
        String source = """
                <data xmlns="urn:data" xmlns:m="urn:meta" id="a&amp;b" m:kind="file">\
                before<!--note--><?info test?><![CDATA[<text>]]>\
                <m:include>replace me</m:include><m:include>keep me</m:include>after</data>""";
        var root = parser.parse(new InputSource(new StringReader(source))).getDocumentElement();
        var selected = root.getElementsByTagNameNS("urn:meta", "include").item(0);
        var output = new StringWriter();
        var writer = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(output);
        XmlWriterSupport.copy(root, writer, element -> {
            if (element != selected) return false;
            writer.writeCharacters("replacement");
            return true;
        });
        writer.flush();

        assertThat(output.toString()).contains("<!--note--><?info test?><![CDATA[<text>]]>");
        var copy = parser.parse(new InputSource(new StringReader(output.toString()))).getDocumentElement();
        assertThat(copy.getNamespaceURI()).isEqualTo("urn:data");
        assertThat(copy.getAttribute("id")).isEqualTo("a&b");
        assertThat(copy.getAttributeNS("urn:meta", "kind")).isEqualTo("file");
        assertThat(copy.getElementsByTagNameNS("urn:meta", "include").getLength()).isOne();
        assertThat(copy.getTextContent()).isEqualTo("before<text>replacementkeep meafter");
    }

    @Test
    void shouldRejectUnsupportedNodes_whenCopyingAPayload() throws Exception {
        var document = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().newDocument();
        var root = document.createElementNS(null, "data");
        root.appendChild(document.createEntityReference("unresolved"));
        var writer = XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(new StringWriter());
        assertThatThrownBy(() -> XmlWriterSupport.copy(root, writer, element -> false))
                .isInstanceOf(XMLStreamException.class).hasMessageContaining("Unsupported node");
    }
}
