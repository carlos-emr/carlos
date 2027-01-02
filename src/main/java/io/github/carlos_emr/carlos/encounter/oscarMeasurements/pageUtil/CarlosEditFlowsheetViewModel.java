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
 * Immutable view model for {@code adminFlowsheet/EditFlowsheet.jsp}.
 *
 * @param flowsheet           flowsheet identifier
 * @param displayName         saved template display name
 * @param scope               current scope parameter ({@code "clinic"} or {@code ""})
 * @param demographic         trimmed demographic number when present, or {@code ""}
 * @param hasDemographic      {@code true} when a demographic parameter is present
 * @param invalidDemographic  {@code true} when the requested demographic number is malformed or missing
 * @param forAllPatients      {@code true} when the flowsheet is defined for clinic scope
 * @param forYourPatients     {@code true} when the flowsheet is available in provider scope
 * @param errorMessage        optional refusal message, or {@code ""}
 * @param patientLastName     patient last name for the patient-scope banner
 * @param patientFirstName    patient first name for the patient-scope banner
 * @param trackerReturn       Health Tracker return parameters
 * @param backUrl             application-relative back URL when editing for a patient
 * @param yourPatientsUrl     application-relative link to provider scope
 * @param allPatientsUrl      application-relative link to clinic scope
 * @param measurementRows     rows of the main flowsheet table
 * @param customRows          rows of the Custom List tab
 * @param addMeasurementTypes available measurement types for the Add tab
 * @param positionOptions     insert-after positions ({@code 2..count-1})
 * @param exportXml           pretty-printed XML export kept in the hidden textarea
 * @param settings            client-side configuration serialized to {@code data-settings}
 * @since 2027-01-02
 */
public record CarlosEditFlowsheetViewModel(
        String flowsheet,
        String displayName,
        String scope,
        String demographic,
        boolean hasDemographic,
        boolean invalidDemographic,
        boolean forAllPatients,
        boolean forYourPatients,
        String errorMessage,
        String patientLastName,
        String patientFirstName,
        CarlosHealthTrackerReturn trackerReturn,
        String backUrl,
        String yourPatientsUrl,
        String allPatientsUrl,
        List<MeasurementRow> measurementRows,
        List<CustomRow> customRows,
        List<MeasurementTypeOption> addMeasurementTypes,
        List<Integer> positionOptions,
        String exportXml,
        Settings settings) {

    public CarlosEditFlowsheetViewModel {
        measurementRows = List.copyOf(measurementRows);
        customRows = List.copyOf(customRows);
        addMeasurementTypes = List.copyOf(addMeasurementTypes);
        positionOptions = List.copyOf(positionOptions);
    }

    /**
     * One row in the main flowsheet measurement table.
     *
     * @param position       1-based display position
     * @param code           measurement type code
     * @param displayName    configured display name
     * @param guideline      configured guideline text
     * @param preventionItem {@code true} when this row represents a prevention item
     * @param editUrl        application-relative URL to {@code ViewUpdateFlowsheet}
     * @param hidden         {@code true} when hidden in the current effective view
     * @param inheritedHide  {@code true} when hidden at a higher scope
     * @param hasUpdate      {@code true} when the current scope has an update customization
     */
    public record MeasurementRow(
            int position,
            String code,
            String displayName,
            String guideline,
            boolean preventionItem,
            String editUrl,
            boolean hidden,
            boolean inheritedHide,
            boolean hasUpdate) {
    }

    /**
     * One row in the Custom List tab.
     *
     * @param id              customization row identifier
     * @param action          action name ({@code add}, {@code update}, etc.)
     * @param measurement     anchor or target measurement code
     * @param measurementType added measurement type parsed from payload, or {@code ""}
     * @param providerNo      creating provider number
     * @param demographicNo   patient demographic number when patient-scoped
     * @param level           scope level name ({@code clinic}, {@code provider}, or {@code patient})
     * @param higherScope     {@code true} when inherited from a higher scope
     * @param demographicUrl  application-relative link to {@code DemographicEdit}
     */
    public record CustomRow(
            String id,
            String action,
            String measurement,
            String measurementType,
            String providerNo,
            String demographicNo,
            String level,
            boolean higherScope,
            String demographicUrl) {
    }

    /**
     * One selectable measurement type in the Add tab.
     *
     * @param code        measurement type code
     * @param displayName measurement type display name
     */
    public record MeasurementTypeOption(String code, String displayName) {
    }

    /**
     * Client-side configuration for {@code carlosEditFlowsheet.js}.
     *
     * @param flowsheet                  active flowsheet identifier
     * @param displayName                active flowsheet display name
     * @param fromTracker                {@code true} when opened from Health Tracker
     * @param trackerMode                {@code "slim"}, {@code "htracker"}, or {@code ""}
     * @param appointmentNo              validated Health Tracker appointment number, or {@code ""}
     * @param openAddTab                 {@code true} when the Add tab should open automatically
     * @param invalidDemographic         {@code true} when the demographic number was invalid
     * @param csrfUnavailableMessage     message shown if CSRF token cannot be found
     * @param invalidDemographicMessage  message shown for invalid demographic numbers
     * @param promptDemographicMessage   prompt text for choosing a patient demographic number
     * @param revertConfirmMessage       confirmation text before reverting a measurement customization
     */
    public record Settings(
            String flowsheet,
            String displayName,
            boolean fromTracker,
            String trackerMode,
            String appointmentNo,
            boolean openAddTab,
            boolean invalidDemographic,
            String csrfUnavailableMessage,
            String invalidDemographicMessage,
            String promptDemographicMessage,
            String revertConfirmMessage) {
    }
}
