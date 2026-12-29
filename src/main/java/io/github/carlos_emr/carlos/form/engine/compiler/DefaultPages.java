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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan.Group;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Page trees for pages without a design: every question in order with its wording, and repeating groups as tables. */
final class DefaultPages {
    private DefaultPages() { }

    /** @return the layout itself when every page has its own tree, otherwise a copy with trees for the other pages */
    static ObjectNode complete(ObjectNode layout, Map<String, Question> questions, Map<String, Group> groups) {
        boolean complete = true;
        for (var page : layout.get("pages")) complete &= page.has("items");
        if (complete) return layout;
        var result = layout.deepCopy();
        for (var page : result.get("pages")) {
            if (!page.has("items")) ((ObjectNode) page).set("items", page(page.get("id").textValue(), questions, groups));
        }
        return result;
    }

    private static ArrayNode page(String id, Map<String, Question> questions, Map<String, Group> groups) {
        var items = JsonNodeFactory.instance.arrayNode();
        Set<String> tables = new HashSet<>();
        for (var question : questions.values()) {
            if (!question.page().equals(id)) continue;
            if (question.group() == null) question(items, question);
            else if (tables.add(question.group())) table(items, groups.get(question.group()), questions);
        }
        return items;
    }

    private static ArrayNode element(ArrayNode parent, String tag, String style) {
        var element = parent.addObject().put("kind", "element").put("tag", tag);
        if (style != null) element.putArray("classes").add(style);
        return element.putArray("items");
    }

    private static ObjectNode field(ArrayNode parent, Question question) {
        return parent.addObject().put("kind", "field").put("item", question.linkId());
    }

    /** The text of the question. Without one, the label of its control, which can have a translation, or its link id. */
    private static void wording(ArrayNode parent, Question question) {
        var label = question.control().source().get("label");
        if (question.text() != null || label == null) parent.add(question.text() == null ? question.linkId() : question.text());
        else message(parent, label);
    }

    private static void message(ArrayNode parent, JsonNode words) {
        parent.addObject().put("kind", "text").set("text", words);
    }

    private static void question(ArrayNode page, Question question) {
        String control = question.control().control();
        boolean several = control.equals("yesno") || control.equals("radio") && question.type() == Type.CHOICE;
        if (several) {
            var set = element(page, "fieldset", "nf-question");
            wording(element(set, "legend", "nf-label"), question);
            buttons(element(set, "div", "nf-options"), question);
            return;
        }
        var line = element(page, "div", "nf-question");
        if (control.equals("checkbox") || control.equals("radio")) {
            var label = element(line, "label", "nf-option");
            field(label, question);
            label.add(" ");
            wording(label, question);
            return;
        }
        if (!control.equals("hidden")) {
            var label = line.addObject().put("kind", "element").put("tag", "label").put("for", question.linkId());
            label.putArray("classes").add("nf-label");
            wording(label.putArray("items"), question);
        }
        field(line, question);
    }

    /** The two buttons of a yes or no question bring their own words. */
    private static void buttons(ArrayNode parent, Question question) {
        if (question.type() == Type.BOOLEAN) field(parent, question);
        for (var option : question.options()) {
            var label = element(parent, "label", "nf-option");
            field(label, question).put("option", option.code());
            var words = question.control().source().path("choices").get(option.code());
            if (words == null) label.add(" " + option.display());
            else message(label.add(" "), words);
        }
    }

    private static void table(ArrayNode page, Group group, Map<String, Question> questions) {
        var table = element(page, "table", "nf-rows");
        if (group.text() != null) element(table, "caption", null).add(group.text());
        var head = element(element(table, "thead", null), "tr", null);
        var repeat = element(table, "tbody", null).addObject().put("kind", "repeat").put("group", group.linkId());
        var row = element(repeat.putArray("items"), "tr", null);
        for (var item : group.items()) {
            var question = questions.get(item);
            wording(element(head, "th", null), question);
            var cell = element(row, "td", null);
            if (question.type() == Type.CHOICE && question.control().control().equals("radio")) buttons(cell, question);
            else field(cell, question);
        }
        element(head, "td", null);
        var actions = element(row, "td", "nf-row-actions");
        for (var command : new String[] {"rowUp", "rowDown", "rowRemove"}) button(actions, command, group);
        button(element(page, "p", "nf-row-add"), "rowAdd", group);
    }

    /** A button without a label has the wording of CARLOS. */
    private static void button(ArrayNode parent, String command, Group group) {
        parent.addObject().put("kind", "button").putObject("command").put("name", command).putObject("with").put("group", group.linkId());
    }
}
