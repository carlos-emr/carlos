/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications by CARLOS Contributors, 2026: derived from dxResearch.jsp.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.dxresearch.pageUtil;

import java.util.List;

/**
 * Immutable view model for the Disease Registry main page ({@code dxResearch.jsp}).
 *
 * @param demographicNo     int patient demographic number
 * @param providerNo        String provider number string (preserves leading zeros and alphanumeric values)
 * @param patientNameAge    String formatted patient name, sex, and age header label
 * @param disable           boolean true when the user lacks write privilege for diagnosis codes
 * @param showQuicklist     boolean true when the user has write privilege for quick lists
 * @param codingSystems     List<String> configured diagnosis coding systems
 * @param diagnoses         List<DiagnosisRow> patient diagnoses to display
 * @param quickLists        List<QuickListOption> available quick lists with selection state
 * @param quickListItems    List<QuickListItem> items belonging to the selected quick list
 * @param selectedQuickList String name of the offered quick list, or empty when none exists
 * @since 2027-01-01
 */
public record DxResearchViewModel(
        int demographicNo,
        String providerNo,
        String patientNameAge,
        boolean disable,
        boolean showQuicklist,
        List<String> codingSystems,
        List<DiagnosisRow> diagnoses,
        List<QuickListOption> quickLists,
        List<QuickListItem> quickListItems,
        String selectedQuickList) {

    /**
     * Copies list fields defensively to guarantee immutability.
     */
    public DxResearchViewModel {
        codingSystems = List.copyOf(codingSystems);
        diagnoses = List.copyOf(diagnoses);
        quickLists = List.copyOf(quickLists);
        quickListItems = List.copyOf(quickListItems);
        selectedQuickList = selectedQuickList == null ? "" : selectedQuickList;
    }

    /**
     * One diagnosis row shown in the Disease Registry table.
     *
     * @param dxResearchNo         String diagnosis record identifier
     * @param type                 String coding system name
     * @param dxSearchCode         String diagnosis code
     * @param description          String diagnosis description
     * @param startDate            String first-visit start date string
     * @param lastChanged          String last-change date truncated to {@code YYYY-MM-DD}
     * @param status               String diagnosis status ({@code A} active or {@code C} resolved)
     * @param deleteConfirmMessage String confirmation prompt displayed before deleting the row
     */
    public record DiagnosisRow(
            String dxResearchNo,
            String type,
            String dxSearchCode,
            String description,
            String startDate,
            String lastChanged,
            String status,
            String deleteConfirmMessage) {
    }

    /**
     * One option in the quick list dropdown.
     *
     * @param name     String quick list name
     * @param selected boolean true when this option is the single selected list
     */
    public record QuickListOption(String name, boolean selected) {
    }

    /**
     * One item shown inside the selected quick list sidebar.
     *
     * @param type         String coding system name
     * @param dxSearchCode String diagnosis code
     * @param description  String diagnosis description
     */
    public record QuickListItem(String type, String dxSearchCode, String description) {
    }
}
