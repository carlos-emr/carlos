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
package io.github.carlos_emr.carlos.form.engine.expression;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** A checked expression. Immutable and safe for concurrent use. */
public interface Expression {
    ValueType type();

    /** Every reference in this expression, for dependency order and for deciding what the browser needs. */
    Set<Reference> references();

    /**
     * What has to be recorded for a value: a reference for each that an operator reads, and {@link Some} where the operator leaves
     * missing values out or chooses one, as {@code if} and {@code cases} do. What their conditions read is not among them, and neither
     * are the fields of rows of an operation that the expression goes through itself.
     */
    List<Need> needs();

    /**
     * Whether the value is or contains the number of a person, a practice or a telephone or a code of a list, also through a row, a
     * derived value or an answer. A part of it is the number of somebody else or another code, so nobody may shorten this value: it is
     * there completely or not at all. A comparison with a number does not contain it.
     *
     * @see ExpressionScope#isNumber
     */
    boolean readsNumber();

    /**
     * Texts that are written in the expression and can be its value, by their JSON pointer in the file: the results of {@code if},
     * {@code cases}, {@code map} and {@code bands}, or the expression itself. Whoever takes only certain texts can refuse any other one
     * before a patient needs it.
     */
    default Map<String, String> literals() {
        return Map.of();
    }

    /**
     * Value for one context, {@code null} when missing.
     *
     * @throws IllegalStateException when the work limit of the request is exceeded
     */
    Object evaluate(EvaluationContext context);

    /** One thing that a value needs. */
    sealed interface Need permits Reference, Some { }

    /**
     * Arguments of which one is enough.
     *
     * @param taken what the value is made of when more than one is there
     */
    record Some(List<List<Need>> alternatives, Taken taken) implements Need {
        /** The first one that is there, all that are there, or the one that a condition chooses, so that nobody knows which it is without the condition. */
        public enum Taken { FIRST, ALL, CHOSEN }
    }

    /** Kind and name of a reference; {@code field} is null unless an output field is read. */
    record Reference(Kind kind, String name, String field) implements Need {
        /**
         * What a reference reads. {@code ITEM} is an answer of the form or of the same row, {@code COLUMN} a question
         * of a repeating group over all its rows, {@code GROUP} the rows themselves, {@code WRITTEN} the text of an answer,
         * which depends on the answer as {@code ITEM} does but can change while the value stays missing.
         */
        public enum Kind { ITEM, WRITTEN, STORED, FACT, DERIVED, RESULT, PARAMETER, VARIABLE, RECORD, SUBMISSION, GROUP, COLUMN }
    }
}
