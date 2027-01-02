/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.common;

import java.util.List;

/**
 * Immutable page model for {@code common/omdDiseaseList.jsp}.
 *
 * @param diseases List&lt;Disease&gt; ordered OntarioMD disease catalogue entries
 * @since 2027-01-01
 */
public record OntarioMdDiseaseListViewModel(List<Disease> diseases) {

    /** Creates a copy with an immutable disease list. */
    public OntarioMdDiseaseListViewModel {
        diseases = List.copyOf(diseases);
    }

    /**
     * One disease link entry for OntarioMD lookup.
     *
     * @param key   String OntarioMD keyword parameter
     * @param label String human-readable display label
     */
    public record Disease(String key, String label) {
    }
}
