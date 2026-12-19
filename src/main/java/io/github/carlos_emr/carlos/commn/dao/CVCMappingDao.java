/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.commn.dao;

import java.util.List;
import java.util.Objects;

import io.github.carlos_emr.carlos.commn.model.CVCMapping;

public interface CVCMappingDao extends AbstractDao<CVCMapping>, CdsExportPatientTableReadDao {
    /** The mapping under this configured name, without falling back to a retired alias. */
    CVCMapping findByOscarName(String oscarName);

    CVCMapping findBySnomedId(String cvcSnomedId);

    /** All candidates for the current and retired names, including conflicting clinic mappings. */
    List<CVCMapping> findMultipleByOscarName(String oscarName);

    /** For interactive prevention selection, use aliases only if the candidates agree. */
    default CVCMapping findByPreventionType(String oscarName) {
        List<CVCMapping> mappings = findMultipleByOscarName(oscarName);
        if (mappings.isEmpty()) {
            return null;
        }
        // A single-result reader cannot choose between conflicting clinic mappings.
        // Keep all candidates available to the prevention disambiguation screen.
        CVCMapping first = mappings.getFirst();
        for (CVCMapping mapping : mappings) {
            if (!Objects.equals(first.getCvcSnomedId(), mapping.getCvcSnomedId())
                    || !Objects.equals(first.getPreferCVC(), mapping.getPreferCVC())) {
                return null;
            }
        }
        // Only a preference saved under the configured name may replace that
        // choice. Do not let row order turn an exact match into an alias.
        return mappings.stream().filter(mapping -> Objects.equals(oscarName, mapping.getOscarName()))
                .findFirst().orElse(first);
    }
}
