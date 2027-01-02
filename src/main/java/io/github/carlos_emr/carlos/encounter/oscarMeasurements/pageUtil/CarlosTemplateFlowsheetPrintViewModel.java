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
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable view model for {@code TemplateFlowSheetPrint.jsp}.
 *
 * @param demographicNo       canonical patient demographic number
 * @param templateName        flowsheet template identifier
 * @param flowsheetName       display name of the flowsheet
 * @param patientNameAge      formatted patient name, sex, and age label
 * @param printView           {@code true} when rendering the print preview sheet
 * @param viewMode            raw validated view filter ({@code "lastOnly"}, {@code "outOfRange"}, or {@code ""})
 * @param lastOnly            {@code true} when the Last Only view is active
 * @param outOfRange          {@code true} when the Out of Range view is active
 * @param ownChoice           {@code true} when at least one selected item overrides the default print style
 * @param today               current date formatted as {@code yyyy-MM-dd}
 * @param trackerReturn       Health Tracker return parameters
 * @param backUrl             application-relative back link URL
 * @param allUrl              application-relative URL for the All view
 * @param lastOnlyUrl         application-relative URL for the Last Only view
 * @param outOfRangeUrl       application-relative URL for the Out of Range view
 * @param itemRows            measurement and prevention sections in display order
 * @param drugRows            ATC-grouped prescription sections
 * @param comments            collected comments for measurements and preventions
 * @param warnings            decision support warning strings
 * @param recommendations     decision support recommendation strings
 * @param dsProblems          {@code true} when decision support reported errors
 * @param showComments        {@code true} when the comments section should be visible
 * @param showRecommendations {@code true} when the recommendations section should be visible
 * @param settings            script configuration serialized to {@code data-settings}
 * @since 2027-01-02
 */
public record CarlosTemplateFlowsheetPrintViewModel(
        String demographicNo,
        String templateName,
        String flowsheetName,
        String patientNameAge,
        boolean printView,
        String viewMode,
        boolean lastOnly,
        boolean outOfRange,
        boolean ownChoice,
        String today,
        CarlosHealthTrackerReturn trackerReturn,
        String backUrl,
        String allUrl,
        String lastOnlyUrl,
        String outOfRangeUrl,
        List<ItemRow> itemRows,
        List<DrugRow> drugRows,
        List<String> comments,
        List<String> warnings,
        List<String> recommendations,
        boolean dsProblems,
        boolean showComments,
        boolean showRecommendations,
        Settings settings) {

    public CarlosTemplateFlowsheetPrintViewModel {
        itemRows = List.copyOf(itemRows);
        drugRows = List.copyOf(drugRows);
        comments = List.copyOf(comments);
        warnings = List.copyOf(warnings);
        recommendations = List.copyOf(recommendations);
    }

    /**
     * One measurement or prevention section.
     *
     * @param measureCode          measurement or prevention item key
     * @param measurementSection   {@code true} for measurement items, {@code false} for prevention items
     * @param sectionHidden        {@code true} when the whole section should be hidden
     * @param selected             {@code true} when pre-checked by the patient handout preset
     * @param heading              row heading text
     * @param displayName          item display name
     * @param guideline            item guideline text
     * @param valueName            measurement value label
     * @param preventionUnreadable {@code true} when prevention data could not be loaded
     * @param entries              individual readings or doses in this section
     */
    public record ItemRow(
            String measureCode,
            boolean measurementSection,
            boolean sectionHidden,
            boolean selected,
            String heading,
            String displayName,
            String guideline,
            String valueName,
            boolean preventionUnreadable,
            List<ItemEntry> entries) {

        public ItemRow {
            entries = List.copyOf(entries);
        }
    }

    /**
     * One reading or prevention dose box.
     *
     * @param hidden            {@code true} when hidden by view/range/count filtering
     * @param popupUrl          application-relative popup URL
     * @param bgColour          validated CSS background colour, or {@code ""}
     * @param titleText         hover title for measurements
     * @param valueText         measurement value or prevention age
     * @param dateText          observed or prevention date string
     * @param monthsSinceText   months since observed for measurements
     * @param commentNumber     1-based footnote index, or {@code 0} when no comment
     * @param tooltipHeader     prevention tooltip header text
     * @param tooltipBody       prevention tooltip body text
     */
    public record ItemEntry(
            boolean hidden,
            String popupUrl,
            String bgColour,
            String titleText,
            String valueText,
            String dateText,
            String monthsSinceText,
            int commentNumber,
            String tooltipHeader,
            String tooltipBody) {
    }

    /**
     * One ATC-coded medication section.
     *
     * @param atcCode       ATC drug code
     * @param sectionHidden {@code true} when hidden in print preview
     * @param genericName   medication generic name
     * @param entries       prescriptions in display order
     */
    public record DrugRow(
            String atcCode,
            boolean sectionHidden,
            String genericName,
            List<DrugEntry> entries) {

        public DrugRow {
            entries = List.copyOf(entries);
        }
    }

    /**
     * One prescription entry box.
     *
     * @param hidden    {@code true} when hidden by view/range/count filtering
     * @param brandName brand name label
     * @param rxDate    formatted prescription date string
     */
    public record DrugEntry(boolean hidden, String brandName, String rxDate) {
    }

    /**
     * Client-side configuration for {@code carlosTemplateFlowsheetPrint.js}.
     *
     * @param activeView validated button key ({@code "all"}, {@code "lastOnly"}, or {@code "outOfRange"})
     */
    public record Settings(String activeView) {
    }
}
