/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.ereferral.web;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.utility.DtoFormatUtils;

/**
 * What the eReferral pages show to tell whose referral it is.
 *
 * @param name        the patient's name as last name, first name and any alias
 * @param dateOfBirth the date of birth as yyyy-MM-dd, empty when it is not recorded in full
 * @param chartNo     the chart number, empty when the patient has none
 * @since 2026-12-24
 */
public record EReferralPatientDto(String name, String dateOfBirth, String chartNo) {

    static EReferralPatientDto of(Demographic patient) {
        // Not Demographic.getFormattedDob(): it fails on the empty date parts some imports left.
        return new EReferralPatientDto(patient.getFormattedName(),
                DtoFormatUtils.formatDob(
                        patient.getYearOfBirth(), patient.getMonthOfBirth(), patient.getDateOfBirth()),
                patient.getChartNo());
    }
}
