/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; version 3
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.inbox;

import java.util.List;

/**
 * Immutable MVC ViewModel backing {@code /WEB-INF/jsp/oscarMDS/Page.jsp}.
 *
 * @param isListView               boolean true when rendering tabular list view; false for inline reader mode
 * @param pageNum                  int zero-indexed page offset
 * @param pageSize                 int configured page size
 * @param providerNo               String authenticated session provider number
 * @param searchProviderNo         String target inbox provider filter
 * @param ackStatus                String acknowledgment status filter
 * @param inboxDocumentsIncomplete boolean true when document rows were omitted due to incomplete query bounds
 * @param pageFiltered             boolean true when an empty page was occupied by filtered/locked-out rows
 * @param inboxDateSearchType      String active inbox date search mode ({@code "serviceObservation"} or {@code "receivedCreated"})
 * @param endOfResults             boolean true when pagination has definitively reached the end of results
 * @param emptyFirstPage           boolean true when {@code pageNum == 0}
 * @param totalRowCount            int number of rows rendered on this page
 * @param rows                     List of immutable {@link InboxPageRowViewModel} entries
 * @since 2026-12-19
 */
public record InboxPageViewModel(
        boolean isListView,
        int pageNum,
        int pageSize,
        String providerNo,
        String searchProviderNo,
        String ackStatus,
        boolean inboxDocumentsIncomplete,
        boolean pageFiltered,
        String inboxDateSearchType,
        boolean endOfResults,
        List<InboxPageRowViewModel> rows) {

    /**
     * Compact constructor normalizing nullable fields and defensively copying {@code rows}.
     */
    public InboxPageViewModel {
        pageNum = Math.max(0, pageNum);
        pageSize = Math.max(1, pageSize);
        providerNo = providerNo == null ? "" : providerNo;
        searchProviderNo = searchProviderNo == null ? "" : searchProviderNo;
        ackStatus = ackStatus == null ? "" : ackStatus;
        inboxDateSearchType = (inboxDateSearchType == null || inboxDateSearchType.isBlank())
                ? "serviceObservation"
                : inboxDateSearchType;
        rows = rows == null ? List.of() : List.copyOf(rows);
        if (pageFiltered && rows.isEmpty()) {
            endOfResults = false;
        }
    }

    /**
     * Returns whether this view model represents the first inbox page ({@code pageNum == 0}).
     *
     * @return boolean {@code true} when {@code pageNum == 0}
     */
    public boolean emptyFirstPage() {
        return pageNum == 0;
    }

    /**
     * Returns the number of rendered rows on this inbox page.
     *
     * @return int number of rows
     */
    public int totalRowCount() {
        return rows.size();
    }
}
