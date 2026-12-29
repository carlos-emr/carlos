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
public record ExportFormat(String title, String element, String namespace, boolean latestOnly, List<Field> fields) {
    /**
     * One XML element with exactly one source, an answer, a patient fact or a nonempty tick list.
     *
     * @param name String output element name
     * @param answer String question identifier, null for other sources
     * @param patient String patient fact name, null for other sources
     * @param whole boolean requesting half-up rounding of a numeric answer
     * @param date boolean requesting an ISO date, mutually exclusive with whole
     * @param ticks List of Tick rules in first-match priority order, empty for other sources
     * @param codes Map of String patient fact substitutions, empty when unused
     * @param ifUnticked String fallback code or null to omit the element
     */
    public record Field(String name, String answer, String patient, boolean whole, boolean date, List<Tick> ticks, java.util.Map<String, String> codes, String ifUnticked) { }
    /**
     * One candidate in a first-ticked mapping. The first affirmative answer wins.
     *
     * @param answer String required boolean question identifier
     * @param code String required output code
     */
    public record Tick(String answer, String code) { }
}
