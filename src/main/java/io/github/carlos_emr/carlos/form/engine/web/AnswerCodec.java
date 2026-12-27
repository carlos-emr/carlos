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
package io.github.carlos_emr.carlos.form.engine.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Answers on the wire. To the browser every answer is {@code [state, text]}, so "not answered", "recorded as empty" and a
 * stored value outside the definition stay different. From the browser a change is a text, {@code true}, {@code false} or
 * {@code null}. Texts are never trimmed or normalised.
 */
final class AnswerCodec {
    private static final Pattern LINK_ID = Pattern.compile("[A-Za-z_][A-Za-z0-9_.-]{0,190}");
    private static final Pattern ROW_KEY = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}");
    private static final int MAX_ROWS = 10_000;
    private static final int MAX_DEPTH = 8;
    private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

    private AnswerCodec() { }

    static ObjectNode answers(Answers answers) {
        ObjectNode node = JSON.objectNode();
        node.set("values", values(answers.values()));
        ObjectNode groups = node.putObject("rows");
        answers.rows().forEach((group, rows) -> {
            ArrayNode list = groups.putArray(group);
            rows.forEach(row -> list.addObject().put("key", row.key()).set("values", values(row.values())));
        });
        return node;
    }

    static ObjectNode values(Map<String, Answer> answers) {
        ObjectNode node = JSON.objectNode();
        answers.forEach((item, answer) -> {
            ArrayNode pair = node.putArray(item).add(answer.state().name());
            if (answer.text() == null) pair.addNull();
            else pair.add(answer.text());
        });
        return node;
    }

    /** The same patch in the form in which the browser sent it, for an offered draft. */
    static ObjectNode changes(AnswerPatch patch) {
        ObjectNode node = JSON.objectNode();
        node.set("set", set(patch.values()));
        ObjectNode groups = node.putObject("rows");
        patch.rows().forEach((group, rows) -> {
            ArrayNode list = groups.putArray(group);
            rows.forEach(row -> list.addObject().put("key", row.key()).set("set", set(row.values())));
        });
        return node;
    }

    private static ObjectNode set(Map<String, Answer> values) {
        ObjectNode node = JSON.objectNode();
        values.forEach((item, answer) -> node.put(item, answer.text()));
        return node;
    }

    static AnswerPatch patch(ObjectNode set, ObjectNode groups) throws RequestRefused {
        var rows = new LinkedHashMap<String, List<Answers.Row>>();
        int count = 0;
        for (var group : groups.properties()) {
            requireLinkId(group.getKey());
            if (!group.getValue().isArray() || (count += group.getValue().size()) > MAX_ROWS) throw new RequestRefused("The rows are not valid.");
            rows.put(group.getKey(), rows(group.getValue()));
        }
        return new AnswerPatch(changes(set), rows);
    }

    private static List<Answers.Row> rows(JsonNode list) throws RequestRefused {
        var rows = new ArrayList<Answers.Row>();
        var keys = new HashSet<String>();
        for (JsonNode row : list) {
            JsonNode key = row.get("key");
            JsonNode set = row.get("set");
            int fields = 1 + (set == null ? 0 : 1);
            if (!row.isObject() || row.size() != fields || key == null || !key.isTextual() || !ROW_KEY.matcher(key.textValue()).matches()
                    || set != null && !set.isObject()) {
                throw new RequestRefused("The rows are not valid.");
            }
            if (!keys.add(key.textValue())) throw new RequestRefused("The rows are not valid.");
            rows.add(new Answers.Row(key.textValue(), set == null ? Map.of() : changes((ObjectNode) set)));
        }
        return rows;
    }

    private static Map<String, Answer> changes(ObjectNode set) throws RequestRefused {
        var values = new LinkedHashMap<String, Answer>();
        for (var change : set.properties()) {
            requireLinkId(change.getKey());
            JsonNode value = change.getValue();
            values.put(change.getKey(), switch (value.getNodeType()) {
                case NULL -> Answer.NULL;
                case BOOLEAN -> value.booleanValue() ? Answer.YES : Answer.NO;
                case STRING -> Answer.of(value.textValue());
                default -> throw new RequestRefused("An answer must be text, true, false or null.");
            });
        }
        return values;
    }

    /**
     * Values of an operation or a launch: text, numbers as {@link BigDecimal}, booleans, lists and maps. A date is text;
     * the receiver knows which of its inputs is a date.
     */
    static Map<String, Object> arguments(ObjectNode source) throws RequestRefused {
        var values = new LinkedHashMap<String, Object>();
        for (var field : source.properties()) values.put(field.getKey(), argument(field.getValue(), 1));
        return values;
    }

    private static Object argument(JsonNode node, int depth) throws RequestRefused {
        if (depth > MAX_DEPTH) throw new RequestRefused("The input is not valid.");
        return switch (node.getNodeType()) {
            case NULL -> null;
            case BOOLEAN -> node.booleanValue();
            case STRING -> exact(node.textValue());
            case NUMBER -> number(node.decimalValue());
            case ARRAY -> {
                var list = new ArrayList<Object>();
                for (JsonNode entry : node) list.add(argument(entry, depth + 1));
                yield list;
            }
            case OBJECT -> {
                var map = new LinkedHashMap<String, Object>();
                for (var field : node.properties()) map.put(field.getKey(), argument(field.getValue(), depth + 1));
                yield map;
            }
            default -> throw new RequestRefused("The input is not valid.");
        };
    }

    /** A short number such as 1e999999999 would become gigabytes of digits in plain notation. */
    private static BigDecimal number(BigDecimal value) throws RequestRefused {
        if (Math.abs((long) value.scale()) > 100) throw new RequestRefused("The input is not valid.");
        return value;
    }

    /**
     * A write into the chart cannot store NUL or half a surrogate pair and read it back as it is, so the input is refused
     * instead of changed. An answer that has one is refused by its question.
     */
    private static String exact(String text) throws RequestRefused {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isHighSurrogate(c) && i + 1 < text.length() && Character.isLowSurrogate(text.charAt(i + 1))) i++;
            else if (c == 0 || Character.isSurrogate(c)) throw new RequestRefused("An answer has a character that cannot be stored.");
        }
        return text;
    }

    private static void requireLinkId(String name) throws RequestRefused {
        if (!LINK_ID.matcher(name).matches()) throw new RequestRefused("The request names an unknown question.");
    }
}
