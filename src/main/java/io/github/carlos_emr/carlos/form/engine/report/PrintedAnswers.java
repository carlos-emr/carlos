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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.report.RepeatedAnswers.Part;
import io.github.carlos_emr.carlos.form.engine.report.ReportRequest.Cell;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * Proof that a report is complete. An answer counts as printed only when this very answer reached the paper as itself and
 * complete. Every other recorded answer is missing and named here. What the package says about its own coverage is not used.
 */
final class PrintedAnswers {
    /** Sign where a mark sheet has no room for a remark. The words stand on the last page. */
    static final String REMARK = "\u2020";
    /** References of an expression that show an answer. */
    static final Set<Kind> ANSWERS = Set.copyOf(EnumSet.of(Kind.ITEM, Kind.WRITTEN, Kind.COLUMN));

    /**
     * An occurrence of a repeating group, or null for the single answers of the record.
     *
     * @param outer the row that this one stands in, null when there is none
     */
    record Row(String group, String key, int number, Row outer) {
        Row inside(Row around) {
            return new Row(group, key, number, around);
        }

        /** The occurrence of a group that a place inside {@code row} belongs to, null when it belongs to none. */
        static Row of(String group, Row row) {
            Row own = row;
            while (own != null && !own.group.equals(group)) own = own.outer;
            return own;
        }
    }

    /** One stored answer. */
    record Place(Question question, Row row, Answer answer) { }

    private final FormPlan plan;
    private final Answers answers;
    private final Map<Cell, String> remarks;
    private final Set<Cell> said = new HashSet<>();
    private final Set<String> drawn = new HashSet<>();
    /** Parts of a date that stand on the paper already. */
    private final Map<String, Set<Part>> parts = new HashMap<>();

    PrintedAnswers(FormPlan plan, Answers answers, Map<Cell, String> remarks) {
        this.plan = plan;
        this.answers = answers;
        this.remarks = remarks;
    }

    /** All stored answers in Questionnaire order, the rows of a group one after the other. */
    List<Place> all() {
        var places = new ArrayList<Place>();
        var groups = new HashSet<String>();
        for (Question question : plan.questions().values()) {
            if (question.group() == null) places.addAll(places(question, null));
            else if (groups.add(question.group())) {
                var members = plan.questions().values().stream().filter(member -> question.group().equals(member.group())).toList();
                for (Row row : rows(question.group())) members.forEach(member -> places.addAll(places(member, row)));
            }
        }
        return places;
    }

    List<Row> rows(String group) {
        var rows = new ArrayList<Row>();
        for (Answers.Row row : answers.rows().getOrDefault(group, List.of())) rows.add(new Row(group, row.key(), rows.size() + 1, null));
        return rows;
    }

    /** The occurrences behind the rows that an expression selected, preferring object identity before value equality. */
    List<Row> rows(String group, List<Map<String, Object>> every, List<Map<String, Object>> selected) {
        List<Row> known = rows(group);
        int limit = Math.min(every.size(), known.size());
        var used = new boolean[limit];
        var rows = new ArrayList<Row>(selected.size());
        int next = 0;
        for (var row : selected) {
            int found = findRow(every, used, limit, next, row, true);
            if (found < 0) found = findRow(every, used, limit, 0, row, true);
            if (found < 0) found = findRow(every, used, limit, next, row, false);
            if (found < 0) found = findRow(every, used, limit, 0, row, false);
            if (found < 0) {
                rows.add(new Row(group, "", rows.size() + 1, null));
                continue;
            }
            used[found] = true;
            rows.add(known.get(found));
            if (found >= next) next = found + 1;
        }
        return rows;
    }

    private static int findRow(List<Map<String, Object>> every, boolean[] used, int limit, int start, Map<String, Object> row, boolean byIdentity) {
        for (int i = start; i < limit; i++) {
            if (used[i]) continue;
            if (byIdentity ? every.get(i) == row : Objects.equals(every.get(i), row)) return i;
        }
        return -1;
    }

    /** The answers of one question that a mark in {@code row} can speak for: its own row, or every row from outside the group. */
    List<Place> places(Question question, Row row) {
        if (question.group() == null) {
            Answer answer = answers.values().get(question.linkId());
            return answer == null ? List.of() : List.of(new Place(question, null, visible(answer)));
        }
        Row wanted = Row.of(question.group(), row);
        return rows(question.group()).stream().filter(own -> wanted == null || own.key().equals(wanted.key()))
                .filter(own -> answers.rows().get(own.group()).get(own.number() - 1).values().get(question.linkId()) != null)
                .map(own -> new Place(question, own, visible(answers.rows().get(own.group()).get(own.number() - 1).values().get(question.linkId())))).toList();
    }

    /** A text of white space only is no answer on paper. The stored text stays as it is; history and export show it. */
    private static Answer visible(Answer answer) {
        if (!answer.isRecorded()) return answer;
        String text = ReportValues.trimmed(answer.text());
        return text.isEmpty() ? Answer.BLANK : text.equals(answer.text()) ? answer : new Answer(answer.state(), text);
    }

    /** Answers that a mark is about: those that it names and those that its expression reads. Only for headings and messages. */
    List<Place> about(Located mark, Expression expression, Row row) {
        var places = new LinkedHashSet<Place>();
        for (JsonNode item : mark.node().path("item")) places.addAll(places(plan.questions().get(item.asText()), row));
        reads(expression).forEach(question -> places.addAll(places(question, row)));
        return List.copyOf(places);
    }

    /** Whether an expression reads a question of the form, answered or not. */
    boolean isAnswer(Expression expression) {
        return !reads(expression).isEmpty();
    }

    private List<Question> reads(Expression expression) {
        return expression.references().stream().filter(reference -> ANSWERS.contains(reference.kind()))
                .map(reference -> plan.questions().get(reference.name())).filter(Objects::nonNull).distinct().toList();
    }

    /** Whether an expression uses an answer with a remark, also through a derived value. */
    boolean isRemarked(Expression expression, Row row) {
        if (remarks.isEmpty()) return false;
        return reads(expression).stream().anyMatch(question -> cells(question, row).anyMatch(remarks::containsKey))
                || expression.references().stream().filter(reference -> reference.kind() == Kind.DERIVED).map(reference -> plan.behaviour().derived().get(reference.name()))
                        .filter(Objects::nonNull).anyMatch(derived -> isRemarked(derived, null));
    }

    boolean isEmptyWithRemark(Expression expression, Row row) {
        return isRemarked(expression, row) && reads(expression).stream().flatMap(question -> places(question, row).stream()).noneMatch(place -> place.answer().isRecorded());
    }

    /** Remarks to print in words behind the only place of an answer; they are not repeated on the last page. */
    String remark(Question question, Row row) {
        var words = new LinkedHashSet<String>();
        cells(question, row).filter(remarks::containsKey).forEach(cell -> {
            said.add(cell);
            words.add(remarks.get(cell));
        });
        return words.isEmpty() ? "" : " (" + String.join("; ", words) + ")";
    }

    /** Remarks that no page has in words, by question in Questionnaire order. */
    Map<Cell, String> openRemarks() {
        var open = new LinkedHashMap<Cell, String>();
        for (Question question : plan.questions().values()) {
            cells(question, null).filter(cell -> remarks.containsKey(cell) && !said.contains(cell)).forEach(cell -> open.put(cell, remarks.get(cell)));
        }
        return open;
    }

    /** A remark can be about one row, or about the question in every row. */
    private Stream<Cell> cells(Question question, Row row) {
        var whole = Stream.of(new Cell(question.linkId(), null));
        if (question.group() == null) return whole;
        Row wanted = Row.of(question.group(), row);
        return Stream.concat(whole, wanted != null ? Stream.of(new Cell(question.linkId(), wanted.key()))
                : rows(question.group()).stream().map(own -> new Cell(question.linkId(), own.key())));
    }

    /** Questions of a group with a remark that is not about one row, such as those that this site has no place for. An empty list does not mean "none" then. */
    List<Question> remarked(String group) {
        return remarks.isEmpty() ? List.of() : plan.questions().values().stream().filter(question -> group.equals(question.group()) && remarks.containsKey(new Cell(question.linkId(), null))).toList();
    }

    void add(Place place) {
        drawn.add(key(place));
    }

    /**
     * The complete text of a value was drawn. That proves the answers that the value repeats and no other: the digit of a total
     * can be the digit of an answer by chance.
     */
    void text(JsonNode value, ReportContext scope, Row row) {
        RepeatedAnswers.ofValue(value, scope, (linkId, parts) -> {
            Question question = plan.questions().get(linkId);
            if (question == null) return;
            for (Place place : places(question, row)) {
                if (!place.answer().isRecorded()) continue;
                Set<Part> shown = this.parts.computeIfAbsent(key(place), key -> EnumSet.noneOf(Part.class));
                shown.addAll(parts);
                if (shown.containsAll(RepeatedAnswers.WHOLE)) add(place);
            }
        });
    }

    /** A tick was drawn. It proves an answer only when nothing else could have caused it. */
    void tick(JsonNode condition, Expression compiled, Row row) {
        if (reads(compiled).size() != 1 && !isForAll(condition)) return;
        for (String linkId : RepeatedAnswers.ofCondition(condition)) {
            places(plan.questions().get(linkId), row).stream().filter(place -> place.answer().isRecorded()).forEach(this::add);
        }
    }

    /** One tick for several plain answers stands for each of them. Anything beside them, such as a code, would have to be read from the tick. */
    private static boolean isForAll(JsonNode condition) {
        JsonNode parts = condition.path("and");
        return !parts.isEmpty() && StreamSupport.stream(parts.spliterator(), false).allMatch(part -> part.size() == 1 && part.path("item").isTextual());
    }

    /** Recorded answers that no page shows. A box that nobody ticked is no answer, and a hidden question can declare what stands for "nothing". */
    List<Place> missing() {
        return all().stream().filter(place -> place.answer().isRecorded() && !drawn.contains(key(place)) && !unticked(place)
                && !place.question().isUnrecorded(place.answer().text())).toList();
    }

    private static boolean unticked(Place place) {
        return place.question().isTick() && Answer.NO.equals(place.answer());
    }

    static List<String> ids(List<Place> places) {
        var ids = new LinkedHashSet<String>();
        places.forEach(place -> ids.add(place.question().linkId()));
        return List.copyOf(ids);
    }

    /** Without white space, because a line break of the layout is not a difference, and without the characters that paper never shows. */
    static String compact(String text) {
        var compact = new StringBuilder(text.length());
        text.codePoints().filter(point -> !Character.isWhitespace(point) && !Character.isSpaceChar(point) && !isInvisible(point)).forEach(compact::appendCodePoint);
        return compact.toString();
    }

    /** Signs that only change how their neighbours look, such as the one between the parts of a composed picture. */
    private static boolean isInvisible(int point) {
        return Character.getType(point) == Character.FORMAT || point >= 0xFE00 && point <= 0xFE0F || point >= 0xE0100 && point <= 0xE01EF;
    }

    private static String key(Place place) {
        return place.row() == null ? place.question().linkId() : place.row().group() + '\n' + place.row().key() + '\n' + place.question().linkId();
    }
}
