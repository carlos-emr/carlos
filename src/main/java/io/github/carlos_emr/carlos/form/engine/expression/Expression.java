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
package io.github.carlos_emr.carlos.form.engine.expression;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** A checked expression. Immutable and safe for concurrent use. */
public interface Expression {
    ValueType type();

    /** Every reference in this expression in the order in which it reads them, for dependency order and for deciding what the browser needs. */
    Set<Reference> references();

    /** Where the rows of an expression of type {@link ValueType#ROWS} come from: a repeating group, an operation or a variable. What a condition reads follows after it and gives no rows. */
    default Reference source() {
        return references().stream().filter(reference -> Reference.Kind.OF_ROWS.contains(reference.kind())).findFirst().orElseThrow(() -> new IllegalStateException("Rows without a source"));
    }

    /**
     * What has to be recorded for a value: a reference for each that an operator reads, {@link Some} where the operator leaves missing
     * values out or chooses one, as {@code if}, {@code cases}, {@code map} and {@code bands} do, and {@link OfRows} for what is read in
     * selected rows. What a condition reads is not among them, also that of {@code where} and {@code countRows}, and neither are the
     * fields of rows of an operation that the expression goes through itself.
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
    sealed interface Need permits Reference, Some, OfRows { }

    /**
     * Arguments of which one is enough.
     *
     * @param taken what the value is made of when more than one is there
     * @param choice which one a condition or a key chooses in a context. Null when none does, and inside of a loop, where it is another one for every row
     */
    record Some(List<Alternative> alternatives, Taken taken, Function<EvaluationContext, Choice> choice) implements Need {
        /**
         * The first one that is there, all that are there, or the one that a condition chooses. {@code KEYED} is the one that a key finds
         * in a table: the key is the last alternative, and stands behind the value itself when it finds none, or one that reads nothing.
         */
        public enum Taken { FIRST, ALL, CHOSEN, KEYED }
    }

    /**
     * What is read in the rows of a repeating group that a condition selects.
     *
     * @param selection the rows that are selected, or can be, in the order of the group. Null inside of a loop
     */
    record OfRows(String group, List<Need> needs, Function<EvaluationContext, List<Selected>> selection) implements Need { }

    /** @param isOpen whether the condition cannot be decided for this row, so that nobody knows whether it belongs to the selection */
    record Selected(Map<String, Object> row, boolean isChosen, boolean isOpen) { }

    /**
     * One of these arguments.
     *
     * @param value its value in a context, which can be there although nothing is recorded, as that of a literal. Null inside of a loop
     */
    record Alternative(List<Need> needs, Function<EvaluationContext, Object> value) { }

    /**
     * The result that {@code if}, {@code cases}, {@code map} or {@code bands} takes.
     *
     * @param position of the result, -1 for none
     * @param isCertain whether the key has a value, or every condition that was asked can be decided. One that has no value, or that compares something missing,
     *     counts as not true, though nobody knows it
     */
    record Choice(int position, boolean isCertain) { }

    /** Kind and name of a reference; {@code field} is null unless an output field is read. */
    record Reference(Kind kind, String name, String field) implements Need {
        /**
         * What a reference reads. {@code ITEM} is an answer of the form or of the same row, {@code COLUMN} a question
         * of a repeating group over all its rows, {@code GROUP} the rows themselves, {@code WRITTEN} the text of an answer,
         * which depends on the answer as {@code ITEM} does but can change while the value stays missing.
         */
        public enum Kind {
            ITEM, WRITTEN, STORED, FACT, DERIVED, RESULT, PARAMETER, VARIABLE, RECORD, SUBMISSION, GROUP, COLUMN;

            private static final Set<Kind> OF_ROWS = Set.of(GROUP, RESULT, VARIABLE);
        }
    }
}
