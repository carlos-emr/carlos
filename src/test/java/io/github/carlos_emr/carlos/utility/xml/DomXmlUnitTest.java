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
    void shouldIncludeInheritedNamespacesOnElementSources() throws Exception {
        String xml = "<r xmlns='a' xmlns:z='z' xmlns:b='b'><z:p b:x='1'><n/></z:p></r>";
        var aware = parse(xml, true).getDocumentElement().getFirstChild();
        var plain = parse(xml, false).getDocumentElement().getFirstChild();
        assertThat(DomXml.serialize(aware, false)).isEqualTo(XML
                + "<z:p xmlns=\"a\" xmlns:b=\"b\" xmlns:z=\"z\" b:x=\"1\"><n/></z:p>");
        assertThat(DomXml.serialize(plain, false)).isEqualTo(XML
                + "<z:p xmlns=\"\" xmlns:b=\"b\" xmlns:z=\"z\" b:x=\"1\"><n/></z:p>");
    }

    @Test
    void shouldIndentAroundMixedContentAndPreserveSpace() throws Exception {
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
    void shouldWrapLongAttributesAtTheLegacyWidth() throws Exception {
        for (int length : new int[]{61, 62}) {
            String value = "x".repeat(length);
            var doc = parse("<r><risk b='2' a='" + value + "'/></r>", false);
            String separator = length == 61 ? " " : "\n         ";
            assertThat(DomXml.serialize(doc, true)).isEqualTo(XML + "\n<r>\n   <risk a=\"" + value + "\""
                    + separator + "b=\"2\"/>\n</r>\n");
        }
    }

    @Test
    void shouldRefuseUnsupportedSourcesAndIncompleteSurrogates() throws Exception {
        var doc = parse("<r><a/>before</r>", false);
        assertThatThrownBy(() -> DomXml.serialize(doc.createDocumentFragment(), false))
                .isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.serialize(parse("<html/>", true), false))
                .isInstanceOf(TransformerException.class);
        doc.getDocumentElement().appendChild(doc.createTextNode("after\ud800"));
        assertThatThrownBy(() -> DomXml.serialize(doc, false)).isInstanceOf(TransformerException.class);
        assertThatThrownBy(() -> DomXml.utf8(doc, false)).isInstanceOf(TransformerException.class);
    }
}
