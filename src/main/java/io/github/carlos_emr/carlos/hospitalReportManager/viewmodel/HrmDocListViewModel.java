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
package io.github.carlos_emr.carlos.hospitalReportManager.viewmodel;

import java.util.List;

/**
 * Immutable Java 25 ViewModel for the scriptlet-free {@code displayHRMDocList.jsp} per-patient list.
 *
 * @since 2026-12-18
 */
public record HrmDocListViewModel(
        String demographicNo,
        String orderBy,
        boolean orderAsc,
        List<HrmDocListRow> rows) {

    public HrmDocListViewModel {
        demographicNo = demographicNo == null ? "" : demographicNo;
        orderBy = (orderBy == null || orderBy.isBlank()) ? "report_date" : orderBy;
        rows = rows == null ? List.of() : List.copyOf(rows);
    }

    public String getDemographicNo() {
        return demographicNo;
    }

    public String getOrderBy() {
        return orderBy;
    }

    public boolean isOrderAsc() {
        return orderAsc;
    }

    public List<HrmDocListRow> getRows() {
        return rows;
    }

    /**
     * One rendered row in {@code #tblHRM}.
     */
    public record HrmDocListRow(
            String id,
            String reportType,
            String description,
            String reportStatus,
            String reportDate,
            String timeReceived,
            String categoryName,
            String classSubclass,
            String duplicateLabIds) {

        public HrmDocListRow {
            id = id == null ? "" : id;
            reportType = reportType == null ? "" : reportType;
            description = description == null ? "" : description;
            reportStatus = reportStatus == null ? "" : reportStatus;
            reportDate = reportDate == null ? "" : reportDate;
            timeReceived = timeReceived == null ? "" : timeReceived;
            categoryName = categoryName == null ? "" : categoryName;
            classSubclass = classSubclass == null ? "" : classSubclass;
            duplicateLabIds = duplicateLabIds == null ? "" : duplicateLabIds;
        }

        public String getId() {
            return id;
        }

        public String getReportType() {
            return reportType;
        }

        public String getDescription() {
            return description;
        }

        public String getReportStatus() {
            return reportStatus;
        }

        public String getReportDate() {
            return reportDate;
        }

        public String getTimeReceived() {
            return timeReceived;
        }

        public String getCategoryName() {
            return categoryName;
        }

        public String getClassSubclass() {
            return classSubclass;
        }

        public String getDuplicateLabIds() {
            return duplicateLabIds;
        }
    }
}
