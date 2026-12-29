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
package io.github.carlos_emr.carlos.form.engine.operation;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Rows of an operation. An operation with a single result has exactly one row.
 *
 * @param message what the clinician reads, in the language of the form. An operation leaves it null, because it does not know
 *                that language: the lifecycle makes it of the remarks
 * @param remarks what the rows of a read do not say about the chart, or what a write did otherwise than the form says
 * @param incomplete what a chart that is drawn from the rows says instead, when the user may not see all entries. Otherwise null
 */
public record OperationResult(State state, List<Map<String, Object>> rows, String message, List<Remark> remarks, Remark incomplete) {
    public OperationResult {
        rows = List.copyOf(rows);
        remarks = List.copyOf(remarks);
    }

    public OperationResult(State state, List<Map<String, Object>> rows, String message) {
        this(state, rows, message, List.of(), null);
    }

    public OperationResult(State state, List<Map<String, Object>> rows, String message, Remark incomplete) {
        this(state, rows, message, List.of(), incomplete);
    }

    /**
     * Sentence {@code form.engine.operation.<key>}, which the lifecycle words in the language of the form.
     *
     * <p>One whose key begins with {@code entry.} is about the entry in the chart that is read or made. Only the form has a name
     * for that, so {0} is the name, and the arguments follow it.
     *
     * @param arguments texts. One can also be a remark, when it has words of its own, or a list of both
     */
    public record Remark(String key, List<?> arguments) {
        /** A sentence is refused here: whoever reads the form may use another language. */
        private static final Pattern KEY = Pattern.compile("[a-z][A-Za-z]*(\\.[a-z][A-Za-z]*)?");
        private static final String ENTRY = "entry.";

        public Remark {
            if (!KEY.matcher(key).matches()) throw new IllegalArgumentException("Not the key of a sentence");
            arguments = arguments.stream().map(Remark::argument).toList();
        }

        public static Remark of(String key, Object... arguments) {
            return new Remark(key, Stream.of(arguments).map(Remark::argument).toList());
        }

        /** A text of the chart or a word of a list, in the quotation marks of the language. */
        static Remark quoted(Object text) {
            return Remark.of("quoted", text);
        }

        private static Object argument(Object given) {
            return switch (given) {
                case Remark words -> words;
                case List<?> several -> several.stream().map(Remark::argument).toList();
                case null, default -> String.valueOf(given);
            };
        }

        public boolean isAboutEntry() {
            return key.startsWith(ENTRY);
        }

        @Override
        public String toString() {
            return "Remark[" + key + "]";
        }
    }

    /** Whether the rows can be relied on. */
    public enum State { OK, DENIED, FAILED }

    public static OperationResult ok(List<Map<String, Object>> rows) {
        return ok(rows, List.of());
    }

    public static OperationResult ok(List<Map<String, Object>> rows, List<Remark> remarks) {
        return new OperationResult(State.OK, rows, null, remarks, null);
    }

    @Override
    public String toString() {
        return "OperationResult[" + state + ", " + rows.size() + " rows]";
    }
}
