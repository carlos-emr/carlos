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
package io.github.carlos_emr.carlos.integration.ereferral.sdc;

import java.time.LocalDate;
import java.util.List;

/**
 * Clean DTO supplying patient demographic and chart summary attributes to the Ontario eForms
 * SDC v1.2.0 Population Engine.
 *
 * <p>{@link #toString()} strictly omits all patient-identifying and clinical values.</p>
 *
 * @since 2026-12-21
 */
public record SdcPatientPopulationContext(
        int demographicNo,
        String givenName,
        String familyName,
        String healthCardNumber,
        LocalDate birthDate,
        String gender,
        List<String> activeProblems,
        List<String> currentMedications,
        List<String> allergies) {

    public SdcPatientPopulationContext {
        activeProblems = activeProblems == null ? List.of() : List.copyOf(activeProblems);
        currentMedications = currentMedications == null ? List.of() : List.copyOf(currentMedications);
        allergies = allergies == null ? List.of() : List.copyOf(allergies);
    }

    @Override
    public String toString() {
        return "SdcPatientPopulationContext{demographicNo=" + demographicNo
                + ", problemsCount=" + activeProblems.size()
                + ", medicationsCount=" + currentMedications.size()
                + ", allergiesCount=" + allergies.size()
                + '}';
    }
}
