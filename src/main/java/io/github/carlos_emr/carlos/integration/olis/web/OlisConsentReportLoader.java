/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.integration.olis.dao.OlisConsentOverrideLogDao;
import io.github.carlos_emr.carlos.integration.olis.model.OlisConsentOverrideLog;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

/** Finds the recorded overrides of consent blocks, by patient or without a filter. */
@Component
@Lazy
public class OlisConsentReportLoader {

    private final OlisConsentOverrideLogDao overrides;
    private final DemographicDao patients;

    public OlisConsentReportLoader(OlisConsentOverrideLogDao overrides, DemographicDao patients) {
        this.overrides = overrides;
        this.patients = patients;
    }

    /**
     * The most recent entries.
     *
     * @param demographicNo only those of this patient, or {@code null}
     * @param lastName      only those of patients with this text in their last name, or {@code null}
     */
    List<OlisConsentOverrideLog> find(Integer demographicNo, String lastName, int limit) {
        if (demographicNo != null) {
            return lastName == null || isNamed(patients.getDemographicById(demographicNo), lastName)
                    ? overrides.findByDemographicNo(demographicNo, limit) : List.of();
        }
        if (lastName == null) {
            return overrides.findRecent(limit);
        }
        List<Integer> named = Objects.requireNonNullElse(patients.searchDemographic(lastName), List.<Demographic>of())
                .stream().filter(patient -> isNamed(patient, lastName) && patient.getDemographicNo() != null)
                .map(Demographic::getDemographicNo).toList();
        return named.isEmpty() ? List.of() : overrides.findByDemographicNos(named, limit);
    }

    private static boolean isNamed(Demographic patient, String lastName) {
        return patient != null && patient.getLastName() != null
                && patient.getLastName().toLowerCase(Locale.ROOT).contains(lastName.toLowerCase(Locale.ROOT));
    }
}
