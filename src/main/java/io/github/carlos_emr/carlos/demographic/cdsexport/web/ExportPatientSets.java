/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.demographic.cdsexport.web;

import io.github.carlos_emr.carlos.commn.dao.DemographicSetsDao;
import io.github.carlos_emr.carlos.commn.model.DemographicSets;
import java.util.List;
import org.springframework.stereotype.Service;

/**
 * Resolve a set once, at submission. Membership never confers access to a chart.
 *
 * @since 2026-12-29
 */
@Service
public class ExportPatientSets {
    private final DemographicSetsDao sets;

    /**
     * Create the selection resolver. Callers authorize each chart separately.
     *
     * @param sets DemographicSetsDao providing saved set names and membership
     */
    public ExportPatientSets(DemographicSetsDao sets) {
        this.sets = sets;
    }

    /**
     * List distinct nonblank set names, preserving case and accents.
     *
     * @return List of exact String names in natural order
     */
    public List<String> names() {
        return sets.findSetNames().stream().filter(name -> name != null && !name.isBlank()).distinct().sorted().toList();
    }

    /**
     * Freeze membership at submission, filtering out collation-only matches.
     *
     * @param name String exact stored set name
     * @return List of distinct Integer patient numbers in ascending order
     * @throws IllegalArgumentException for an unknown, empty or invalid set
     */
    public List<Integer> members(String name) {
        if (name == null || name.isBlank() || !names().contains(name)) throw invalid();
        // The database collation can also match other names. Never widen a selection.
        var ids = sets.findBySetName(name).stream().filter(row -> name.equals(row.getName()))
                .map(DemographicSets::getDemographicNo).distinct().sorted().toList();
        if (ids.isEmpty() || ids.getFirst() < 1) throw invalid();
        return ids;
    }

    /**
     * Resolve exactly one of the two mutually exclusive selectors.
     *
     * @param number String positive patient number, absent or empty when choosing a set
     * @param set String exact set name, absent or empty for a single patient
     * @return List of distinct Integer patient numbers in ascending order
     * @throws IllegalArgumentException for ambiguous, missing or invalid input, including an empty set
     */
    public List<Integer> patients(String number, String set) {
        if (number == null || number.isEmpty()) return members(set);
        if (set != null && !set.isEmpty() || !number.matches("[1-9][0-9]{0,9}")) throw invalid();
        return List.of(Integer.parseInt(number));
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("CDS_EXPORT_SELECTION_INVALID");
    }
}
