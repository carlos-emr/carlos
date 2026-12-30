/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.hospitalReportManager.view;

import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import java.util.List;

/**
 * Immutable ViewModel rendered by {@code /WEB-INF/jsp/hospitalReportManager/displayHRMDocList.jsp}.
 *
 * @since 2026-12-19
 */
public record HrmDocumentListViewModel(
        String demographicNo,
        String orderBy,
        boolean orderAsc,
        List<HrmDocumentListRow> documents) {

    /**
     * Defensive copy of document rows.
     */
    public HrmDocumentListViewModel {
        demographicNo = demographicNo == null ? "" : demographicNo;
        orderBy = orderBy == null ? "report_date" : orderBy;
        documents = documents == null ? List.of() : List.copyOf(documents);
    }

    /**
     * Immutable row representing one patient HRM report in the per-patient list.
     *
     * @param id              String report ID
     * @param reportType      String report class/type
     * @param description     String user-editable description
     * @param reportStatus    String report status code
     * @param reportDate      String formatted clinical report date
     * @param timeReceived    String formatted receive timestamp
     * @param category        String assigned category display label
     * @param classSubClass   String class/subclass summary
     * @param duplicateLabIds String validated CSV of earlier version IDs
     */
    public record HrmDocumentListRow(
            String id,
            String reportType,
            String description,
            String reportStatus,
            String reportDate,
            String timeReceived,
            String category,
            String classSubClass,
            String duplicateLabIds) {
        public String statusLabelKey() {
            return HrmReportStatusBanner.classify(reportStatus).labelKey();
        }
    }
}
