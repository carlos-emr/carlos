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
 * View model for {@code messenger/ViewAttachment.jsp}.
 *
 * @param xmlDocEncoded String Base64-encoded XML document posted back when saving attachments
 * @param attId         String message identifier
 * @param attachmentKey String forwarding key for the message view, or empty string
 * @param tables        List&lt;MessageAttachmentTreeNode.Table&gt; parsed chart-item tree
 * @param settings      Settings client-side configuration for {@code js/messenger/viewAttachment.js}
 * @since 2026-12-31
 */
public record MessageAttachmentViewModel(
        String xmlDocEncoded,
        String attId,
        String attachmentKey,
        List<MessageAttachmentTreeNode.Table> tables,
        Settings settings) {

    public MessageAttachmentViewModel {
        tables = List.copyOf(tables);
    }

    /**
     * Settings passed to the attachment tree script.
     *
     * @param plusIconSrc   String URL for the collapsed-node icon
     * @param minusIconSrc  String URL for the expanded-node icon
     * @param closeConfirm  String localized confirmation prompt when closing the window
     */
    public record Settings(String plusIconSrc, String minusIconSrc, String closeConfirm) {
    }
}
