/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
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
 */
package io.github.carlos_emr.carlos.prescript.web;

import java.util.List;

/**
 * Immutable page model for {@code WEB-INF/jsp/{rx,carlosrx}/SelectReason.jsp}.
 *
 * @param demoNo String patient demographic number
 * @param drugId String medication identifier
 * @param message String status or validation message, or {@code null} when none
 * @param settings Settings JSON configuration passed to {@code selectReason.js}
 * @param dxList List of patient diagnosis registry entries
 * @param reasons List of active drug reasons currently recorded for the medication
 * @since 2027-01-01
 */
public record SelectReasonViewModel(
        String demoNo,
        String drugId,
        String message,
        Settings settings,
        List<DxEntry> dxList,
        List<ReasonEntry> reasons) {

    public SelectReasonViewModel {
        dxList = List.copyOf(dxList);
        reasons = List.copyOf(reasons);
    }

    /**
     * Client-side configuration consumed by {@code js/rx/selectReason.js}.
     *
     * @param contextPath String servlet context path used by {@code dxJSONCodeSearch.js}
     */
    public record Settings(String contextPath) {
    }

    /**
     * One entry in the patient diagnosis registry sidebar.
     *
     * @param code String ICD-9 code
     * @param description String full diagnosis description
     * @param shortDescription String truncated diagnosis description for display
     * @param title String combined tooltip text
     */
    public record DxEntry(String code, String description, String shortDescription, String title) {
    }

    /**
     * One active indication row for the selected medication.
     *
     * @param id Integer primary key of the {@code DrugReason} record
     * @param codingSystem String coding system identifier
     * @param code String diagnosis code
     * @param description String resolved code description
     * @param comments String clinician comments
     * @param primaryReason boolean {@code true} when marked as the primary indication
     * @param providerNo String provider number who recorded the reason
     * @param dateCoded String coded date display text
     * @param archiveRowId String DOM id of the collapsible archive row
     */
    public record ReasonEntry(
            Integer id,
            String codingSystem,
            String code,
            String description,
            String comments,
            boolean primaryReason,
            String providerNo,
            String dateCoded,
            String archiveRowId) {
    }
}
