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
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Storage mapping. For the generic backend everything except {@code backend} and {@code source} is empty.
 *
 * @param source granted source key, null for a generic form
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

    /** @param page null when the record does not keep the page of its last save */
    public record RecordColumns(String id, String patient, String author, boolean authorPerRevision, Moment created, Moment edited,
                                String readOnlyColumn, Set<String> editableValues, SavedPage page) { }

    /**
     * Column with the page on which the record was saved last. Every revision writes the code of its page, or copies the stored
     * one when its page has none. A record opens on the page of its code; another text in the column names no page.
     *
     * @param codes code by page id; no code occurs twice
     * @param item  question that reads the stored code and cannot be edited, null when none does
     */
    public record SavedPage(String column, Map<String, String> codes, String item) {
        public SavedPage(String column, Map<String, String> codes) {
            this(column, codes, null);
        }
    }

    public record Moment(String column, String codec, boolean perRevision, boolean oncePerSecond, String item) { }

    /**
     * Place of answers that have no column of their own in the record.
     *
     * @param column column of the record that holds a {@link Kind#LIST}, otherwise null
     * @param at property that holds the list when the stored text is an object, or null
     * @param beside other properties of that object by the question that reads them
     */
    public record Child(String name, Kind kind, String owner, String patient, Map<String, String> match, List<String> key, String value,
                        String id, String order, String group, String author, String edited, int maxCharacters, int maxBytes,
                        String longer, boolean optional, String column, String at, Map<String, String> beside) {
        /** Child without questions beside its list. */
        public Child(String name, Kind kind, String owner, String patient, Map<String, String> match, List<String> key, String value,
                     String id, String order, String group, String author, String edited, int maxCharacters, int maxBytes,
                     String longer, boolean optional, String column, String at) {
            this(name, kind, owner, patient, match, key, value, id, order, group, author, edited, maxCharacters, maxBytes, longer, optional, column, at, Map.of());
        }

        /** Child relation of the record. */
        public Child(String name, Kind kind, String owner, String patient, Map<String, String> match, List<String> key, String value,
                     String id, String order, String group, String author, String edited, int maxCharacters, int maxBytes,
                     String longer, boolean optional) {
            this(name, kind, owner, patient, match, key, value, id, order, group, author, edited, maxCharacters, maxBytes, longer, optional, null, null);
        }

        /** Shape of a child relation, except that a list has none: it is JSON text in a column of the record, and only read. */
        public enum Kind { FLAGS, CELLS, ROWS, LIST }
    }

    /**
     * Exactly one of {@code column} and {@code child} is set. {@code sources} empty means every shape has it.
     *
     * @param readAsYes further stored texts that are read as chosen; what is written is always {@code yes}
     * @param oneDigit a stored day or month of a date text may have one digit, as in 1/6/2026; what is written always has two
     */
    public record Field(String linkId, String column, String child, List<String> key, Codec codec, String yes, String no,
                        String cleared, String unset, String format, boolean ignoreCase, Set<String> sources, boolean immutable, Set<String> readAsYes, boolean oneDigit) {
        /** Field that reads each answer from one spelling. */
        public Field(String linkId, String column, String child, List<String> key, Codec codec, String yes, String no,
                     String cleared, String unset, String format, boolean ignoreCase, Set<String> sources, boolean immutable) {
            this(linkId, column, child, key, codec, yes, no, cleared, unset, format, ignoreCase, sources, immutable, Set.of(), false);
        }
    }

    /** Conversion between a column and an answer. */
    public enum Codec { TEXT, FLAG, INTEGER, DECIMAL, DATE, TIMESTAMP, TIME, DATE_TEXT, CODE, FLAG_TEXT, OPAQUE }

    /**
     * Column that a save sets by itself. It is a copy for lists and reports, and no answer is read from it.
     *
     * @param longest greatest number of characters of a text that the package can shorten, otherwise 0. The column of a site has to hold as many
     * @param isWhole whether a number of somebody or a code is in the text, so that nothing of it may be left out. When the
     *                column of the site cannot hold it, the save leaves the column empty and says so
     */
    public record FixedColumn(String column, boolean perRevision, Expression value, Codec codec, int longest, boolean isWhole) { }

    /**
     * Column without a question, also one that a save sets by itself. A recorded value that differs from {@code defaultValue} is
     * always shown to the clinician.
     *
     * @param group list in which it is shown
     * @param defaultValue text that means that nothing was recorded, or null. It is written into a new record, but not into a
     *                     column that the save sets by itself: there it is the constant of the package, or only decides what is shown
     */
    public record Retained(String column, Message label, KeptGroup group, Set<String> sources, String defaultValue) { }
}
