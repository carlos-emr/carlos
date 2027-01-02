/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 */
package io.github.carlos_emr.carlos.form.web;

import java.util.List;
import java.util.Map;

/**
 * Immutable view model shared by the Growth 0–36 month and Growth 2–20 year forms and their print redirect pages.
 *
 * @param link         form link JSP name returned after save
 * @param formId       saved form revision identifier, or {@code 0} for a new form
 * @param viewOnly     whether the form is opened read-only
 * @param provNo       optional {@code provNo} request parameter forwarded in hidden field
 * @param girl         whether the patient's sex is recorded as female ({@code "F"})
 * @param values       form field values keyed by column name
 * @param rowBlocks    grouped measurement rows for rendering form tables without scriptlets
 * @param graphicFiles ordered {@code __cfgGraphicFile} values for print redirect pages
 * @param printFields  hidden input fields forwarded to {@code /form/createpdf} on print redirect pages
 * @param settings     script configuration and localized strings for {@code carlosGrowthForm.js}
 * @since 2027-01-02
 */
public record GrowthFormPageViewModel(
        String link,
        int formId,
        boolean viewOnly,
        String provNo,
        boolean girl,
        Map<String, String> values,
        List<RowBlock> rowBlocks,
        List<String> graphicFiles,
        List<PrintField> printFields,
        Settings settings) {

    public GrowthFormPageViewModel {
        link = link == null ? "" : link;
        provNo = provNo == null ? "" : provNo;
        values = values == null ? Map.of() : Map.copyOf(values);
        rowBlocks = rowBlocks == null ? List.of() : List.copyOf(rowBlocks);
        graphicFiles = graphicFiles == null ? List.of() : List.copyOf(graphicFiles);
        printFields = printFields == null ? List.of() : List.copyOf(printFields);
    }

    /**
     * Table block containing a slice of measurement rows and its print-button numbering.
     *
     * @param blockNumber    one-based block ordinal used for {@code Print Growth} / {@code Print BMI}
     * @param firstHeadCode  {@code print} query value for {@code Head Circ(1)} on 0–36 forms
     * @param secondHeadCode {@code print} query value for {@code Head Circ(2)} on 0–36 forms
     * @param rows           measurement rows belonging to this block
     */
    public record RowBlock(int blockNumber, int firstHeadCode, int secondHeadCode, List<GrowthRow> rows) {
        public RowBlock {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    /**
     * Single measurement entry row for either Growth 0–36 or Growth Chart.
     *
     * @param index    one-based row number
     * @param dateVal  stored {@code date_N} value
     * @param age      stored {@code age_N} value
     * @param weight   stored {@code weight_N} value
     * @param length   stored {@code length_N} (0–36) or {@code stature_N} (2–20) value
     * @param extra    stored {@code headCirc_N} (0–36) or {@code bmi_N} (2–20) value
     * @param comment  stored {@code comment_N} value
     */
    public record GrowthRow(
            int index,
            String dateVal,
            String age,
            String weight,
            String length,
            String extra,
            String comment) {

        public GrowthRow {
            dateVal = dateVal == null ? "" : dateVal;
            age = age == null ? "" : age;
            weight = weight == null ? "" : weight;
            length = length == null ? "" : length;
            extra = extra == null ? "" : extra;
            comment = comment == null ? "" : comment;
        }
    }

    /**
     * Hidden field forwarded to {@code /form/createpdf} on growth print redirect pages.
     *
     * @param name  request parameter name
     * @param value request parameter value
     */
    public record PrintField(String name, String value) {
        public PrintField {
            name = name == null ? "" : name;
            value = value == null ? "" : value;
        }
    }

    /**
     * Script settings serialized into {@code data-settings} for {@code carlosGrowthForm.js}.
     *
     * @param mode           {@code "growth0_36"} or {@code "growthChart"}
     * @param girl           whether to select female print templates
     * @param dob            patient date of birth ({@code yyyy/MM/dd})
     * @param calendarRows   number of date inputs wired to {@code Calendar.setup}
     * @param msgWannaSave   localized confirm prompt for Save
     * @param msgSaveExit    localized confirm prompt for Save and Exit
     * @param msgTypeANumber localized alert for invalid numeric entry
     */
    public record Settings(
            String mode,
            boolean girl,
            String dob,
            int calendarRows,
            String msgWannaSave,
            String msgSaveExit,
            String msgTypeANumber) {
    }
}
