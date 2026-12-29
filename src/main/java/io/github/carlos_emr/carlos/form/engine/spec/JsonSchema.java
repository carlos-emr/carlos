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
 * An unknown keyword is a programming error and stops the first use. For {@code oneOf} the errors of the branch that the
 * author meant are reported: the one with the same {@code kind}, {@code do} or {@code backend}, JSON type or entries, and
 * otherwise the one with the fewest errors.
 * {@code scripts/native-forms/schema_check.py} applies the same rules on an author's desk.
 */
public final class JsonSchema {
    private static final String DIRECTORY = "/native-forms/spec/v1/";
    private static final Set<String> ANNOTATIONS = Set.of("$schema", "$id", "$comment", "$defs", "title", "description");
    private static final List<String> DISCRIMINATORS = List.of("kind", "do", "backend");
    private static final Map<String, JsonSchema> LOADED = new ConcurrentHashMap<>();
    private static final Map<String, Pattern> PATTERNS = new ConcurrentHashMap<>();

    private final Rule root;

    private JsonSchema(Rule root) {
        this.root = root;
    }

    /** @param name file name without {@code .schema.json}, for example {@code layout} */
    public static JsonSchema of(String name) {
        return LOADED.computeIfAbsent(name, key -> new JsonSchema(new Reader(JsonSchema::resource).file(key + ".schema.json")));
    }

    /**
     * Converts unescaped ECMAScript end-of-string {@code $} anchors outside character classes to Java {@code \z},
     * leaving escaped {@code \$} literals and {@code $} inside {@code [...]} intact.
     */
    static String anchorEnd(String regex) {
        var out = new StringBuilder(regex.length() + 4);
        boolean escaped = false;
        int charClassDepth = 0;
        boolean atClassStart = false;
        for (int i = 0; i < regex.length(); i++) {
            char c = regex.charAt(i);
            if (escaped) {
                out.append(c);
                escaped = false;
                atClassStart = false;
                continue;
            }
            if (c == '\\') {
                out.append(c);
                escaped = true;
                atClassStart = false;
                continue;
            }
            if (c == '[') {
                charClassDepth++;
                atClassStart = true;
                out.append(c);
                continue;
            }
            if (c == '^' && atClassStart) {
                out.append(c);
                continue;
            }
            if (c == ']' && charClassDepth > 0 && !atClassStart) {
                charClassDepth--;
                out.append(c);
                continue;
            }
            atClassStart = false;
            if (c == '$' && charClassDepth == 0) {
                out.append("\\z");
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static Pattern compilePattern(String source) {
        return PATTERNS.computeIfAbsent(source, regex -> Pattern.compile(anchorEnd(regex)));
    }

    /** Schemas from another place, for tests. */
    static JsonSchema of(String name, Map<String, JsonNode> files) {
        return new JsonSchema(new Reader(files::get).file(name));
    }

    /** @throws SpecException {@link Code#SCHEMA} with every violation in document order, see {@link SpecException#all()} */
    public void check(JsonNode value, String file) throws SpecException {
        var failures = root.failures(value, new Place(null, null));
        if (failures.isEmpty()) return;
        throw SpecException.of(failures.stream().map(failure -> new SpecException(Code.SCHEMA, file, failure.place.toString(), failure.message)).toList());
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
                    // As in ECMAScript, unescaped $ outside character classes is the end of the text, not before a trailing newline.
                    case "pattern" -> {
                        rule.patternSource = value.textValue();
                        rule.pattern = compilePattern(rule.patternSource);
                    }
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
                    case "description" -> rule.description = value.textValue();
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
        private String patternSource;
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
        private String description;

        /** Every violation in document order. */
        List<Failure> failures(JsonNode value, Place at) {
            var found = new ArrayList<Failure>();
            check(value, at, found);
            return found;
        }

        private void check(JsonNode value, Place at, List<Failure> found) {
            if (never) {
                found.add(new Failure(at, "is not allowed here"));
                return;
            }
            if (reference != null) reference.check(value, at, found);
            if (!hasType(value)) {
                found.add(new Failure(at, "must be " + String.join(" or ", types)));
                return;
            }
            if (values != null && values.stream().noneMatch(entry -> same(entry, value))) {
                found.add(new Failure(at, "must be " + (values.size() == 1 ? values.getFirst() : "one of " + join(values))));
            }
            switch (value.getNodeType()) {
                case STRING -> text(value.textValue(), at, found);
                case NUMBER -> number(value, at, found);
                case OBJECT -> object(value, at, found);
                case ARRAY -> array(value, at, found);
                default -> { }
            }
            for (var part : allOf) part.check(value, at, found);
            if (not != null && not.failures(value, at).isEmpty()) {
                // Such a rule can say in words what it forbids. Its pattern would tell an author nothing.
                found.add(new Failure(at, "contains something that is not allowed" + (not.description == null ? "" : ": " + not.description)));
            }
            if (!oneOf.isEmpty()) oneOf(value, at, found);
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

        private void text(String value, Place at, List<Failure> found) {
            int length = value.codePointCount(0, value.length());
            if (length < least) found.add(new Failure(at, "must have at least " + least + " characters"));
            if (length > most) found.add(new Failure(at, "must have at most " + most + " characters"));
            if (pattern != null && !pattern.matcher(value).find()) found.add(new Failure(at, "must match " + patternSource));
        }

        private void number(JsonNode value, Place at, List<Failure> found) {
            if (minimum != null && value.decimalValue().compareTo(minimum.decimalValue()) < 0) found.add(new Failure(at, "must be at least " + minimum));
            if (maximum != null && value.decimalValue().compareTo(maximum.decimalValue()) > 0) found.add(new Failure(at, "must be at most " + maximum));
        }

        private void object(JsonNode value, Place at, List<Failure> found) {
            for (var name : required) if (!value.has(name)) found.add(new Failure(at, "needs \"" + name + "\""));
            size(value.size(), at, found);
            for (var entry : value.properties()) {
                String name = entry.getKey();
                var place = new Place(at, name);
                var rule = properties.getOrDefault(name, other);
                if (names != null && names.nameRefused(name)) found.add(new Failure(place, quoted(name) + " is not a valid name here"));
                else if (rule != null && rule.never) found.add(new Failure(place, "unknown entry " + quoted(name)));
                else if (rule != null) rule.check(entry.getValue(), place, found);
            }
        }

        private boolean nameRefused(String name) {
            if (reference != null && reference.nameRefused(name)) return true;
            return values != null && values.stream().noneMatch(entry -> name.equals(entry.textValue()))
                    || pattern != null && !pattern.matcher(name).find();
        }

        private void array(JsonNode value, Place at, List<Failure> found) {
            size(value.size(), at, found);
            if (unique && new HashSet<>(Reader.list(value)).size() < value.size()) found.add(new Failure(at, "has a repeated entry"));
            for (int i = 0; i < value.size(); i++) {
                var rule = i < first.size() ? first.get(i) : items;
                if (rule != null) rule.check(value.get(i), new Place(at, Integer.toString(i)), found);
            }
        }

        private void size(int size, Place at, List<Failure> found) {
            if (size < least) found.add(new Failure(at, "must have at least " + least + " entries"));
            if (size > most) found.add(new Failure(at, "must have at most " + most + " entries"));
        }

        /** Branches that cannot be meant are left out one reason at a time. All of these reasons also make a branch invalid. */
        private void oneOf(JsonNode value, Place at, List<Failure> found) {
            var left = oneOf.stream().map(Rule::resolved).toList();
            for (var key : DISCRIMINATORS) {
                if (!value.has(key) || left.stream().allMatch(branch -> branch.known(key).isEmpty())) continue;
                var meant = keep(left, branch -> branch.known(key).stream().anyMatch(name -> same(name, value.get(key))));
                if (meant.isEmpty()) {
                    var known = new TreeSet<String>();
                    left.forEach(branch -> branch.known(key).forEach(name -> known.add(name.asText())));
                    found.add(new Failure(new Place(at, key), "must be one of " + String.join(", ", known)));
                    return;
                }
                left = meant;
            }
            var typed = keep(left, branch -> branch.hasType(value));
            if (typed.isEmpty()) {
                var types = new TreeSet<String>();
                left.forEach(branch -> types.addAll(branch.types));
                found.add(new Failure(at, "must be " + String.join(" or ", types)));
                return;
            }
            if (typed.size() > 1 && value.isObject()) {
                var complete = keep(typed, branch -> branch.required.stream().allMatch(value::has));
                if (!complete.isEmpty()) typed = complete;
            }
            var failures = typed.stream().map(branch -> branch.failures(value, at)).toList();
            if (failures.stream().filter(List::isEmpty).count() == 1) return;
            int fewest = failures.stream().mapToInt(List::size).min().orElseThrow();
            var nearest = failures.stream().filter(branch -> branch.size() == fewest).toList();
            if (nearest.size() == 1) found.addAll(nearest.getFirst());
            else found.add(new Failure(at, "must have exactly one of its " + oneOf.size() + " forms"));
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
