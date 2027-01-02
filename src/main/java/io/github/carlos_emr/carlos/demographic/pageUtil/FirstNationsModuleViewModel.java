/**
 * Copyright 2015. Trimara Corporation. All Rights Reserved.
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
 * Modifications by CARLOS Contributors, 2026.
 * Derived from WEB-INF/jsp/demographic/manageFirstNationsModule.jsp.
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic.pageUtil;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import io.github.carlos_emr.carlos.commn.model.LookupList;

/**
 * View model for {@code WEB-INF/jsp/demographic/manageFirstNationsModule.jsp}.
 *
 * <p>Derived from {@code manageFirstNationsModule.jsp} so the module renders purely with JSTL and
 * CARLOS encoding tags without scriptlets or direct DAO/property lookups.</p>
 *
 * @param demoExt Map of demographic extension values keyed by extension name; never {@code null}
 * @param ethnicityCode Long normalized numeric ethnicity code, or {@code null} when absent or non-numeric
 * @param firstNationCommunities LookupList of First Nation communities, or {@code null} when omitted or unavailable
 * @param showBandNumberOnly boolean {@code true} when community and family detail inputs are hidden
 * @since 2026-12-31
 */
public record FirstNationsModuleViewModel(
        Map<String, String> demoExt,
        Long ethnicityCode,
        LookupList firstNationCommunities,
        boolean showBandNumberOnly) {

    /**
     * Snapshots extension entries into an unmodifiable map while permitting {@code null} values.
     */
    public FirstNationsModuleViewModel {
        demoExt = demoExt == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(demoExt));
    }
}
