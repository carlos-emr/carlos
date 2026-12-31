/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.gate;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;

/**
 * What the page with the filters of a configured report sends.
 *
 * @param ticked the numbers of the ticked filters
 * @param values what was entered for the conditions of the filters, under the names that the conditions use
 * @since 2026-12-31
 */
record ReportFilterForm(Set<String> ticked, Map<String, String> values) {

    private static final String TICKED = "filter_";

    /**
     * A ticked filter is {@code filter_<number>}. Every other field counts as a value: its name is not known here, because it
     * stands in the stored condition of a filter, such as {@code startDate1} in {@code formEdited>=${startDate1}}.
     */
    static ReportFilterForm read(HttpServletRequest request) {
        Set<String> ticked = new LinkedHashSet<>();
        Map<String, String> values = new HashMap<>();
        for (String name : Collections.list(request.getParameterNames())) {
            if (name.startsWith(TICKED)) {
                ticked.add(name.substring(TICKED.length()));
            } else {
                values.put(name, request.getParameter(name));
            }
        }
        return new ReportFilterForm(ticked, values);
    }
}
