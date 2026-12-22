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

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.expression.Expression;
import io.github.carlos_emr.carlos.form.engine.expression.Expression.Reference.Kind;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Proof that a report is complete. It collects which answers were really drawn, judged by the text or tick that reached the
 * paper, and names every recorded answer that is still missing. What the package says about its own coverage is not used,
 * except the reviewed {@code item} list of a mark whose value is a rewording of the answer.
 */
final class PrintedAnswers {
    /** An occurrence of a repeating group, or null for the single answers of the record. */
    record Row(String group, String key, int number) { }

    /** One stored answer. */
    record Place(Question question, Row row, Answer answer) { }

    private final ReportValues values;
    private final FormPlan plan;
    private final Answers answers;
    private final Set<String> drawn = new HashSet<>();

    PrintedAnswers(ReportValues values, Answers answers) {
        this.values = values;
        this.plan = values.plan();
        this.answers = answers;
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
        for (Answers.Row row : answers.rows().getOrDefault(group, List.of())) rows.add(new Row(group, row.key(), rows.size() + 1));
        return rows;
    }

    /** The occurrences behind the rows that an expression selected. A selection keeps the order of the group. */
    List<Row> rows(String group, List<Map<String, Object>> every, List<Map<String, Object>> selected) {
        List<Row> known = rows(group);
        var rows = new ArrayList<Row>();
        int next = 0;
        for (var row : selected) {
            while (!every.get(next).equals(row)) next++;
            rows.add(known.get(next++));
        }
        return rows;
    }

    /** The answers of one question that a mark in {@code row} can speak for: its own row, or every row from outside the group. */
    List<Place> places(Question question, Row row) {
        if (question.group() == null) {
            Answer answer = answers.values().get(question.linkId());
            return answer == null ? List.of() : List.of(new Place(question, null, answer));
        }
        return rows(question.group()).stream().filter(own -> row == null || !own.group().equals(row.group()) || own.key().equals(row.key()))
                .map(own -> new Place(question, own, answers.rows().get(own.group()).get(own.number() - 1).values().get(question.linkId())))
                .filter(place -> place.answer() != null).toList();
    }

    /** Answers that the package says this mark stands for, in addition to what its expression reads. */
    List<Place> declared(Located mark, Row row) {
        var places = new ArrayList<Place>();
        for (JsonNode item : mark.node().path("item")) {
            Question question = plan.questions().get(item.asText());
            if (question != null) places.addAll(places(question, row));
        }
        return places;
    }

    List<Place> read(Expression expression, Row row) {
        return expression.references().stream().filter(reference -> reference.kind() == Kind.ITEM || reference.kind() == Kind.COLUMN).map(reference -> plan.questions().get(reference.name()))
                .filter(Objects::nonNull).flatMap(question -> places(question, row).stream()).toList();
    }

    void add(Place place) {
        drawn.add(key(place));
    }

    /**
     * Text was drawn. It proves an answer only if it contains the answer as it is stored, as a reader sees it, or as the
     * expression words exactly this answer. A total proves nothing about the answers it was calculated from.
     */
    void text(Located mark, Expression expression, String text, Row row) {
        declared(mark, row).forEach(this::add);
        String drawnText = compact(text);
        for (Place place : read(expression, row)) {
            if (place.answer().isRecorded() && shows(drawnText, mark.node().path("value"), expression, place)) add(place);
        }
    }

    private boolean shows(String text, JsonNode source, Expression expression, Place place) {
        String stored = place.answer().text();
        if (text.contains(compact(stored)) || text.contains(compact(values.shown(place.question(), place.answer())))) return true;
        if (place.answer().state() == Answer.State.UNREPRESENTED) return false;
        return switch (place.question().type()) {
            case BOOLEAN -> expression.references().size() == 1;
            case DATE -> text.contains(stored.substring(2, 4)) && text.contains(String.valueOf(Integer.parseInt(stored.substring(8))));
            case CHOICE -> source.findValue(stored) instanceof JsonNode wording && wording.isTextual() && !wording.asText().isBlank()
                    && text.contains(compact(wording.asText()));
            case STRING, TEXT, DECIMAL -> false;
        };
    }

    /** A tick was drawn. It proves a flag, or the exact code or text that its condition compares with. */
    void tick(Located mark, Expression condition, Row row) {
        declared(mark, row).forEach(this::add);
        var literals = new HashSet<String>();
        literals(mark.node().path("when"), literals);
        for (Place place : read(condition, row)) {
            if (place.answer().state() == Answer.State.VALUE
                    && (place.question().type() == Question.Type.BOOLEAN || literals.contains(place.answer().text()))) add(place);
        }
    }

    private static void literals(JsonNode node, Set<String> found) {
        if (node.isTextual()) found.add(node.asText());
        node.forEach(child -> literals(child, found));
    }

    /** Recorded answers that no page shows. An empty check box is the printed form of an unticked one. */
    List<Place> missing() {
        return all().stream().filter(place -> place.answer().isRecorded() && !drawn.contains(key(place)) && !unticked(place)).toList();
    }

    private static boolean unticked(Place place) {
        return place.question().type() == Question.Type.BOOLEAN && Answer.NO.equals(place.answer())
                && "checkbox".equals(ReportValues.control(place.question()));
    }

    static List<String> ids(List<Place> places) {
        var ids = new LinkedHashSet<String>();
        places.forEach(place -> ids.add(place.question().linkId()));
        return List.copyOf(ids);
    }

    /** Without white space, because a line break of the layout is not a difference. */
    static String compact(String text) {
        var compact = new StringBuilder(text.length());
        text.codePoints().filter(point -> !Character.isWhitespace(point) && !Character.isSpaceChar(point)).forEach(compact::appendCodePoint);
        return compact.toString();
    }

    private static String key(Place place) {
        return place.row() == null ? place.question().linkId() : place.row().group() + '\n' + place.row().key() + '\n' + place.question().linkId();
    }
}
