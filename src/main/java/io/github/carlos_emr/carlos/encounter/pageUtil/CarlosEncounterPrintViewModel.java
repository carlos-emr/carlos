/**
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
 * Modifications by CARLOS Contributors, 2026: extracted from encounter/encounterPrint.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.encounter.pageUtil;

/**
 * Immutable view model for printing a legacy encounter editor chart view
 * ({@code encounter/encounterPrint.jsp}).
 *
 * @param eChartTimeStamp revision timestamp string, or empty when no revision matched
 * @param patientLastName patient's last name
 * @param patientFirstName patient's first name
 * @param patientSex patient's sex code
 * @param patientAge formatted patient age string
 * @param familyDoctorName formatted name of the patient's family physician, or empty
 * @param otherMedLabel custom {@code otherMedications} heading override, or {@code null} for bundle default
 * @param medicalHistoryLabel custom {@code medicalHistory} heading override, or {@code null} for bundle default
 * @param ongoingConcernsLabel custom {@code ongoingConcerns} heading override, or {@code null} for bundle default
 * @param socialHistory recorded social history text
 * @param familyHistory recorded family history text
 * @param medicalHistory recorded medical history text
 * @param ongoingConcerns recorded ongoing concerns text
 * @param reminders recorded reminders text
 * @param encounterText recorded encounter note text
 */
public record CarlosEncounterPrintViewModel(
        String eChartTimeStamp,
        String patientLastName,
        String patientFirstName,
        String patientSex,
        String patientAge,
        String familyDoctorName,
        String otherMedLabel,
        String medicalHistoryLabel,
        String ongoingConcernsLabel,
        String socialHistory,
        String familyHistory,
        String medicalHistory,
        String ongoingConcerns,
        String reminders,
        String encounterText) {
}
