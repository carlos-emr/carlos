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

import java.util.List;

/** Checked flat XML. The package cannot supply an expression, executable template or file path. */
public record ExportFormat(String title, String element, String namespace, boolean latestOnly,
                           boolean allFieldsRequired, List<Field> fields) {
    /** Identical document and record rules. Apply the stricter required-element policy when delivering the ZIP. */
    public boolean sameMapping(ExportFormat other) {
        return other != null && latestOnly == other.latestOnly && title.equals(other.title)
                && element.equals(other.element) && java.util.Objects.equals(namespace, other.namespace)
                && fields.equals(other.fields);
    }

    /**
     * A single source, optionally split into adjacent XML elements.
     *
     * @param name first destination element
     * @param answer scalar question identifier or null
     * @param patient patient fact identifier or null
     * @param number whole-number conversion or null
     * @param dateFormat ISO date format or null
     * @param ticks checked boolean alternatives in priority order
     * @param codes exact patient fact translations
     * @param ifUnticked code when no alternative is marked, or null
     * @param unassessed receiving code for a question this edition lacks, or null
     * @param textLines ordered source questions for a required string
     * @param integerList numbered slots or null
     * @param omitCode choice code reserved for an unset answer, or null
     * @param scale conversion applied before rounding, or null
     */
    public record Field(String name, String answer, String patient, String number, String dateFormat,
                        List<Tick> ticks, java.util.Map<String, String> codes, String ifUnticked,
                        String unassessed, List<String> textLines, IntegerList integerList,
                        String omitCode, Scale scale) {
        public boolean date() { return dateFormat != null; }
        public boolean whole() { return number != null; }
    }

    /** The original field name followed by each additional destination in document order. */
    public record IntegerList(List<String> names, int minimum, int maximum) { }

    /** Multiply positive, plain decimal input strictly below the declared limit before rounding. */
    public record Scale(int factor, int below) { }

    /**
     * One candidate in a first-ticked mapping. The first affirmative answer wins.
     *
     * @param answer String required boolean question identifier
     * @param code String required output code
     */
    public record Tick(String answer, String code) { }
}
