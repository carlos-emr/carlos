/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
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
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Storage mapping. For the generic backend everything except {@code backend} and {@code source} is empty.
 *
 * @param source granted source key; for a generic form the source it continues, or null
 */
public record Storage(Backend backend, String source, RecordColumns record, Map<String, Child> children,
                      Map<String, Field> fields, Map<String, FixedColumn> columns, List<Retained> retained, boolean xmlArchive) {

    /** Where revisions are written. */
    public enum Backend {
        /** Engine tables. */
        GENERIC,
        /** New rows in the granted relations. */
        MAPPED,
        /** Reads the granted, frozen relations and writes to the engine tables. */
        CONTINUED
    }

    public record RecordColumns(String id, String patient, String author, boolean authorPerRevision, Moment created, Moment edited,
                                String readOnlyColumn, Set<String> editableValues) { }

    public record Moment(String column, String codec, boolean perRevision, boolean oncePerSecond, String item) { }

    public record Child(String name, Kind kind, String owner, String patient, Map<String, String> match, List<String> key, String value,
                        String id, String order, String group, String author, String edited, int maxCharacters, int maxBytes,
                        String longer, boolean optional) {
        /** Shape of a child relation. */
        public enum Kind { FLAGS, CELLS, ROWS }
    }

    /** Exactly one of {@code column} and {@code child} is set. {@code sources} empty means every shape has it. */
    public record Field(String linkId, String column, String child, List<String> key, Codec codec, String yes, String no,
                        String cleared, String unset, String format, boolean ignoreCase, Set<String> sources, boolean immutable) { }

    /** Conversion between a column and an answer. */
    public enum Codec { TEXT, FLAG, INTEGER, DECIMAL, DATE, TIMESTAMP, TIME, DATE_TEXT, CODE, FLAG_TEXT, OPAQUE }

    public record FixedColumn(String column, boolean perRevision, Expression value, Codec codec) { }

    /**
     * Column without a question. A recorded value that differs from {@code defaultValue} is always shown to the clinician.
     *
     * @param group list in which it is shown
     * @param defaultValue text that means that nothing was recorded, or null
     */
    public record Retained(String column, Message label, KeptGroup group, Set<String> sources, String defaultValue) { }
}
