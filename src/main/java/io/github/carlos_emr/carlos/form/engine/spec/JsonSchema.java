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
package io.github.carlos_emr.carlos.form.engine.spec;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * One schema file of the specification, checked with exactly the JSON Schema 2020-12 keywords that these files use.
 * An unknown keyword is a programming error and stops the first use. For {@code oneOf} the error of the branch that the
 * author meant is reported: the one with the same {@code kind}, {@code do} or {@code backend}, JSON type or entries.
 * {@code scripts/native-forms/schema_check.py} applies the same rules on an author's desk.
 */
public final class JsonSchema {
    private static final String DIRECTORY = "/native-forms/spec/v1/";
    private static final Set<String> ANNOTATIONS = Set.of("$schema", "$id", "$comment", "$defs", "title", "description");
    private static final List<String> DISCRIMINATORS = List.of("kind", "do", "backend");
    private static final Map<String, JsonSchema> LOADED = new ConcurrentHashMap<>();

    private final Rule root;

    private JsonSchema(Rule root) {
        this.root = root;
    }

    /** @param name file name without {@code .schema.json}, for example {@code layout} */
    public static JsonSchema of(String name) {
        var loaded = LOADED.get(name);
        if (loaded == null) LOADED.put(name, loaded = new JsonSchema(new Reader(JsonSchema::resource).file(name + ".schema.json")));
        return loaded;
    }

    /** Schemas from another place, for tests. */
    static JsonSchema of(String name, Map<String, JsonNode> files) {
        return new JsonSchema(new Reader(files::get).file(name));
    }

    /** @throws SpecException {@link Code#SCHEMA} for the first violation in document order */
    public void check(JsonNode value, String file) throws SpecException {
        var failure = root.check(value, new Place(null, null));
        if (failure != null) throw new SpecException(Code.SCHEMA, file, failure.place.toString(), failure.message);
    }

    private static JsonNode resource(String file) {
        try (var input = JsonSchema.class.getResourceAsStream(DIRECTORY + file)) {
            if (input == null) throw new IllegalStateException("Missing schema " + file);
            return StrictJson.read(input.readAllBytes(), file);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } catch (SpecException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** Position in the checked value. Only turned into text for an error. */
    private record Place(Place parent, String key) {
        @Override
        public String toString() {
            return parent == null ? "" : parent + "/" + key.replace("~", "~0").replace("/", "~1");
        }
    }

    private record Failure(Place place, String message) { }

    /** Compiles schema JSON. References can be cyclic, so a rule is registered before its content is read. */
    private static final class Reader {
        private final java.util.function.Function<String, JsonNode> files;
        private final Map<String, Rule> rules = new HashMap<>();

        Reader(java.util.function.Function<String, JsonNode> files) {
            this.files = files;
        }

        Rule file(String name) {
            return target(name, name);
        }

        private Rule target(String reference, String home) {
            String[] parts = reference.split("#", 2);
            String file = parts[0].isEmpty() ? home : parts[0];
            String pointer = parts.length == 2 ? parts[1] : "";
            var known = rules.get(file + "#" + pointer);
            if (known != null) return known;
            var rule = new Rule();
            rules.put(file + "#" + pointer, rule);
            var source = files.apply(file).at(pointer);
            if (source.isMissingNode()) throw new IllegalStateException("Unknown schema reference " + reference);
            return fill(rule, source, file);
        }

        private Rule rule(JsonNode source, String home) {
            return fill(new Rule(), source, home);
        }

        private Rule fill(Rule rule, JsonNode source, String home) {
            if (source.isBoolean()) {
                rule.never = !source.booleanValue();
                return rule;
            }
            for (var entry : source.properties()) {
                var value = entry.getValue();
                switch (entry.getKey()) {
                    case "$ref" -> rule.reference = target(value.textValue(), home);
                    case "type" -> rule.types = value.isArray() ? texts(value) : List.of(value.textValue());
                    case "enum" -> rule.values = List.copyOf(list(value));
                    case "const" -> rule.values = List.of(value);
                    // As in ECMAScript, $ is the end of the text and not the place before a final line break.
                    case "pattern" -> rule.pattern = Pattern.compile(value.textValue().replace("$", "\\z"));
                    case "minLength", "minItems", "minProperties" -> rule.least = value.intValue();
                    case "maxLength", "maxItems", "maxProperties" -> rule.most = value.intValue();
                    case "minimum" -> rule.minimum = value;
                    case "maximum" -> rule.maximum = value;
                    case "properties" -> value.properties().forEach(e -> rule.properties.put(e.getKey(), rule(e.getValue(), home)));
                    case "required" -> rule.required = texts(value);
                    case "additionalProperties" -> rule.other = rule(value, home);
                    case "propertyNames" -> rule.names = rule(value, home);
                    case "items" -> rule.items = rule(value, home);
                    case "prefixItems" -> rule.first = rules(value, home);
                    case "uniqueItems" -> rule.unique = value.booleanValue();
                    case "oneOf" -> rule.oneOf = rules(value, home);
                    case "allOf" -> rule.allOf = rules(value, home);
                    case "not" -> rule.not = rule(value, home);
                    default -> {
                        if (!ANNOTATIONS.contains(entry.getKey())) {
                            throw new IllegalStateException(home + ": unsupported schema keyword " + entry.getKey());
                        }
                    }
                }
            }
            return rule;
        }

        private List<Rule> rules(JsonNode list, String home) {
            var result = new ArrayList<Rule>();
            list.forEach(entry -> result.add(rule(entry, home)));
            return result;
        }

        private static List<String> texts(JsonNode list) {
            return list(list).stream().map(JsonNode::textValue).toList();
        }

        private static List<JsonNode> list(JsonNode list) {
            var result = new ArrayList<JsonNode>();
            list.forEach(result::add);
            return result;
        }
    }

    private static final class Rule {
        private final Map<String, Rule> properties = new LinkedHashMap<>();
        private boolean never;
        private Rule reference;
        private List<String> types = List.of();
        private List<JsonNode> values;
        private Pattern pattern;
        private int least;
        private int most = Integer.MAX_VALUE;
        private JsonNode minimum;
        private JsonNode maximum;
        private List<String> required = List.of();
        private Rule other;
        private Rule names;
        private Rule items;
        private List<Rule> first = List.of();
        private boolean unique;
        private List<Rule> oneOf = List.of();
        private List<Rule> allOf = List.of();
        private Rule not;

        Failure check(JsonNode value, Place at) {
            if (never) return new Failure(at, "is not allowed here");
            Failure failure = reference == null ? null : reference.check(value, at);
            if (failure != null) return failure;
            if (!hasType(value)) return new Failure(at, "must be " + String.join(" or ", types));
            if (values != null && values.stream().noneMatch(entry -> same(entry, value))) {
                return new Failure(at, "must be " + (values.size() == 1 ? values.getFirst() : "one of " + join(values)));
            }
            failure = switch (value.getNodeType()) {
                case STRING -> text(value.textValue(), at);
                case NUMBER -> number(value, at);
                case OBJECT -> object(value, at);
                case ARRAY -> array(value, at);
                default -> null;
            };
            if (failure != null) return failure;
            for (var part : allOf) {
                failure = part.check(value, at);
                if (failure != null) return failure;
            }
            if (not != null && not.check(value, at) == null) return new Failure(at, "contains something that is not allowed");
            return oneOf.isEmpty() ? null : oneOf(value, at);
        }

        private boolean hasType(JsonNode value) {
            return types.isEmpty() || types.stream().anyMatch(type -> switch (type) {
                case "string" -> value.isTextual();
                case "boolean" -> value.isBoolean();
                case "object" -> value.isObject();
                case "array" -> value.isArray();
                case "number" -> value.isNumber();
                case "integer" -> value.isNumber() && value.decimalValue().stripTrailingZeros().scale() <= 0;
                case "null" -> value.isNull();
                default -> throw new IllegalStateException("Unknown type " + type);
            });
        }

        private Failure text(String value, Place at) {
            int length = value.codePointCount(0, value.length());
            if (length < least) return new Failure(at, "must have at least " + least + " characters");
            if (length > most) return new Failure(at, "must have at most " + most + " characters");
            return pattern == null || pattern.matcher(value).find() ? null : new Failure(at, "must match " + pattern.pattern().replace("\\z", "$"));
        }

        private Failure number(JsonNode value, Place at) {
            if (minimum != null && value.decimalValue().compareTo(minimum.decimalValue()) < 0) return new Failure(at, "must be at least " + minimum);
            if (maximum != null && value.decimalValue().compareTo(maximum.decimalValue()) > 0) return new Failure(at, "must be at most " + maximum);
            return null;
        }

        private Failure object(JsonNode value, Place at) {
            for (var name : required) {
                if (!value.has(name)) return new Failure(at, "needs \"" + name + "\"");
            }
            var size = size(value.size(), at);
            if (size != null) return size;
            for (var entry : value.properties()) {
                String name = entry.getKey();
                var place = new Place(at, name);
                if (names != null && names.nameRefused(name)) return new Failure(place, quoted(name) + " is not a valid name here");
                var rule = properties.getOrDefault(name, other);
                if (rule == null) continue;
                if (rule.never) return new Failure(place, "unknown entry " + quoted(name));
                var failure = rule.check(entry.getValue(), place);
                if (failure != null) return failure;
            }
            return null;
        }

        private boolean nameRefused(String name) {
            if (reference != null && reference.nameRefused(name)) return true;
            return values != null && values.stream().noneMatch(entry -> name.equals(entry.textValue()))
                    || pattern != null && !pattern.matcher(name).find();
        }

        private Failure array(JsonNode value, Place at) {
            var size = size(value.size(), at);
            if (size != null) return size;
            if (unique && new HashSet<>(Reader.list(value)).size() < value.size()) return new Failure(at, "has a repeated entry");
            for (int i = 0; i < value.size(); i++) {
                var rule = i < first.size() ? first.get(i) : items;
                var failure = rule == null ? null : rule.check(value.get(i), new Place(at, Integer.toString(i)));
                if (failure != null) return failure;
            }
            return null;
        }

        private Failure size(int size, Place at) {
            if (size < least) return new Failure(at, "must have at least " + least + " entries");
            return size > most ? new Failure(at, "must have at most " + most + " entries") : null;
        }

        /** Branches that cannot be meant are left out one reason at a time. All of these reasons also make a branch invalid. */
        private Failure oneOf(JsonNode value, Place at) {
            var left = oneOf.stream().map(Rule::resolved).toList();
            for (var key : DISCRIMINATORS) {
                if (!value.has(key) || left.stream().allMatch(branch -> branch.known(key).isEmpty())) continue;
                var meant = keep(left, branch -> branch.known(key).stream().anyMatch(name -> same(name, value.get(key))));
                if (meant.isEmpty()) {
                    var known = new TreeSet<String>();
                    left.forEach(branch -> branch.known(key).forEach(name -> known.add(name.asText())));
                    return new Failure(new Place(at, key), "must be one of " + String.join(", ", known));
                }
                left = meant;
            }
            var typed = keep(left, branch -> branch.hasType(value));
            if (typed.isEmpty()) {
                var types = new TreeSet<String>();
                left.forEach(branch -> types.addAll(branch.types));
                return new Failure(at, "must be " + String.join(" or ", types));
            }
            if (typed.size() > 1 && value.isObject()) {
                var complete = keep(typed, branch -> branch.required.stream().allMatch(value::has));
                if (!complete.isEmpty()) typed = complete;
            }
            if (typed.size() == 1) return typed.getFirst().check(value, at);
            return typed.stream().filter(branch -> branch.check(value, at) == null).count() == 1 ? null
                    : new Failure(at, "must have exactly one of its " + oneOf.size() + " forms");
        }

        /** The rule itself, without a wrapper that only refers to it. */
        private Rule resolved() {
            return reference != null && types.isEmpty() && properties.isEmpty() && required.isEmpty() && oneOf.isEmpty() ? reference.resolved() : this;
        }

        private List<JsonNode> known(String key) {
            var rule = properties.get(key);
            return rule == null || rule.values == null ? List.of() : rule.values;
        }

        private static List<Rule> keep(List<Rule> branches, Predicate<Rule> condition) {
            return branches.stream().filter(condition).toList();
        }

        private static boolean same(JsonNode left, JsonNode right) {
            return left.isNumber() && right.isNumber() ? left.decimalValue().compareTo(right.decimalValue()) == 0 : left.equals(right);
        }

        private static String join(List<JsonNode> values) {
            return String.join(", ", values.stream().map(JsonNode::toString).toList());
        }

        private static String quoted(String name) {
            return '"' + (name.length() > 80 ? name.substring(0, 80) : name) + '"';
        }
    }
}
