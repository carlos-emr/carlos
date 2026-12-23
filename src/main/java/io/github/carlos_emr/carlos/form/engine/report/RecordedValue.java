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
package io.github.carlos_emr.carlos.form.engine.report;

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Need;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Some;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What is recorded behind a coordinate that has no value, such as the word "unknown" for a weight. The screen decides the same
 * in js/native-form/plot.js.
 *
 * @param row the occurrence of a repeating group that the point belongs to, null when it belongs to none
 */
record RecordedValue(ReportValues values, PrintedAnswers printed, ReportContext scope, Row row) {
    /** Reads nothing, so that it has no text. */
    private static final Reference UNDECIDED = new Reference(Kind.VARIABLE, "", null);

    /**
     * Whether what a value needs is recorded, though it may give no value. The answers of this form decide when there are any;
     * otherwise what comes from the chart or from another form does. A derived value counts when it could be calculated, or when what it
     * needs is recorded.
     */
    boolean isKnown(Expression expression) {
        return isKnown(expression.needs());
    }

    private boolean isKnown(List<Need> needs) {
        var answers = needs.stream().filter(this::readsAnswer).toList();
        var counted = answers.isEmpty() ? needs.stream().filter(RecordedValue::counts).toList() : answers;
        return !counted.isEmpty() && counted.stream().allMatch(need -> switch (need) {
            case Some some -> some.alternatives().stream().anyMatch(this::isKnown);
            case Reference read when isAnswer(read) -> !answers(read).isEmpty();
            case Reference read when read.kind() == Kind.DERIVED -> scope.derived(read.name()) != null
                    || new RecordedValue(values, printed, values.context(), null).isKnown(values.plan().behaviour().derived().get(read.name()));
            case Reference read -> !field(read).isEmpty();
        });
    }

    /** The recorded text, or an empty one where nobody can tell which text is the value: that of more than answers or one field. */
    String text(Expression expression) {
        var reads = taken(expression.needs()).distinct().toList();
        if (reads.stream().allMatch(this::isAnswer)) return reads.stream().flatMap(read -> answers(read).stream()).collect(Collectors.joining(", "));
        return reads.size() == 1 ? field(reads.getFirst()) : "";
    }

    /** The references behind a value: of alternatives those that are recorded. Where a condition chooses between recorded ones, none of them is named for another. */
    private Stream<Reference> taken(List<Need> needs) {
        return needs.stream().flatMap(need -> switch (need) {
            case Some some -> {
                var known = some.alternatives().stream().filter(this::isKnown).toList();
                yield switch (some.taken()) {
                    case FIRST -> known.stream().limit(1).flatMap(this::taken);
                    case ALL -> known.stream().flatMap(this::taken);
                    case CHOSEN -> known.size() > 1 ? Stream.of(UNDECIDED) : known.stream().flatMap(this::taken);
                };
            }
            case Reference read -> Stream.of(read);
        });
    }

    private boolean readsAnswer(Need need) {
        return switch (need) {
            case Some some -> some.alternatives().stream().flatMap(List::stream).anyMatch(this::readsAnswer);
            case Reference read -> isAnswer(read);
        };
    }

    /** Facts of the patient and what else every form has say nothing about whether this value is recorded. */
    private static boolean counts(Need need) {
        return switch (need) {
            case Some some -> some.alternatives().stream().flatMap(List::stream).anyMatch(RecordedValue::counts);
            case Reference read -> read.kind() == Kind.DERIVED || read.field() != null;
        };
    }

    private boolean isAnswer(Reference read) {
        return PrintedAnswers.ANSWERS.contains(read.kind()) || isOfRow(read);
    }

    /** Whether it reads an answer as a field of the row. The row of an operation is no {@link #row}. */
    private boolean isOfRow(Reference read) {
        return row != null && read.kind() == Kind.VARIABLE && read.field() != null && read.name().equals("row");
    }

    /** Recorded texts of an answer: that of the row, or those of every row for a question of a group that is read from outside. */
    private List<String> answers(Reference read) {
        return printed.places(values.plan().questions().get(isOfRow(read) ? read.field() : read.name()), row).stream()
                .filter(place -> place.answer().isRecorded()).map(place -> values.stored(Objects.requireNonNull(place.answer().text()))).toList();
    }

    /** Text of a field of an operation or of its row, empty without one. */
    private String field(Reference read) {
        Object value = switch (read.kind()) {
            case RESULT -> read.field() == null ? null : scope.result(read.name(), read.field());
            case VARIABLE -> scope.variable(read.name()) instanceof Map<?, ?> variable ? variable.get(read.field()) : null;
            default -> null;
        };
        return ReportValues.trimmed(values.text(value));
    }
}
