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
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;

/**
 * What the form of the clinical reports sends.
 *
 * @param denominator the group of patients
 * @param numerator the first condition, which every report has
 * @param moreNumerators the places for further conditions, also the empty ones
 * @param measurements what the report shows beside each patient: the type of the measurement under the name of its field
 * @param showfields the ticked columns of the patient
 * @param includeNonPositiveResults whether the list also names the patients who do not meet the first condition
 * @since 2026-12-31
 */
record ClinicalReportForm(Choice denominator, Choice numerator, List<Choice> moreNumerators,
        List<Map.Entry<String, String>> measurements, List<String> showfields, boolean includeNonPositiveResults) {

    private static final int MORE_NUMERATORS = 11;
    private static final String MEASUREMENT = "report_measurement";
    private static final String NO_MEASUREMENT = "-1";

    /**
     * An entry of ClinicalReports.xml, and what was entered for it.
     *
     * @param field the name of its list on the page
     * @param values the texts under each name that the entry asks for
     */
    record Choice(String field, String id, Map<String, List<String>> values) {

        /** "Select Below" sends an empty value. */
        boolean isMade() {
            return id != null && !id.isEmpty();
        }
    }

    /**
     * The entries are chosen in {@code denominator}, {@code numerator} and {@code numerator0} to {@code numerator10}. What
     * an entry asks for stands in {@code <field>_<name>}, such as {@code numerator0_startDate}; the names are known only
     * from the entry. A measurement is {@code report_measurement<number>}.
     */
    static ClinicalReportForm read(HttpServletRequest request) {
        List<Map.Entry<String, String>> measurements = new ArrayList<>();
        request.getParameterMap().forEach((field, types) -> {
            if (field.startsWith(MEASUREMENT) && !NO_MEASUREMENT.equals(types[0])) {
                measurements.add(new AbstractMap.SimpleEntry<>(field, types[0]));
            }
        });
        String[] columns = request.getParameterValues("showfields");
        return new ClinicalReportForm(choice(request, "denominator"), choice(request, "numerator"),
                IntStream.range(0, MORE_NUMERATORS).mapToObj(i -> choice(request, "numerator" + i)).toList(), measurements,
                columns == null ? List.of() : List.of(columns),
                "on".equals(request.getParameter("includeNonPositiveResults")));
    }

    boolean namesAReport() {
        return Stream.concat(Stream.of(denominator, numerator), moreNumerators.stream()).anyMatch(Choice::isMade);
    }

    private static Choice choice(HttpServletRequest request, String field) {
        String start = field + '_';
        Map<String, List<String>> values = new HashMap<>();
        request.getParameterMap().forEach((name, texts) -> {
            if (name.startsWith(start)) {
                values.put(name.substring(start.length()), List.of(texts));
            }
        });
        return new Choice(field, request.getParameter(field), values);
    }
}
