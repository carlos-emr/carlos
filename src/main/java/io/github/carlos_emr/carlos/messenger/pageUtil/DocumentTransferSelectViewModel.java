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
 * View model for {@code messenger/Transfer/SelectItems.jsp}.
 *
 * @param xmlDocEncoded String Base64-encoded generated document XML posted back on submit
 * @param tables        List&lt;MessageAttachmentTreeNode.Table&gt; parsed chart-item tree
 * @param settings      Settings icon paths for {@code js/messenger/viewAttachment.js}
 * @since 2026-12-31
 */
public record DocumentTransferSelectViewModel(
        String xmlDocEncoded,
        List<MessageAttachmentTreeNode.Table> tables,
        MessageAttachmentViewModel.Settings settings) {

    public DocumentTransferSelectViewModel {
        tables = List.copyOf(tables);
    }
}
