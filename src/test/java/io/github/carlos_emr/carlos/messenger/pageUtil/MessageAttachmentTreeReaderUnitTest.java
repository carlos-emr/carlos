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
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;

import io.github.carlos_emr.carlos.messenger.docxfer.util.MsgCommxml;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link MessageAttachmentTreeReader}.
 *
 * @since 2026-12-31
 */
@DisplayName("MessageAttachmentTreeReader")
@Tag("unit")
@Tag("messenger")
class MessageAttachmentTreeReaderUnitTest {

    @Test
    void shouldReturnEmptyList_whenRootIsNull() {
        assertThat(MessageAttachmentTreeReader.read(null)).isEmpty();
    }

    @Test
    void shouldParseTablesItemsAndFields_fromAttachmentXml() {
        String xml = "<root><table name=\"FAKE table\">"
                + "<item itemId=\"7\" name=\"FAKE item\" value=\"FAKE value\" removable=\"false\">"
                + "<content><fld name=\"FAKE field\" value=\"FAKE detail\"/></content><data/></item>"
                + "<item itemId=\"8\" name=\"FAKE second\" value=\"FAKE second val\">"
                + "<content><fld name=\"Note\" value=\"FAKE note\"/></content></item>"
                + "</table></root>";
        Document doc = MsgCommxml.parseXML(xml);

        List<MessageAttachmentTreeNode.Table> tables = MessageAttachmentTreeReader.read(doc.getDocumentElement());

        assertThat(tables).hasSize(1);
        assertThat(tables.getFirst().name()).isEqualTo("FAKE table");
        assertThat(tables.getFirst().items()).hasSize(2);
        MessageAttachmentTreeNode.Item first = tables.getFirst().items().get(0);
        assertThat(first.itemId()).isEqualTo("7");
        assertThat(first.name()).isEqualTo("FAKE item");
        assertThat(first.value()).isEqualTo("FAKE value");
        assertThat(first.removable()).isFalse();
        assertThat(first.fields()).containsExactly(new MessageAttachmentTreeNode.Field("FAKE field", "FAKE detail"));
        MessageAttachmentTreeNode.Item second = tables.getFirst().items().get(1);
        assertThat(second.removable()).isTrue();
    }
}
