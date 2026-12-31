/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.json.JsonMapper;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Group;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Row;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Storage;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryPlanner.Value;
import io.github.carlos_emr.carlos.demographic.cdsexport.service.CdsExportDataSummaryRegistry.Kind;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Element;

@Tag("unit")
@Tag("cds-export")
class CdsExportSavedFormXmlUnitTest {
    private static final String NAMESPACE = "urn:carlos-emr:saved-form:1";

    @Test
    void shouldPreserveTheRootAndOrderedChildRows_forAContinuedPartOfAnUnknownForm() throws Exception {
        var root = new Row("trail & survey", "private-key", Map.of(
                "answer", Value.text("no"), "comment", Value.text(""), "unknown", Value.sqlNull()));
        var group = new Group(Kind.ENCOUNTER_FORM, root.table(), "old/<42>", List.of(
                root,
                new Row("steps", "key2", Map.of("line", Value.text("second"))),
                new Row("steps", "key1", Map.of("line", Value.text("first")))),
                2, 5, null, false, "private-notice", 3, 4);

        byte[] bytes = CdsExportSavedFormXml.write(group);
        assertThat(bytes).isEqualTo(CdsExportSavedFormXml.write(group));
        assertThat(new String(bytes, StandardCharsets.UTF_8)).doesNotContain("private-key", "private-notice");
        Element form = parse(bytes);
        assertThat(form.getAttribute("revision")).isEqualTo("2");
        assertThat(form.getAttribute("revisions")).isEqualTo("5");
        assertThat(form.getAttribute("part")).isEqualTo("3");
        assertThat(form.getAttribute("parts")).isEqualTo("4");
        var contents = children(form);
        assertThat(contents).extracting(Element::getLocalName)
                .containsExactly("table", "id", "row", "row", "row");
        assertThat(read(contents.get(0))).isEqualTo(root.table());
        assertThat(read(contents.get(1))).isEqualTo("old/<42>");
        var fields = fields(contents.get(2), root.table());
        assertThat(fields.keySet()).containsExactly("answer", "comment", "unknown");
        assertThat(read(fields.get("answer"))).isEqualTo("no");
        assertThat(fields.get("comment").getLocalName()).isEqualTo("text");
        assertThat(read(fields.get("comment"))).isEmpty();
        assertThat(fields.get("unknown").getLocalName()).isEqualTo("null");
        assertThat(read(fields(contents.get(3), "steps").get("line"))).isEqualTo("second");
        assertThat(read(fields(contents.get(4), "steps").get("line"))).isEqualTo("first");
    }

    @Test
    void shouldKeepOrdinaryUnicodeReadable_whenNamesAndLongAnswersResembleMarkup() throws Exception {
        String name = "</name><withheld/><!--\t&\n'";
        String answer = "\tÀ & 東京 🪶 <value>]]>\n".repeat(20_000);
        var group = single(new Row("alias", "private-key", Map.of(name, Value.text(answer))));
        var form = parse(CdsExportSavedFormXml.write(group));
        assertThat(form.getAttribute("part")).isEqualTo("0");
        assertThat(form.getAttribute("parts")).isEqualTo("0");
        var field = fields(children(form).getLast(), "alias").get(name);
        assertThat(field.getLocalName()).isEqualTo("text");
        assertThat(field.hasAttribute("encoding")).isFalse();
        assertThat(field.getTextContent()).isEqualTo(answer);
        assertThat(children(field)).isEmpty();
        assertThat(form.getElementsByTagNameNS(NAMESPACE, "withheld").getLength()).isZero();
    }

    @Test
    void shouldPreserveEveryCodeUnit_whenXmlWouldRejectOrNormalizeTheString() throws Exception {
        String table = "alias\r\n";
        String name = "question\u0001";
        for (String answer : List.of("a\rb", "a\r\nb", "a\0b", "a\ufffeb", "a\uffffb",
                "a\ud800b", "a\udc00b", "x".repeat(3071) + "🪶" + "🌲".repeat(10_000) + "\r")) {
            var row = new Row(table, "private-key", Map.of(name, Value.text(answer)));
            var group = new Group(Kind.ENCOUNTER_FORM, table, "id\r", List.of(row), 1, 1, null, false);
            var form = children(parse(CdsExportSavedFormXml.write(group)));
            assertThat(read(form.get(0))).isEqualTo(table);
            assertThat(read(form.get(1))).isEqualTo("id\r");
            var field = fields(form.getLast(), table).get(name);
            assertThat(field.getAttribute("encoding")).isEqualTo("base64-utf16be");
            assertThat(read(field)).isEqualTo(answer);
        }
    }

    @Test
    void shouldWithholdRegisteredCredentials_beforeWritingTextOrBinaryMetadata() throws Exception {
        var secret = binary("private clue");
        var row = new Row("emailLog", "private-key", Map.of(
                "password", Value.text("private password"), "passwordClue", secret));
        byte[] bytes = CdsExportSavedFormXml.write(single(row));
        assertThat(new String(bytes, StandardCharsets.UTF_8))
                .doesNotContain("private", secret.sha256(), "bytes=", "encoding=\"base64-utf16be\"");
        var fields = fields(children(parse(bytes)).getLast(), row.table());
        assertThat(fields).containsOnlyKeys("password", "passwordClue");
        assertThat(fields.values()).allSatisfy(value -> {
            assertThat(value.getLocalName()).isEqualTo("withheld");
            assertThat(value.getTextContent()).isEmpty();
        });
    }

    @Test
    void shouldMatchTheSummaryBinaryDescription_whenOnlySomeColumnsHoldDecodableText() throws Exception {
        String text = "saved\r\n🪶 answer";
        var body = binary(Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
        var row = new Row("emailLog", "private-key", Map.of(
                "body", body, "internalComment", binary("%%%"), "attachment", body,
                "password", Value.sqlNull(), "passwordClue", Value.text("")));
        var group = single(row);
        var summary = new JsonMapper().readTree(CdsExportDataSummaryPdfService.record(group, null))
                .at("/rows/0/values");
        var fields = fields(children(parse(CdsExportSavedFormXml.write(group))).getLast(), row.table());
        for (String key : List.of("body", "internalComment", "attachment")) {
            Element binary = fields.get(key);
            assertThat(binary.getLocalName()).isEqualTo("binary");
            assertThat(binary.getAttribute("bytes")).isEqualTo(summary.get(key).get("bytes").asText());
            assertThat(binary.getAttribute("sha256")).isEqualTo(summary.get(key).get("sha256").asText());
        }
        var decoded = children(fields.get("body"));
        assertThat(decoded).extracting(Element::getLocalName).containsExactly("decodedText");
        assertThat(read(decoded.getFirst())).isEqualTo(text).isEqualTo(summary.at("/body/decodedText").asText());
        assertThat(fields.get("internalComment").getTextContent()).isEmpty();
        assertThat(fields.get("attachment").getTextContent()).isEmpty();
        assertThat(fields.get("password").getLocalName()).isEqualTo("null");
        assertThat(fields.get("passwordClue").getLocalName()).isEqualTo("text");
    }

    @Test
    void shouldCarryOnlyBinaryMetadata_whenTheCaptureHasNoContentOrPresentation() throws Exception {
        var binary = new Value(Storage.BINARY, null, 4_000_000_000L, "f".repeat(64), null);
        var group = single(new Row("trail", "private-key", Map.of("photo", binary, "empty", binary(""))));
        var fields = fields(children(parse(CdsExportSavedFormXml.write(group))).getLast(), "trail");
        assertThat(fields.get("photo").getAttribute("bytes")).isEqualTo("4000000000");
        assertThat(fields.get("photo").getAttribute("sha256")).isEqualTo(binary.sha256());
        assertThat(fields.get("photo").getTextContent()).isEmpty();
        assertThat(fields.get("empty").getLocalName()).isEqualTo("binary");
        assertThat(fields.get("empty").getAttribute("bytes")).isEqualTo("0");
    }

    @Test
    void shouldDistinguishAllStorageKinds_whenEveryValueIsEmpty() throws Exception {
        var values = Map.of("absent", Value.sqlNull(), "blank", Value.text(""), "file", binary(""));
        assertThat(values.values()).extracting(Value::storage).containsExactlyInAnyOrder(Storage.values());
        var group = single(new Row("trail", "private-key", values));

        var fields = fields(children(parse(CdsExportSavedFormXml.write(group))).getLast(), "trail");

        assertThat(fields.get("absent").getLocalName()).isEqualTo("null");
        assertThat(fields.get("blank").getLocalName()).isEqualTo("text");
        assertThat(fields.get("file").getLocalName()).isEqualTo("binary");
        assertThat(fields.get("file").getAttribute("bytes")).isEqualTo("0");
    }

    @Test
    void shouldReportOnlyTheExportError_whenXmlWritingFails() throws Exception {
        var group = single(new Row("trail", "key", Map.of("answer", Value.text("private answer"))));
        var factory = mock(XMLOutputFactory.class);
        when(factory.createXMLStreamWriter(any(OutputStream.class), eq("UTF-8")))
                .thenThrow(new XMLStreamException("private diagnostic"));
        try (var factories = mockStatic(XMLOutputFactory.class)) {
            factories.when(XMLOutputFactory::newDefaultFactory).thenReturn(factory);
            assertThatThrownBy(() -> CdsExportSavedFormXml.write(group))
                    .isInstanceOf(IOException.class)
                    .hasMessage("CDS_EXPORT_SAVED_FORM_XML_WRITE_FAILED")
                    .hasNoCause();
        }
    }

    private static Group single(Row row) {
        return new Group(Kind.ENCOUNTER_FORM, row.table(), "42", List.of(row), 1, 1, null, false);
    }

    private static Value binary(String value) throws Exception {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        return new Value(Storage.BINARY, null, bytes.length, digest, bytes);
    }

    private static Element parse(byte[] bytes) throws Exception {
        var factory = DocumentBuilderFactory.newDefaultNSInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        var doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
        assertThat(doc.getXmlVersion()).isEqualTo("1.0");
        assertThat(doc.getDocumentElement().getNamespaceURI()).isEqualTo(NAMESPACE);
        assertThat(doc.getDocumentElement().getLocalName()).isEqualTo("savedForm");
        return doc.getDocumentElement();
    }

    private static List<Element> children(Element parent) {
        var children = new ArrayList<Element>();
        for (var node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element child) {
                assertThat(child.getNamespaceURI()).isEqualTo(NAMESPACE);
                children.add(child);
            }
        }
        return children;
    }

    private static Map<String, Element> fields(Element row, String table) {
        var children = children(row);
        assertThat(read(children.getFirst())).isEqualTo(table);
        var fields = new LinkedHashMap<String, Element>();
        for (Element field : children.subList(1, children.size())) {
            assertThat(field.getLocalName()).isEqualTo("field");
            var pair = children(field);
            assertThat(pair).hasSize(2);
            assertThat(pair.getFirst().getLocalName()).isEqualTo("name");
            assertThat(fields.put(read(pair.getFirst()), pair.getLast())).isNull();
        }
        return fields;
    }

    private static String read(Element value) {
        if (!value.hasAttribute("encoding")) return value.getTextContent();
        assertThat(value.getAttribute("encoding")).isEqualTo("base64-utf16be");
        return ByteBuffer.wrap(Base64.getDecoder().decode(value.getTextContent())).asCharBuffer().toString();
    }
}
