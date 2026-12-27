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
package io.github.carlos_emr.carlos.form.engine.report;

import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Alternative;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Need;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.OfRows;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Selected;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Some;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Some.Taken;
import io.github.carlos_emr.carlos.form.engine.report.PrintedAnswers.Row;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What is recorded behind a coordinate that has no value, such as the word "unknown" for a weight. The screen decides the same
 * in js/native-form/plot.js.
 *
 * @param row the occurrence of a repeating group that the point belongs to, null when it belongs to none
 * @param only the occurrences of a repeating group that count where all of them are read, null without a selection
 */
record RecordedValue(ReportValues values, PrintedAnswers printed, ReportContext scope, Row row, Rows only) {
    /** Reads nothing, so that it has no text. */
    private static final Reference UNDECIDED = new Reference(Kind.VARIABLE, "", null);
    /** Without a recorded text of their own. The texts in the rows of a group have references of theirs. */
    private static final Set<Kind> NO_RECORD = Set.of(Kind.FACT, Kind.PARAMETER, Kind.RECORD, Kind.SUBMISSION, Kind.GROUP);

    /** Selected occurrences of a repeating group. */
    private record Rows(String group, List<Row> rows) {
        boolean has(Row row) {
            return row == null || !row.group().equals(group) || rows.contains(row);
        }
    }

    /** A reference, and where it is read. */
    private record Read(RecordedValue place, Reference reference) { }

    /** What stands behind a value. An operator that needs something missing gives none; nobody recorded a literal or a fact, but its value is given. */
    private enum Behind { MISSING, GIVEN, RECORDED }

    RecordedValue(ReportValues values, PrintedAnswers printed, ReportContext scope, Row row) {
        this(values, printed, scope, row, null);
    }

    /**
     * Whether what a value needs is recorded, though it may give no value. The answers of this form decide when there are any;
     * otherwise what comes from the chart or from another form does. A derived value counts when it could be calculated, or when what it
     * needs is recorded.
     */
    boolean isKnown(Expression expression) {
        return behind(expression.needs()) == Behind.RECORDED;
    }

    private Behind behind(List<Need> needs) {
        var answers = needs.stream().filter(this::readsAnswer).toList();
        var states = (answers.isEmpty() ? needs.stream().filter(RecordedValue::counts).toList() : answers).stream().map(this::behind).toList();
        return states.contains(Behind.MISSING) ? Behind.MISSING : states.contains(Behind.RECORDED) ? Behind.RECORDED : Behind.GIVEN;
    }

    private Behind behind(Need need) {
        return switch (need) {
            case Some some -> candidates(some).stream().map(this::behind).max(Comparator.naturalOrder()).orElse(Behind.MISSING);
            case OfRows rows when rows.selection() == null -> behind(rows.needs());
            case OfRows rows -> Collections.max(List.of(in(rows, Selected::isChosen).behind(rows.needs()), in(rows, Selected::isOpen).behind(rows.needs())));
            case Reference read -> isRecorded(read) ? Behind.RECORDED : Behind.MISSING;
        };
    }

    /** The same place, where only these rows of the group are read. */
    private RecordedValue in(OfRows rows, Predicate<Selected> wanted) {
        var selected = rows.selection().apply(scope).stream().filter(wanted).map(Selected::row).toList();
        return new RecordedValue(values, printed, scope, row, new Rows(rows.group(), printed.rows(rows.group(), scope.rows(rows.group()), selected)));
    }

    /** The value of an alternative can be there although nothing is recorded. */
    private Behind behind(Alternative alternative) {
        Behind state = behind(alternative.needs());
        if (state == Behind.RECORDED || alternative.value() == null) return state;
        return hasValue(alternative) ? Behind.GIVEN : Behind.MISSING;
    }

    private boolean isRecorded(Reference read) {
        if (isAnswer(read)) return !answers(read).isEmpty();
        if (read.kind() != Kind.DERIVED) return !field(read).isEmpty();
        return scope.derived(read.name()) != null || new RecordedValue(values, printed, values.context(), null).isKnown(values.plan().behaviour().derived().get(read.name()));
    }

    private boolean hasValue(Alternative alternative) {
        return alternative.value() != null && !ReportValues.trimmed(values.text(alternative.value().apply(scope))).isEmpty();
    }

    /** Alternatives that can be behind the value: of the results of a condition or a key only the chosen one, or none without a result. */
    private List<Alternative> candidates(Some some) {
        return !isChoice(some) || isUndecided(some) ? some.alternatives() : chosen(some).stream().toList();
    }

    private static boolean isChoice(Some some) {
        return some.taken() == Taken.CHOSEN || some.taken() == Taken.KEYED;
    }

    private Optional<Alternative> chosen(Some some) {
        int position = some.choice() == null ? -1 : some.choice().apply(scope).position();
        var result = position < 0 ? Optional.<Alternative>empty() : Optional.of(some.alternatives().get(position));
        return some.taken() == Taken.KEYED ? result.filter(this::reads).or(() -> Optional.of(some.alternatives().getLast())) : result;
    }

    /**
     * Whether nobody can tell which result was chosen: the condition cannot be decided or the key has no value, and what the expression
     * takes then has no value either. A key that is recorded, though it gives no value, is what stands behind it.
     */
    private boolean isUndecided(Some some) {
        boolean isKeyed = some.taken() == Taken.KEYED;
        if (some.choice() == null) return !isKeyed || some.alternatives().stream().limit(some.alternatives().size() - 1L).anyMatch(this::reads);
        if (some.choice().apply(scope).isCertain()) return false;
        return chosen(some).filter(each -> hasValue(each) || isKeyed && each == some.alternatives().getLast() && behind(each) == Behind.RECORDED).isEmpty();
    }

    /** Whether something recorded can be behind it, which no literal and no fact is. */
    private boolean reads(Alternative alternative) {
        return alternative.needs().stream().anyMatch(need -> readsAnswer(need) || counts(need));
    }

    /** The recorded text, or an empty one where nobody can tell which text is the value: that of more than answers or one field. */
    String text(Expression expression) {
        var reads = taken(expression.needs()).distinct().toList();
        if (reads.stream().allMatch(read -> isAnswer(read.reference))) return reads.stream().flatMap(read -> read.place.answers(read.reference).stream()).collect(Collectors.joining(", "));
        return reads.size() == 1 ? field(reads.getFirst().reference) : "";
    }

    /** The references behind a value: of alternatives those that are recorded and that it is made of. */
    private Stream<Read> taken(List<Need> needs) {
        return needs.stream().flatMap(need -> switch (need) {
            case Some some -> taken(some);
            case OfRows rows when rows.selection() == null || in(rows, Selected::isOpen).behind(rows.needs()) == Behind.RECORDED -> Stream.of(new Read(this, UNDECIDED));
            case OfRows rows -> in(rows, Selected::isChosen).taken(rows.needs());
            case Reference read -> NO_RECORD.contains(read.kind()) ? Stream.empty() : Stream.of(new Read(this, read));
        });
    }

    private Stream<Read> taken(Some some) {
        if (isChoice(some) && isUndecided(some)) return Stream.of(new Read(this, UNDECIDED));
        List<Alternative> known = candidates(some).stream().filter(each -> behind(each) == Behind.RECORDED).toList();
        if (some.taken() == Taken.FIRST) {
            // A literal or a fact that has the value stands in front of what is recorded after it.
            var first = some.alternatives().stream().filter(this::hasValue).findFirst().or(() -> known.stream().findFirst());
            return first.filter(each -> behind(each) == Behind.RECORDED).stream().flatMap(each -> taken(each.needs()));
        }
        return known.stream().flatMap(each -> taken(each.needs()));
    }

    private boolean readsAnswer(Need need) {
        return switch (need) {
            case Some some -> some.alternatives().stream().flatMap(each -> each.needs().stream()).anyMatch(this::readsAnswer);
            case OfRows rows -> rows.needs().stream().anyMatch(this::readsAnswer);
            case Reference read -> isAnswer(read);
        };
    }

    /** Facts of the patient and what else every form has say nothing about whether this value is recorded. */
    private static boolean counts(Need need) {
        return switch (need) {
            case Some some -> some.alternatives().stream().flatMap(each -> each.needs().stream()).anyMatch(RecordedValue::counts);
            case OfRows rows -> rows.needs().stream().anyMatch(RecordedValue::counts);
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
                .filter(place -> (only == null || only.has(place.row())) && place.answer().isRecorded()).map(place -> values.stored(Objects.requireNonNull(place.answer().text()))).toList();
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
