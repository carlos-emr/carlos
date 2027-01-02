/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.messenger.pageUtil;

import java.util.ArrayList;
import java.util.List;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Converts a document-transfer / chart-attachment XML DOM element into immutable display records
 * so JSPs render the tree purely with JSTL and OWASP encoding.
 *
 * @since 2026-12-31
 */
public final class MessageAttachmentTreeReader {

    private MessageAttachmentTreeReader() {
    }

    /**
     * Reads all child table elements under the document root.
     *
     * @param root Element root node of the attachment XML document, may be {@code null}
     * @return List&lt;MessageAttachmentTreeNode.Table&gt; immutable list of category tables
     */
    public static List<MessageAttachmentTreeNode.Table> read(Element root) {
        if (root == null) {
            return List.of();
        }
        List<MessageAttachmentTreeNode.Table> tables = new ArrayList<>();
        NodeList children = root.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element tableEl) {
                tables.add(readTable(tableEl));
            }
        }
        return List.copyOf(tables);
    }

    private static MessageAttachmentTreeNode.Table readTable(Element tableEl) {
        List<MessageAttachmentTreeNode.Item> items = new ArrayList<>();
        NodeList children = tableEl.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element itemEl) {
                items.add(readItem(itemEl));
            }
        }
        return new MessageAttachmentTreeNode.Table(tableEl.getAttribute("name"), items);
    }

    private static MessageAttachmentTreeNode.Item readItem(Element itemEl) {
        List<MessageAttachmentTreeNode.Field> fields = new ArrayList<>();
        NodeList children = itemEl.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element contentEl && "content".equals(contentEl.getTagName())) {
                readFields(contentEl, fields);
            }
        }
        boolean removable = !"false".equalsIgnoreCase(itemEl.getAttribute("removable"));
        return new MessageAttachmentTreeNode.Item(
                itemEl.getAttribute("itemId"),
                itemEl.getAttribute("name"),
                itemEl.getAttribute("value"),
                removable,
                fields);
    }

    private static void readFields(Element contentEl, List<MessageAttachmentTreeNode.Field> fields) {
        NodeList children = contentEl.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child instanceof Element fldEl && "fld".equals(fldEl.getTagName())) {
                fields.add(new MessageAttachmentTreeNode.Field(
                        fldEl.getAttribute("name"),
                        fldEl.getAttribute("value")));
            }
        }
    }
}
