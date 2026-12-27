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
package io.github.carlos_emr.carlos.form.engine.compiler;

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.report.RepeatedAnswers;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Checks page trees: pages, action bar, help texts and document sheets. */
final class NodeCompiler {
    private static final int MAX_NODES = 100_000;

    private final Checker check;
    private final CommandCompiler commands;
    private final Set<String> plots;
    /** Options for which each question has a field. A field for the whole question has the option {@code ""}. */
    private final Map<String, Set<String>> placed = new HashMap<>();
    private final Set<String> regions = new HashSet<>();
    private final Set<String> shown = new HashSet<>();
    private int nodes;

    NodeCompiler(Checker check, CommandCompiler commands, Set<String> plots) {
        this.check = check;
        this.commands = commands;
        this.plots = plots;
    }

    /** What the tree is for. */
    enum Use {
        /** Holds the one field of each question. */
        PAGE,
        /** Shows recorded answers, as often as it likes. */
        PAPER,
        /** Holds no fields. */
        OTHER
    }

    /**
     * @param page page whose fields can stand here
     * @param rows inside the rows of an operation, whose number has nothing to do with the questions
     */
    record Place(PackageScope scope, Use use, String page, boolean rows) {
        Place in(PackageScope inner, boolean inRows) {
            return new Place(inner, use, page, inRows);
        }
    }

    /** Names of the parts that a command can show and hide. */
    Set<String> regions() {
        return regions;
    }

    /** Questions that the tree shows in any way. */
    Set<String> shown() {
        return shown;
    }

    void nodes(Cursor list, Place place) {
        check.each(list, node -> {
            if (++nodes > MAX_NODES) throw node.error(Code.LIMIT, "A form can have " + MAX_NODES + " layout nodes");
            if (!node.node().isTextual()) node(node, place);
        });
    }

    private void node(Cursor node, Place place) throws SpecException {
        var scope = place.scope;
        check.condition(node.at("when"), scope);
        Styles.declarations(node.at("style"));
        for (var rule : node.at("styleWhen").entries()) check.condition(rule.at("when"), scope);
        for (var name : List.of("title", "placeholder", "aria-label")) check.message(node.at("attributes").at(name), scope);
        switch (node.text("kind", "")) {
            case "element" -> {
                if (node.at("region").exists()) regions.add(node.text("region", null));
                if (node.at("for").exists()) {
                    var named = check.question(node.at("for"));
                    // A click on these words would lead to a field that is not on the screen.
                    if (place.use == Use.PAGE) requirePage(node.at("for"), named, place);
                }
                command(node.at("command"), place);
                nodes(node.at("items"), place);
            }
            case "text" -> check.message(node.at("text"), scope);
            case "field", "mirror" -> field(node, place);
            case "value" -> {
                var value = check.shown(node.at("value"), scope);
                if (place.use == Use.PAPER) shown.addAll(RepeatedAnswers.ofValues(List.of(node.at("value").node())));
                else Checker.questions(value, scope, shown);
                check.message(node.at("empty"), scope);
            }
            case "button" -> {
                command(node.at("command"), place);
                check.message(node.at("label"), scope);
                check.condition(node.at("enabledWhen"), scope);
                nodes(node.at("items"), place);
            }
            case "icon" -> {
                check.message(node.at("label"), scope);
                var calendar = node.at("calendar");
                if (calendar.exists() && check.question(calendar).valueType() != ValueType.DATE) throw calendar.error(Code.TYPE, "is not a question for a date");
            }
            case "image" -> {
                check.asset(node.at("asset"), true);
                check.message(node.at("alt"), scope);
                command(node.at("command"), place);
            }
            case "repeat" -> repeat(node, place);
            case "each" -> {
                if (scope.group() != null) throw node.error(Code.REFERENCE, "cannot stand inside a repeat");
                var row = scope.rowOf(check.rows(node.at("from"), scope));
                nodes(node.at("items"), place.in(scope.with(node.text("as", "row"), row), true));
                nodes(node.at("empty"), place);
            }
            case "plot" -> {
                if (!plots.contains(node.text("plot", null))) throw node.at("plot").unknown("plot");
            }
            default -> throw new IllegalStateException("Unknown node kind");
        }
    }

    private void command(Cursor command, Place place) throws SpecException {
        if (command.exists()) commands.use(command, place.scope, check);
    }

    private void repeat(Cursor node, Place place) throws SpecException {
        var group = place.scope.names().groups().get(node.text("group", null));
        if (group == null) throw node.at("group").unknown("repeating group");
        if (place.rows || place.scope.group() != null) throw node.error(Code.REFERENCE, "cannot stand inside other rows");
        nodes(node.at("items"), place.in(place.scope.inside(group.linkId()), false));
        nodes(node.at("empty"), place);
    }

    private void field(Cursor node, Place place) throws SpecException {
        var at = node.at("item");
        var question = check.question(at);
        Styles.question(node);
        if (question.group() != null && !question.group().equals(place.scope.group())) {
            throw at.error(Code.REFERENCE, "\"" + question.linkId() + "\" belongs in a repeat of \"" + question.group() + '"');
        }
        boolean owner = node.text("kind", "").equals("field");
        if (owner && place.use == Use.OTHER) throw node.error(Code.REFERENCE, "A field belongs on a page, use a mirror here");
        String option = option(node, question, owner && place.use == Use.PAGE);
        if (owner && place.use == Use.PAGE) own(at, question, option, place);
        shown.add(question.linkId());
        check.message(node.at("label"), place.scope);
        var used = node.at("commands");
        for (var name : List.of("doubleClick", "click", "change")) command(used.at(name), place);
        for (var key : used.at("key").entries()) command(key, place);
    }

    private static void requirePage(Cursor at, Question question, Place place) throws SpecException {
        if (!question.page().equals(place.page)) throw at.error(Code.REFERENCE, "\"" + question.linkId() + "\" is a question of page \"" + question.page() + '"');
    }

    private void own(Cursor at, Question question, String option, Place place) throws SpecException {
        String name = '"' + question.linkId() + '"';
        requirePage(at, question, place);
        if (question.group() == null && (place.rows || place.scope.group() != null)) throw at.error(Code.REFERENCE, name + " is not repeated and cannot stand inside rows");
        var options = placed.computeIfAbsent(question.linkId(), _ -> new HashSet<>());
        if (options.contains("") || option.isEmpty() && !options.isEmpty() || !options.add(option)) {
            throw at.error(Code.COVERAGE, name + " has a field already, use a mirror to show it again");
        }
    }

    private static String option(Cursor node, Question question, boolean owner) throws SpecException {
        var option = node.at("option");
        if (!option.exists()) {
            if (owner && question.type() == Type.CHOICE && question.control().control().equals("radio")) {
                throw node.error(Code.REFERENCE, "needs the option of its radio button");
            }
            return "";
        }
        var options = options(question);
        if (options.isEmpty()) throw option.error(Code.TYPE, "\"" + question.linkId() + "\" has no button for each option");
        if (!options.contains(option.text())) throw option.unknown("option of \"" + question.linkId() + "\":");
        return option.text();
    }

    /** Options with a button of their own. */
    private static LinkedHashSet<String> options(Question question) {
        var result = new LinkedHashSet<String>();
        if (question.type() == Type.CHOICE && question.control().control().equals("radio")) question.options().forEach(option -> result.add(option.code()));
        if (question.type() == Type.BOOLEAN && question.control().control().equals("yesno")) result.addAll(List.of("yes", "no"));
        return result;
    }

    /** Every question has its field, or one field for each of its options. */
    void requireAllPlaced(Cursor pages) throws SpecException {
        for (var question : check.scope().names().questions().values()) {
            var fields = placed.get(question.linkId());
            if (fields == null) throw pages.error(Code.COVERAGE, "\"" + question.linkId() + "\" has no field on page \"" + question.page() + '"');
            if (fields.contains("")) continue;
            var missing = options(question);
            missing.removeAll(fields);
            if (!missing.isEmpty()) throw pages.error(Code.COVERAGE, "\"" + question.linkId() + "\" has no field for the option \"" + missing.getFirst() + '"');
        }
    }
}
