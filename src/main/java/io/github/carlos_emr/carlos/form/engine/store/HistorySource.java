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
package io.github.carlos_emr.carlos.form.engine.store;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Trusted description of where historical records of a form are. It comes from {@code native_form_source}, never from a package.
 *
 * @param relations relations by role; {@code record} always exists
 * @param access privileges and restrictions that apply even when no package is installed
 * @param firstNewId first identifier of the continuation of a frozen source, 0 otherwise
 */
public record HistorySource(String key, String label, Set<String> names, String origin, Map<String, Relation> relations, boolean countsRevisions,
                            Access access, Listing listing, Write write, int firstNewId) {

    public record Relation(String table, String id, String patient, String owner, String created, String edited, String author,
                           Map<String, String> match) { }

    public record Access(List<String> require, Set<String> denyWhenExcluded, boolean authorOnly, String right) {
        public Access(List<String> require, Set<String> denyWhenExcluded, boolean authorOnly) {
            this(require, denyWhenExcluded, authorOnly, null);
        }
    }

    /** Where the chart shows it. */
    public enum Listing { LISTED, DIRECT, SUPPRESSED }

    /** Whether the engine may add rows. */
    public enum Write { NONE, APPEND, FROZEN }
}
