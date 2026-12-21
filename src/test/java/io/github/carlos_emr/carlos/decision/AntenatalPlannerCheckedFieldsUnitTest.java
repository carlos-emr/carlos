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
package io.github.carlos_emr.carlos.decision;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link AntenatalPlannerCheckedFields}.
 *
 * @since 2026-12-04
 */
@DisplayName("AntenatalPlannerCheckedFields unit tests")
@Tag("unit")
@Tag("decision")
@Tag("security")
class AntenatalPlannerCheckedFieldsUnitTest {

    @Test
    void shouldReturnEmptyJsonArray_whenInputsAreNullOrEmpty() {
        assertThat(AntenatalPlannerCheckedFields.extractCheckedFieldIds(null, null)).isEmpty();
        assertThat(AntenatalPlannerCheckedFields.toJsonArray(null, null)).isEqualTo("[]");
        assertThat(AntenatalPlannerCheckedFields.toJsonArray("", "")).isEqualTo("[]");
    }

    @Test
    void shouldExtractValidatedFieldIdsWithoutLeakingPayloadText_whenXmlContainsQuoteBreakoutValues() {
        String riskXml = "<risk_55>\";alert(document.cookie);//</risk_55><risk_empty>   </risk_empty>";
        String checklistXml = "<checklist_01d>checked</checklist_01d>";

        List<String> ids = AntenatalPlannerCheckedFields.extractCheckedFieldIds(riskXml, checklistXml);
        String json = AntenatalPlannerCheckedFields.toJsonArray(riskXml, checklistXml);

        assertThat(ids).containsExactly("risk_55", "checklist_01d");
        assertThat(json)
                .isEqualTo("[\"risk_55\",\"checklist_01d\"]")
                .doesNotContain("alert")
                .doesNotContain("cookie");
    }

    @Test
    void shouldIgnoreUnsafeOrBlankElementsAndNonElementNodes_whenInspectingParsedDocument() throws Exception {
        DocumentBuilderFactory factory = mock(DocumentBuilderFactory.class);
        DocumentBuilder builder = mock(DocumentBuilder.class);
        Document doc = mock(Document.class);
        Element root = mock(Element.class);
        Node textNode = mock(Node.class);
        Node badName = mock(Node.class);
        Node nullText = mock(Node.class);
        Node valid = mock(Node.class);

        when(textNode.getNodeType()).thenReturn(Node.TEXT_NODE);
        when(badName.getNodeType()).thenReturn(Node.ELEMENT_NODE);
        when(badName.getNodeName()).thenReturn("bad:name");
        when(nullText.getNodeType()).thenReturn(Node.ELEMENT_NODE);
        when(nullText.getNodeName()).thenReturn("risk_null");
        when(nullText.getTextContent()).thenReturn(null);
        when(valid.getNodeType()).thenReturn(Node.ELEMENT_NODE);
        when(valid.getNodeName()).thenReturn("risk_ok-1");
        when(valid.getTextContent()).thenReturn("checked");

        NodeList children = new NodeList() {
            private final List<Node> nodes = List.of(textNode, badName, nullText, valid);

            @Override
            public Node item(int index) {
                return nodes.get(index);
            }

            @Override
            public int getLength() {
                return nodes.size();
            }
        };
        when(root.getChildNodes()).thenReturn(children);
        when(doc.getDocumentElement()).thenReturn(root);
        when(builder.parse(any(InputSource.class))).thenReturn(doc);
        when(factory.newDocumentBuilder()).thenReturn(builder);

        assertThat(AntenatalPlannerCheckedFields.extractCheckedFieldIds("<ignored/>", null, factory))
                .containsExactly("risk_ok-1");
    }

    @Test
    void shouldReturnEmptyList_whenXmlIsMalformedOrContainsDoctypeXxe() throws Exception {
        assertThat(AntenatalPlannerCheckedFields.toJsonArray("<risk_55>unclosed", "")).isEqualTo("[]");
        assertThat(AntenatalPlannerCheckedFields.toJsonArray(
                "<!DOCTYPE foo [<!ENTITY xxe SYSTEM \"file:///etc/passwd\">]><risk_55>&xxe;</risk_55>", ""))
                .isEqualTo("[]");

        DocumentBuilderFactory failingFactory = mock(DocumentBuilderFactory.class);
        when(failingFactory.newDocumentBuilder()).thenThrow(new ParserConfigurationException("disabled"));
        assertThatThrownBy(() -> AntenatalPlannerCheckedFields.extractCheckedFieldIds("<risk_1>checked</risk_1>", "", failingFactory))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Failed to create secure XML parser for antenatal planner");
    }

    @Test
    void shouldReturnEmptyJsonArray_whenJacksonSerializationFails() throws Exception {
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        when(failingMapper.writeValueAsString(any()))
                .thenThrow(new JsonProcessingException("boom") {});

        assertThat(AntenatalPlannerCheckedFields.serializeFieldIds(List.of("risk_1"), failingMapper))
                .isEqualTo("[]");
    }
}
