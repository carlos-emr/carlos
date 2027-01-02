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
 * Immutable view model for {@code AddMeasurementData.jsp}.
 *
 * @param demographicNo        patient demographic number
 * @param patientNameAge       formatted patient name, sex, and age label
 * @param templateName         flowsheet template identifier
 * @param readingId            existing reading id when opened read-only for deletion, or {@code ""}
 * @param readOnly             {@code true} when viewing a saved reading
 * @param showForm             {@code true} when the entry or delete form should be rendered
 * @param saveAction           application-relative form action path
 * @param formSubmissionToken  one-shot submission guard token for new readings, or {@code ""}
 * @param numType              number of editable measurement rows
 * @param showMasterDate       {@code true} when more than one row is displayed
 * @param masterDateIndex      element index suffix for the master date input and calendar button
 * @param masterDateValue      initial master date/time value
 * @param calendarLang         allowlisted calendar language script filename
 * @param unavailable          measurement codes whose type or validation rule could not be loaded
 * @param savedSummary         read-only summary when the saved reading's entry rule is absent, or {@code null}
 * @param rows                 editable measurement entry rows
 * @param settings             configuration serialized for {@code carlosAddMeasurementData.js}
 * @since 2027-01-02
 */
public record CarlosAddMeasurementDataViewModel(
        String demographicNo,
        String patientNameAge,
        String templateName,
        String readingId,
        boolean readOnly,
        boolean showForm,
        String saveAction,
        String formSubmissionToken,
        int numType,
        boolean showMasterDate,
        int masterDateIndex,
        String masterDateValue,
        String calendarLang,
        List<String> unavailable,
        SavedSummary savedSummary,
        List<MeasurementRow> rows,
        Settings settings) {

    public CarlosAddMeasurementDataViewModel {
        unavailable = List.copyOf(unavailable);
        rows = List.copyOf(rows);
    }

    /**
     * Read-only display for a saved reading whose type definition is currently unavailable.
     *
     * @param typeCode              measurement type code
     * @param dateObserved          formatted observed timestamp
     * @param dataField             stored measurement value
     * @param measuringInstruction  stored measuring instruction
     * @param comments              stored comment text
     */
    public record SavedSummary(
            String typeCode,
            String dateObserved,
            String dataField,
            String measuringInstruction,
            String comments) {
    }

    /**
     * One measurement input row rendered by {@code AddMeasurementData.jsp}.
     *
     * @param rowIndex             zero-based rendered row index
     * @param measurementCode      requested measurement code
     * @param inputType            type code stored in {@code inputType-<index>}
     * @param inputTypeDisplayName display name for legend and hidden field
     * @param validationId         validation rule identifier
     * @param measuringInstruction measuring instruction value
     * @param valueName            value label from the flowsheet definition
     * @param dateValue            initial observation date/time string
     * @param textValue            initial measurement value string
     * @param commentValue         initial comment string
     * @param dropdown             {@code true} when rendered as a {@code <select>} control
     * @param options              dropdown choices in rule order
     * @param legacyValue          {@code true} when {@code textValue} is non-empty and not among {@code options}
     */
    public record MeasurementRow(
            int rowIndex,
            String measurementCode,
            String inputType,
            String inputTypeDisplayName,
            String validationId,
            String measuringInstruction,
            String valueName,
            String dateValue,
            String textValue,
            String commentValue,
            boolean dropdown,
            List<SelectOption> options,
            boolean legacyValue) {

        public MeasurementRow {
            options = List.copyOf(options);
        }
    }

    /**
     * One {@code <option>} inside a measurement dropdown.
     *
     * @param value    option value attribute
     * @param label    visible option text
     * @param selected {@code true} when pre-selected
     */
    public record SelectOption(String value, String label, boolean selected) {
    }

    /**
     * Client-side settings serialized to {@code data-settings}.
     *
     * @param readOnly           {@code true} when viewing a saved reading read-only
     * @param rowCount           number of measurement rows (upper inclusive bound for {@code masterDateFill})
     * @param calendarCount      number of calendar triggers to attach
     * @param unconfirmedMessage localized error message when saving cannot be confirmed
     */
    public record Settings(
            boolean readOnly,
            int rowCount,
            int calendarCount,
            String unconfirmedMessage) {
    }
}
