/*
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil;

import java.util.List;

/**
 * Immutable page model for {@code Measurements.jsp}.
 *
 * @param demo             String canonical demographic number
 * @param groupName        String configured measurement group name
 * @param patientNameAge   String formatted patient name, sex, and age
 * @param measurementToken String single-submission guard token
 * @param css              String style sheet path parameter value, or {@code null}
 * @param dsHtml           String clinic decision-support template HTML, sanitized client-side before display
 * @param calendarLang     String allowlisted calendar language script filename
 * @param calculatorUrl    String application-relative calculator popup URL
 * @param rows             List of measurement rows in the group
 * @param settings         Settings localized messages serialized for the page script
 * @since 2027-01-01
 */
public record CarlosMeasurementEntryViewModel(
        String demo,
        String groupName,
        String patientNameAge,
        String measurementToken,
        String css,
        String dsHtml,
        String calendarLang,
        String calculatorUrl,
        List<Row> rows,
        Settings settings) {

    public CarlosMeasurementEntryViewModel {
        rows = List.copyOf(rows);
    }

    /**
     * One measurement type row on the entry form.
     *
     * @param type            String measurement type code
     * @param typeDisplayName String display label
     * @param typeDesc        String description tooltip
     * @param validation      String validation rule identifier
     * @param instructions    List of measuring instruction choices
     * @param radioValue      boolean {@code true} when value choices render as radio buttons
     * @param radioOptions    List of trimmed radio option labels when {@code radioValue} is {@code true}
     * @param lastData        String most recently recorded value, or {@code null}
     * @param lastMInstrc     String measuring instruction for the most recent value
     * @param lastDateEntered String formatted entry date for the most recent value
     * @param lastComments    String comment for the most recent value
     * @param historyUrl      String application-relative history popup URL
     */
    public record Row(
            String type,
            String typeDisplayName,
            String typeDesc,
            String validation,
            List<String> instructions,
            boolean radioValue,
            List<String> radioOptions,
            String lastData,
            String lastMInstrc,
            String lastDateEntered,
            String lastComments,
            String historyUrl) {

        public Row {
            instructions = List.copyOf(instructions);
            radioOptions = List.copyOf(radioOptions);
        }
    }

    /**
     * Localized strings consumed by {@code carlosMeasurementEntry.js}.
     *
     * @param parentChangedMessage   String confirmation prompt when parent encounter changed
     * @param unconfirmedMeasurement String error text when save confirmation fails
     */
    public record Settings(String parentChangedMessage, String unconfirmedMeasurement) {
    }
}
