/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 *
 * Modifications by CARLOS Contributors, 2026: extracted page model from TemplateFlowSheetPage.jspf.
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable page model for {@code encounter/oscarMeasurements/TemplateFlowSheet.jsp}
 * and its included body fragment {@code TemplateFlowSheetPage.jspf}.
 *
 * @since 2026-12-31
 */
public record CarlosTemplateFlowsheetViewModel(
        String demographicNo,
        String template,
        String flowsheetName,
        String patientNameAge,
        String numEleParam,
        String sdateParam,
        String edateParam,
        String lastOnlyUrl,
        String outOfRangeUrl,
        String overdueUrl,
        String allUrl,
        String customPrintUrl,
        boolean hasOverdue,
        boolean canWriteFlowsheet,
        boolean canWriteFlowsheetBase,
        boolean canReadRx,
        boolean medical,
        String addAllUrl,
        String addAllWindowName,
        String addOverdueUrl,
        String addBmiUrl,
        List<DxEntry> dxList,
        List<RxEntry> rxList,
        List<AllergyEntry> allergyList,
        List<String> warnings,
        List<String> recommendations,
        String topHtml,
        List<FlowsheetRow> rows,
        List<LinkedDrugRow> linkedDrugRows,
        boolean showAssociatedRx,
        List<AssociatedRxGroup> associatedRxGroups,
        List<String> comments,
        Settings settings) {

    public CarlosTemplateFlowsheetViewModel {
        dxList = List.copyOf(dxList);
        rxList = List.copyOf(rxList);
        allergyList = List.copyOf(allergyList);
        warnings = List.copyOf(warnings);
        recommendations = List.copyOf(recommendations);
        rows = List.copyOf(rows);
        linkedDrugRows = List.copyOf(linkedDrugRows);
        associatedRxGroups = List.copyOf(associatedRxGroups);
        comments = List.copyOf(comments);
    }

    /** Patient disease registry row shown in the left sidebar. */
    public record DxEntry(
            String description,
            String abbreviated,
            String dxCode,
            String dxType,
            boolean linked) { }

    /** Active prescription row shown in the left sidebar. */
    public record RxEntry(
            String tooltip,
            String abbreviated,
            String atcCode,
            boolean linked,
            boolean linkable) { }

    /** Active allergy row shown in the left sidebar. */
    public record AllergyEntry(String tooltip, String abbreviated) { }

    /** Either a measurement row or a prevention row in the main flowsheet grid. */
    public record FlowsheetRow(
            boolean prevention,
            boolean hidden,
            String itemId,
            String rowHeading,
            String tooltipHeader,
            String tooltipWarnings,
            String tooltipBody,
            String headerStyle,
            boolean graphable,
            boolean hasGraphPlot,
            String graphUrl,
            String addUrl,
            String addWindowName,
            String preventionAlias,
            boolean preventionUnreadable,
            List<CellEntry> entries) {

        public FlowsheetRow {
            entries = List.copyOf(entries);
        }
    }

    /** One recorded measurement or prevention cell inside a {@link FlowsheetRow}. */
    public record CellEntry(
            boolean hidden,
            String popupUrl,
            String popupWindowName,
            String cellStyle,
            String tooltipHeader,
            String tooltipBody,
            String primaryLabel,
            String secondaryLabel,
            int footnoteIndex,
            String sourceLabUrl) { }

    /** Flowsheet-linked medication history row. */
    public record LinkedDrugRow(String genericName, List<LinkedDrugCourse> courses) {
        public LinkedDrugRow {
            courses = List.copyOf(courses);
        }
    }

    /** One prescription course inside a {@link LinkedDrugRow}. */
    public record LinkedDrugCourse(String brandName, String rxDate) { }

    /** Associated Rx History group for {@code diab2} or {@code chf}. */
    public record AssociatedRxGroup(String drugName, List<String> rxDates) {
        public AssociatedRxGroup {
            rxDates = List.copyOf(rxDates);
        }
    }

    /** Non-sensitive configuration passed to {@code carlosTemplateFlowsheet.js}. */
    public record Settings(String baseFlowsheetUrl, String demographicNo, boolean canWriteFlowsheet) { }
}
