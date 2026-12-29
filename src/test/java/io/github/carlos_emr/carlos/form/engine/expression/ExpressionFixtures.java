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

import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.StreamSupport;

/** Scope and context of the shared expression fixtures. The browser twin is scripts/native-forms/expression-fixtures.js. */
final class ExpressionFixtures {
    private ExpressionFixtures() { }

    /** @param types type names by kind and name; an object of types stands for rows with these fields */
    record Scope(JsonNode types, JsonNode inside) implements ExpressionScope {
        Scope(JsonNode types) {
            this(types, null);
        }

        @Override
        public ValueType item(String question) {
            var own = inside == null ? null : type(inside.path(question));
            return own != null ? own : type(types.path("item").path(question));
        }

        @Override
        public ValueType column(String question) {
            var group = ExpressionFixtures.groupOf(types, question);
            return group == null ? null : type(group.getValue().path(question)).list();
        }

        @Override
        public ValueType fact(String name) {
            return type(types.path("fact").path(name));
        }

        @Override
        public ValueType derived(String name) {
            return type(types.path("derived").path(name));
        }

        @Override
        public ValueType result(String operation, String field) {
            return named("result", operation, field);
        }

        @Override
        public ValueType parameter(String name) {
            return type(types.path("parameter").path(name));
        }

        @Override
        public ValueType variable(String name, String field) {
            return named("variable", name, field);
        }

        /** The browser does not know such numbers. The fixtures of the compiler check them. */
        @Override
        public boolean isNumber(Expression.Reference reference) {
            return false;
        }

        @Override
        public ExpressionScope inside(String group) {
            return new Scope(types, types.path("group").path(group));
        }

        @Override
        public String release() {
            return types.path("release").textValue();
        }

        @Override
        public boolean isGroup(String name) {
            return types.path("group").has(name);
        }

        private ValueType named(String kind, String name, String field) {
            var type = types.path(kind).path(name);
            if (!type.isObject()) return field == null ? type(type) : null;
            return field == null ? ValueType.ROWS : type(type.path(field));
        }
    }

    private static Map.Entry<String, JsonNode> groupOf(JsonNode types, String question) {
        return types.path("group").propertyStream().filter(group -> group.getValue().has(question)).findFirst().orElse(null);
    }

    static ValueType type(JsonNode name) {
        if (!name.isTextual()) return null;
        var text = name.textValue();
        return text.endsWith("[]") ? ValueType.valueOf(text.substring(0, text.length() - 2).toUpperCase(Locale.ROOT)).list()
                : ValueType.valueOf(text.toUpperCase(Locale.ROOT));
    }

    /** @param given canonical texts by kind and name */
    record Context(JsonNode types, JsonNode given, Map<String, Object> row, WorkLimit work) implements EvaluationContext {
        Context(JsonNode types, JsonNode given) {
            this(types, given, Map.of(), new WorkLimit());
        }

        @Override
        public Object item(String question) {
            return row.containsKey(question) ? row.get(question) : value("item", "item", question);
        }

        @Override
        public List<Object> column(String question) {
            return rows(groupOf(types, question).getKey()).stream().map(entry -> entry.get(question)).toList();
        }

        @Override
        public String written(String question) {
            return given.path("written").path(question).textValue();
        }

        @Override
        public Object stored(String question) {
            return value("item", "stored", question);
        }

        @Override
        public Object fact(String name) {
            return value("fact", "fact", name);
        }

        @Override
        public Object derived(String name) {
            return value("derived", "derived", name);
        }

        @Override
        public Object result(String operation, String field) {
            return value("result", "result", operation);
        }

        @Override
        public Object parameter(String name) {
            return value("parameter", "parameter", name);
        }

        @Override
        public Object variable(String name) {
            return value("variable", "variable", name);
        }

        @Override
        public Object record(String name) {
            var type = switch (name) {
                case "created", "edited" -> ValueType.DATE;
                case "isNew", "isReadOnly", "isLatest" -> ValueType.BOOLEAN;
                default -> ValueType.TEXT;
            };
            return plain(type, given.path("record").path(name));
        }

        @Override
        public String submission() {
            return given.path("submission").textValue();
        }

        @Override
        @SuppressWarnings("unchecked")
        public List<Map<String, Object>> rows(String group) {
            return (List<Map<String, Object>>) value("group", "group", group);
        }

        @Override
        public EvaluationContext at(Map<String, Object> next) {
            var merged = new HashMap<>(row);
            merged.putAll(next);
            return new Context(types, given, merged, work);
        }

        @Override
        public ZoneId zone() {
            return ZoneId.of(given.path("zone").asText("America/Toronto"));
        }

        @Override
        public Locale locale() {
            return Locale.forLanguageTag(given.path("locale").asText("en"));
        }

        private Object value(String typed, String kind, String name) {
            return parsed(types.path(typed).path(name), given.path(kind).path(name));
        }

        private static Object parsed(JsonNode type, JsonNode value) {
            if (value.isArray()) return StreamSupport.stream(value.spliterator(), false)
                    .map(entry -> type.isObject() ? row(type, entry) : plain(type(type).element(), entry)).toList();
            return type.isObject() ? value.isObject() ? row(type, value) : null : plain(type(type), value);
        }

        private static Map<String, Object> row(JsonNode types, JsonNode values) {
            var row = new HashMap<String, Object>();
            types.propertyStream().forEach(field -> row.put(field.getKey(), plain(type(field.getValue()), values.path(field.getKey()))));
            return row;
        }

        private static Object plain(ValueType type, JsonNode value) {
            if (!value.isTextual()) return null;
            return switch (type) {
                case TEXT -> value.textValue();
                case DECIMAL -> Values.number(value.textValue());
                case BOOLEAN -> Boolean.valueOf(value.textValue());
                case DATE -> LocalDate.parse(value.textValue());
                default -> throw new IllegalArgumentException("Not a plain type");
            };
        }
    }

    /** Canonical form of a result: a text, null, or a list of them. */
    static Object canonical(Object value) {
        return value instanceof List<?> list ? new ArrayList<>(list.stream().map(Values::text).toList()) : Values.text(value);
    }

    static Object canonical(JsonNode expected) {
        if (!expected.isArray()) return expected.textValue();
        return new ArrayList<>(StreamSupport.stream(expected.spliterator(), false).map(JsonNode::textValue).toList());
    }
}
