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
package io.github.carlos_emr.carlos.hospitalReportManager.gate;

import java.util.List;

/**
 * Immutable ViewModel populated by {@link ViewHRMDocList2Action} for
 * {@code /WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp}.
 *
 * @param demographicNo patient demographic number (empty when none specified)
 * @param orderBy       requested sort column
 * @param orderAsc      whether ascending order was requested
 * @param rows          immutable list of HRM document rows
 * @since 2026-12-18
 */
public record HrmDocumentListViewModel(
        String demographicNo,
        String orderBy,
        boolean orderAsc,
        List<HrmDocumentListRow> rows) {

    /**
     * Immutable single row in the per-patient HRM document list.
     */
    public record HrmDocumentListRow(
            String id,
            String reportType,
            String description,
            String reportStatus,
            String reportDate,
            String timeReceived,
            String categoryName,
            String classSubClass,
            String duplicateLabIds) {

        public HrmDocumentListRow {
            id = id == null ? "" : id;
            reportType = reportType == null ? "" : reportType;
            description = description == null ? "" : description;
            reportStatus = reportStatus == null ? "" : reportStatus;
            reportDate = reportDate == null ? "" : reportDate;
            timeReceived = timeReceived == null ? "" : timeReceived;
            categoryName = categoryName == null ? "" : categoryName;
            classSubClass = classSubClass == null ? "" : classSubClass;
            duplicateLabIds = duplicateLabIds == null ? "" : duplicateLabIds;
        }
    }

    public HrmDocumentListViewModel {
        demographicNo = demographicNo == null ? "" : demographicNo;
        orderBy = (orderBy == null || orderBy.isBlank()) ? "report_date" : orderBy;
        rows = rows == null ? List.of() : List.copyOf(rows);
    }
}
