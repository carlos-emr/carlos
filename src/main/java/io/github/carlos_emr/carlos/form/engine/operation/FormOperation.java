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
package io.github.carlos_emr.carlos.form.engine.operation;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A reusable clinical operation. Spring collects all implementations; the id with its version is what packages name.
 * An implementation must not know any form.
 */
public interface FormOperation {
    /** For example {@code measurement.latest@1}. */
    String id();

    Kind kind();

    /**
     * Inputs by name. A name ending in {@code .*} accepts any suffix. The host passes every value, also a fixed one, in the
     * Java type of its {@link ValueType}.
     */
    Map<String, Port> input();

    /** Output fields of a row, or of the single result. A name ending in {@code .*} accepts any suffix. */
    Map<String, ValueType> output();

    /**
     * Names of {@link #output()} whose value is, or can be, the number of a person, a practice, a claim or a telephone, or a code of a
     * list. A part of it is the number of somebody else or another code, so a package cannot shorten it.
     */
    Set<String> numbers();

    /** Whether the result is a list of rows. */
    boolean rows();

    /**
     * Called when a package is installed, with the inputs that it writes as plain JSON.
     *
     * @throws IllegalArgumentException when they do not fit together, with the reason
     */
    default void checkFixed(Map<String, Object> fixed) { }

    /**
     * Output fields that say too little alone, each with the field that a package has to read as well when it reads the first
     * one, for example a measured value of which the package does not know the unit.
     *
     * @param fixed the inputs that the package writes as plain JSON
     */
    default Map<String, String> explained(Map<String, Object> fixed) {
        return Map.of();
    }

    /**
     * Output fields that a row can lack for a reason, each with the field that gives the reason, for example a measured value in
     * another unit than the question. A package that reads the first one also has to read the second, and so has each of its
     * commands: it would otherwise empty an answer without a word.
     *
     * @param fixed the inputs that the package writes as plain JSON
     */
    default Map<String, String> reasons(Map<String, Object> fixed) {
        return Map.of();
    }

    /** Whether a write refers to the saved revision itself. It can then not be carried out before that revision is written. */
    default boolean needsRecord() {
        return false;
    }

    /** Reads and lookups whose earlier results can be out of date after this write has run in the same chart. */
    default Set<String> changes() {
        return Set.of();
    }

    /**
     * What the clinician has to know about the entry of an earlier save of the same record, after the answers behind it were
     * changed or removed. It is asked in the transaction of the save that changes them, after its writes. An operation that says
     * something here must accept that the same entry is made again.
     *
     * @param before input for the earlier answers
     * @param now input of this save, null when it makes no entry in the place of the earlier one
     * @return null when nothing has to be said, for example because the chart does not have such an entry
     */
    default OperationResult.Remark leftBehind(OperationContext context, Map<String, Object> before, Map<String, Object> now) {
        return null;
    }

    /** Checked on every call in addition to {@code _form} and {@code _demographic}. */
    List<Privilege> privileges();

    /** What a call from a form with this right needs. A lookup that only serves the open form asks for the right of that form. */
    default List<Privilege> privileges(String right) {
        return privileges();
    }

    /** What a call from a form with this right and fixed inputs needs. */
    default List<Privilege> privileges(String right, Map<String, Object> fixed) {
        return privileges(right);
    }

    /** Whether an input port accepts a missing value even when named by the package. */
    default boolean isDetail(String name) {
        return false;
    }

    /**
     * An input that the package gives but that has no value, such as an unanswered question, is an entry with the value null.
     * It is never the same as an input that the package does not give: a filter without a value must not read everything, and
     * a write must not turn a missing answer into a statement.
     *
     * <p>A read or lookup answers {@code DENIED} or {@code FAILED} without rows. A write throws, so that the save it belongs to
     * is rolled back: {@link SecurityException} without the privilege, {@link OperationFailure} when it is refused.
     *
     * @throws OperationFailure with a message for the clinician that contains no patient data
     */
    OperationResult execute(OperationContext context, Map<String, Object> input) throws OperationFailure;

    /** Entry for an exact name, or for the longest declared {@code prefix.*} that it starts with, or null. */
    static <T> T named(Map<String, T> declared, String name) {
        return declared.get(declared(declared.keySet(), name));
    }

    /** Whether an output field is one of {@link #numbers()}. */
    default boolean isNumber(String field) {
        return numbers().contains(declared(output().keySet(), field));
    }

    private static String declared(Set<String> names, String name) {
        var declared = name;
        for (int dot = name.lastIndexOf('.'); !names.contains(declared) && dot > 0; dot = name.lastIndexOf('.', dot - 1)) declared = name.substring(0, dot) + ".*";
        return declared;
    }

    /** Effect class. */
    enum Kind { READ, LOOKUP, WRITE }

    /** {@code fixed}: written in the package as plain JSON, not as an expression. */
    record Port(ValueType type, boolean required, boolean fixed) { }

    record Privilege(String object, String right) { }
}
