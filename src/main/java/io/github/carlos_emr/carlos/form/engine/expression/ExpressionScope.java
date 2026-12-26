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

/**
 * Names and types that an expression of a package can refer to. Every method returns {@code null} for an unknown name;
 * the compiler turns that into an error with the position of the reference.
 */
public interface ExpressionScope {
    /** Type of a question. A question of a repeating group is only known inside {@link #inside(String)}. */
    ValueType item(String linkId);

    /** Type of one question over all rows of its repeating group, always a list. */
    ValueType column(String linkId);

    /** Type of the text of an answer, which is only known for a question outside repeating groups. */
    default ValueType written(String linkId) {
        return item(linkId) == null || column(linkId) != null ? null : ValueType.TEXT;
    }

    ValueType fact(String name);

    ValueType derived(String name);

    /** Type of an output field, or of the whole result when {@code field} is null. */
    ValueType result(String operation, String field);

    ValueType parameter(String name);

    /** Type of a command argument or step result, or of one of its fields. */
    ValueType variable(String name, String field);

    /**
     * Whether the value of a reference is a number of somebody or a code. The operation or the fact that gives the
     * value says so, not its name.
     */
    boolean isNumber(Expression.Reference reference);

    /** Scope for expressions that are evaluated once for each row of a repeating group. */
    ExpressionScope inside(String group);

    boolean isGroup(String linkId);

    /** Repeating group of a question, null for any other question. Only messages need it. */
    default String groupOf(String linkId) {
        return null;
    }

    /** Release of the package whose expressions these are, null when it is not known. */
    default String release() {
        return null;
    }
}
