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
package io.github.carlos_emr.carlos.form.engine.plan;

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Values;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the chart offers and which original addresses and identities lead to this form.
 *
 * @param right security object that opens the form, one of {@link #RIGHTS}: read to see a record, write to save one
 */
public record Registration(Map<String, String> names, List<Entry> entries, Set<String> aliasNames, Set<String> aliasClasses,
                           List<PathAlias> aliasPaths, Map<String, Parameter> parameters,
                           Access access, boolean longitudinal, List<Presentation> presentations, Set<String> historySources,
                           String badgeOperation, String attachableReport, String right, ChartExport chartExport) {
    /** An explicit chart print. A null selection uses the report's default. */
    public record ChartExport(String report, String selection) { }

    public Registration(Map<String, String> names, List<Entry> entries, Set<String> aliasNames, Set<String> aliasClasses, List<PathAlias> aliasPaths,
                        Map<String, Parameter> parameters, Access access, boolean longitudinal, List<Presentation> presentations, Set<String> historySources,
                        String badgeOperation, String attachableReport, String right) {
        this(names, entries, aliasNames, aliasClasses, aliasPaths, parameters, access, longitudinal, presentations, historySources, badgeOperation, attachableReport, right, null);
    }

    /** Usual right of a form, also of a record without an installed package. */
    public static final String FORM = "_form";
    /** A package cannot ask for another one. */
    public static final Set<String> RIGHTS = Set.of(FORM, "_billing");

    public Registration {
        if (!RIGHTS.contains(right)) throw new IllegalArgumentException("Unknown right of a form");
    }

    /** Form with the usual right. */
    public Registration(Map<String, String> names, List<Entry> entries, Set<String> aliasNames, Set<String> aliasClasses, List<PathAlias> aliasPaths,
                        Map<String, Parameter> parameters, Access access, boolean longitudinal, List<Presentation> presentations, Set<String> historySources,
                        String badgeOperation, String attachableReport) {
        this(names, entries, aliasNames, aliasClasses, aliasPaths, parameters, access, longitudinal, presentations, historySources, badgeOperation, attachableReport, FORM);
    }

    /** Something a clinician can start. {@code provinces} empty means everywhere. */
    public record Entry(String id, String label, Set<String> provinces, Menu menu, Map<String, Menu> menuByProvince,
                        String page, Map<String, String> parameters) { }

    public record Menu(boolean offerNew, int order) { }

    /** Exact original address. {@code patient} and {@code record} name its request parameters. */
    public record PathAlias(String path, Map<String, String> query, String entry, String page, String patient, String record, String view) { }

    /**
     * @param maxLength 0 means the longest that an address can carry
     * @param values the only values it can have, empty for any
     */
    public record Parameter(String type, int maxLength, Set<String> values) {
        private static final Pattern WHOLE = Pattern.compile("-?[0-9]{1,18}");
        private static final int LONGEST = 4000;

        /** The one rule for a value in the package and in an address. */
        public boolean accepts(String text) {
            if (text.codePointCount(0, text.length()) > (maxLength > 0 ? maxLength : LONGEST)) return false;
            if (!values.isEmpty() && !values.contains(text)) return false;
            return switch (type) {
                case "integer" -> WHOLE.matcher(text).matches();
                case "boolean" -> Set.of("true", "false", "1", "0").contains(text);
                case "date" -> Values.date(text, "year-first") != null;
                default -> text.chars().noneMatch(Character::isISOControl);
            };
        }
    }

    /** Restrictions on top of the right of the form and of {@code _demographic}. */
    public record Access(List<Privilege> require, Set<String> denyWhenExcluded, boolean authorOnly) { }

    public record Privilege(String object, boolean read, boolean write) { }

    /** Alternate questionnaire for records that began at one of the listed origins: {@code carlos}, {@code oscar19} or {@code unknown}. */
    public record Presentation(String alternate, Set<String> origins, Expression when) { }
}
