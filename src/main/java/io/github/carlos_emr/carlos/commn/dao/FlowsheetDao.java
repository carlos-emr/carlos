/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.model.Flowsheet;

public interface FlowsheetDao extends AbstractDao<Flowsheet> {
    List<Flowsheet> findAll();

    Flowsheet findByName(String name);

    /** Map each requested spelling to the first matching row under the database collation. */
    default Map<String, Integer> findSettingIds(List<String> names) {
        Map<String, Integer> matches = new java.util.HashMap<>();
        for (String name : names) {
            Flowsheet settings = findByName(name);
            if (settings != null) {
                matches.put(name, settings.getId());
            }
        }
        return matches;
    }

    /** Requested names whose first matching settings row is disabled. An absent row is enabled. */
    default Set<String> findDisabledNames(List<String> names) {
        // Older implementations can still answer the question using the original lookup.
        Set<String> disabled = new java.util.HashSet<>();
        for (String name : names) {
            Flowsheet settings = findByName(name);
            if (settings != null && !settings.isEnabled()) {
                disabled.add(name);
            }
        }
        return disabled;
    }
}
