/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.util.List;

/**
 * Immutable ViewModel for {@code /WEB-INF/jsp/oscarMDS/Page.jsp}.
 *
 * @since 2026-12-18
 */
public record InboxPageViewModel(
        boolean isListView,
        int pageNum,
        Integer pageSize,
        String providerNo,
        String searchProviderNo,
        String ackStatus,
        boolean inboxDocumentsIncomplete,
        boolean pageFiltered,
        String dateSearchType,
        boolean showNoMoreItems,
        boolean noMoreItemsFirstPage,
        int totalRowCount,
        String oldestLab,
        List<InboxPageRowViewModel> rows) {

    public InboxPageViewModel {
        providerNo = providerNo == null ? "" : providerNo;
        searchProviderNo = searchProviderNo == null ? "" : searchProviderNo;
        ackStatus = ackStatus == null ? "" : ackStatus;
        dateSearchType = (dateSearchType == null || dateSearchType.isBlank())
                ? "serviceObservation"
                : dateSearchType;
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    public boolean isListView() {
        return isListView;
    }

    public boolean getIsListView() {
        return isListView;
    }

    public int getPageNum() {
        return pageNum;
    }

    public Integer getPageSize() {
        return pageSize;
    }

    public String getProviderNo() {
        return providerNo;
    }

    public String getSearchProviderNo() {
        return searchProviderNo;
    }

    public String getAckStatus() {
        return ackStatus;
    }

    public boolean isInboxDocumentsIncomplete() {
        return inboxDocumentsIncomplete;
    }

    public boolean isPageFiltered() {
        return pageFiltered;
    }

    public String getDateSearchType() {
        return dateSearchType;
    }

    public boolean isShowNoMoreItems() {
        return showNoMoreItems;
    }

    public boolean isNoMoreItemsFirstPage() {
        return noMoreItemsFirstPage;
    }

    public int getTotalRowCount() {
        return totalRowCount;
    }

    public String getOldestLab() {
        return oldestLab;
    }

    public List<InboxPageRowViewModel> getRows() {
        return rows;
    }
}
