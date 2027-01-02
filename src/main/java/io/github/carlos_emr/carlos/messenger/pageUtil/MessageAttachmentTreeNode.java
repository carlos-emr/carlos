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

import java.util.List;

/**
 * Immutable tree nodes representing chart-item attachment XML for rendering in Messenger JSPs.
 *
 * @since 2026-12-31
 */
public final class MessageAttachmentTreeNode {

    private MessageAttachmentTreeNode() {
    }

    /**
     * A top-level category table in an attachment or document transfer tree.
     *
     * @param name  String display label of the table
     * @param items List&lt;Item&gt; child items under this table
     */
    public record Table(String name, List<Item> items) {
        public Table {
            items = List.copyOf(items);
        }
    }

    /**
     * A selectable or displayable item inside a category table.
     *
     * @param itemId    String identifier suffix used for {@code item<itemId>} checkbox names
     * @param name      String item label
     * @param value     String item summary value
     * @param removable boolean {@code true} when the item may be selectively excluded by checkbox
     * @param fields    List&lt;Field&gt; detail fields belonging to this item
     */
    public record Item(String itemId, String name, String value, boolean removable, List<Field> fields) {
        public Item {
            fields = List.copyOf(fields);
        }
    }

    /**
     * A single key-value detail field inside an attachment item.
     *
     * @param name  String field label
     * @param value String field value
     */
    public record Field(String name, String value) {
    }
}
