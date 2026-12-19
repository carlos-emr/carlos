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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.model.FieldValueRules;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.ValueType;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import jakarta.persistence.Column;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * Compile a closed set of questionnaire operations. The package declares relationships,
 * never executable expressions or storage types. Existing records are not recalculated
 * on opening or on an unrelated edit, even for a historical non-standard score.
 */
final class RehabWorkflow {
    private static final Pattern SPACE = Pattern.compile("[\\p{Z}\\s\\uFEFF]");
    private final Map<String, Field> fields = new HashMap<>();
    private final Map<String, String> numbers = new HashMap<>();
    private final Map<String, Integer> lengths = new HashMap<>();
    private final Set<String> outputs = new HashSet<>();
    private final Map<String, Set<String>> dependencies = new HashMap<>();
    private final Map<String, Object> context = new HashMap<>();
    private final JsonNode workflow;

    static RehabWorkflow read(Definition definition) throws IOException {
        try {
            return new RehabWorkflow(definition);
        } catch (IllegalArgumentException | ArithmeticException ex) {
            throw new IOException("Invalid rehabilitation workflow", ex);
        }
    }

    /** Verify the page projections once during package qualification, before the first chart opens. */
    static void verify(Definition definition) throws IOException {
        var compiled = read(definition);
        if (compiled.context.isEmpty()) return;
        try {
            var declared = compiled.workflow.path("pages");
            var actual = FormBindingParser.parse(definition.json().getBytes(StandardCharsets.UTF_8)).path("pages");
            require(actual.isArray() && declared.isArray() && actual.size() == declared.size());
            for (int page = 0; page < actual.size(); page++) {
                require(declared.get(page).equals(actual.get(page).path("label")));
            }
            for (var rule : compiled.workflow.path("calculations")) {
                if (!rule.has("transient")) continue;
                var result = actual.get(rule.get("resultPage").intValue() - 1);
                require(resultSlots(result) == 1);
            }
        } catch (IllegalArgumentException ex) {
            throw new IOException("Questionnaire workflow does not match its layout", ex);
        }
    }

    private static int resultSlots(JsonNode component) {
        if ("span".equals(component.path("kind").textValue())
                && component.path("styles").valueStream().anyMatch(style -> "data".equals(style.textValue()))) {
            var items = component.path("items");
            require(items.isArray() && items.size() == 1 && items.get(0).isTextual());
            return 1;
        }
        return component.path("items").valueStream().mapToInt(RehabWorkflow::resultSlots).sum();
    }

    private RehabWorkflow(Definition definition) {
        workflow = definition.asset("assets/workflow.json");
        if (workflow == null) return;
        for (String key : List.of("ranges", "calculations")) {
            if (!workflow.has(key)) continue;
            JsonNode nodes = workflow.path(key);
            require(nodes.isArray() && nodes.size() <= 128);
            if (!nodes.isEmpty()) context.put(key, nodes);
        }
        if (workflow.has("guide")) context.put("guide", workflow.get("guide"));
        if (workflow.has("stepLabels")) {
            var steps = workflow.path("stepLabels");
            require(steps.isArray() && steps.size() == workflow.path("pages").size());
            for (var step : steps) {
                keys(step, "previous", "next");
                if (step.has("previous")) label(step, "previous");
                if (step.has("next")) label(step, "next");
            }
            context.put("stepLabels", steps);
        }
        if (context.isEmpty()) return;
        for (Field field : definition.bindings().fields()) fields.put(field.key(), field);
        require(!fields.containsKey("confirmedRanges"));
        var type = RehabAdapter.type(definition);
        // MySQL int(N) denotes display width. Decimal input to these fields
        // would otherwise be silently rounded by the native database.
        for (var property : type.entity().getDeclaredFields()) {
            Column column = property.getAnnotation(Column.class);
            if (column == null || !fields.containsKey(column.name())) continue;
            String sql = column.columnDefinition();
            if (sql.startsWith("int(")) numbers.put(column.name(), "integer");
            if (sql.equals("double")) numbers.put(column.name(), "double");
            if (sql.matches("varchar[(][0-9]+[)]"))
                lengths.put(column.name(), Integer.parseInt(sql.substring(8, sql.length() - 1)));
        }
        if (!numbers.isEmpty()) context.put("numbers", Map.copyOf(numbers));
        if (!lengths.isEmpty()) context.put("lengths", Map.copyOf(lengths));
        int pageCount = workflow.path("pages").size();
        var grouped = new HashMap<String, Set<String>>();
        for (var group : definition.bindings().groups()) for (String key : group) grouped.put(key, group);
        var ranged = new HashSet<String>();
        for (var range : workflow.path("ranges")) {
            keys(range, "minimum", "maximum", "fields", "trigger", "confirmation");
            require(integer(range, "minimum") <= integer(range, "maximum"));
            if (range.has("trigger")) require("forward".equals(range.path("trigger").textValue()));
            if (range.has("confirmation")) label(range, "confirmation");
            for (String key : names(range, "fields")) {
                require(ranged.add(key) && numeric(key));
                if (range.has("confirmation")) require(!fields.get(key).readOnly());
            }
        }
        Set<String> consumed = new HashSet<>();
        int resultPage = 0;
        for (var rule : workflow.path("calculations")) {
            String output = label(rule, "output");
            String operation = label(rule, "operation");
            String trigger = label(rule, "trigger");
            var inputs = names(rule, "inputs");
            if ("weightedSum".equals(operation)) {
                keys(rule, "operation", "inputs", "output", "trigger", "transient", "weights", "label", "resultPage");
                int page = integer(rule, "resultPage");
                require("button".equals(trigger) && rule.path("transient").isBoolean()
                        && rule.path("transient").booleanValue() && !fields.containsKey(output)
                        && resultPage == 0 && page > 0 && page <= pageCount && workflow.has("guide")
                        && fields.values().stream().noneMatch(field -> field.page() == page));
                resultPage = page;
                label(rule, "label");
                require(integers(rule.get("weights")).size() == inputs.size());
                for (var key : inputs) require(grouped.containsKey(key) && inputs.containsAll(grouped.get(key)));
                require(dependencies.putIfAbsent(output, Set.copyOf(inputs)) == null);
                continue;
            }
            Field field = fields.get(output);
            require(field != null && field.kind() == Kind.TEXT && outputs.add(output)
                    && !RehabSnapshot.immutable(type, output));
            boolean rounding = "round".equals(operation);
            require(field.readOnly() != rounding && ("change".equals(trigger)
                    || "countChecked".equals(operation) && "click".equals(trigger)));
            Set<String> watched = new HashSet<>();
            for (var key : inputs) {
                Field input = fields.get(key);
                require(input != null && !input.readOnly() && input.page() == field.page());
                require("countChecked".equals(operation) ? input.kind() == Kind.CHECKBOX : numeric(key));
                watched.addAll(grouped.getOrDefault(key, Set.of(key)));
            }
            switch (operation) {
                case "mean" -> {
                    keys(rule, "operation", "inputs", "output", "trigger", "divisor", "digits", "maximumMissing",
                            "missingValue", "sourceMissingMarker");
                    require(integer(rule, "divisor") == inputs.size() && integer(rule, "digits") == 2);
                    require(integer(rule, "maximumMissing") >= 0 && integer(rule, "maximumMissing") < inputs.size());
                    require("blank".equals(rule.path("missingValue").textValue()));
                    if (rule.has("sourceMissingMarker")) label(rule, "sourceMissingMarker");
                }
                case "round" -> {
                    keys(rule, "operation", "inputs", "output", "trigger", "digits");
                    require(inputs.equals(List.of(output)) && integer(rule, "digits") == 0);
                }
                case "countChecked" -> keys(rule, "operation", "inputs", "output", "trigger");
                case "mappedSum" -> {
                    keys(rule, "operation", "inputs", "output", "trigger", "values");
                    integers(rule.get("values"));
                }
                case "bands" -> {
                    keys(rule, "operation", "inputs", "output", "trigger", "values", "minimums", "whenChecked", "otherwise");
                    var lower = integers(rule.get("minimums"));
                    require(inputs.size() == 1 && lower.getFirst() == 0 && integers(rule.get("values")).size() == lower.size());
                    for (int i = 1; i < lower.size(); i++) require(lower.get(i) > lower.get(i - 1));
                    require(rule.has("otherwise") == rule.has("whenChecked"));
                    if (rule.has("whenChecked")) {
                        integer(rule, "otherwise");
                        var check = fields.get(label(rule, "whenChecked"));
                        require(check != null && check.kind() == Kind.CHECKBOX && check.page() == field.page());
                        watched.addAll(grouped.getOrDefault(check.key(), Set.of(check.key())));
                    }
                }
                default -> throw new IllegalArgumentException("Unknown calculation");
            }
            if (!rounding) consumed.addAll(watched);
            require(dependencies.putIfAbsent(output, Set.copyOf(watched)) == null);
        }
        require(consumed.stream().noneMatch(outputs::contains));
        if (workflow.has("guide")) verifyGuide(workflow.path("guide"), pageCount, resultPage);
    }

    private void verifyGuide(JsonNode guide, int count, int resultPage) {
        keys(guide, "intro", "label", "aids", "sections");
        label(guide, "label");
        require(integer(guide, "intro") == 1 && guide.path("aids").isArray()
                && !guide.path("aids").isEmpty() && guide.path("sections").isArray()
                && !guide.path("sections").isEmpty());
        var pages = new HashSet<Integer>();
        pages.add(1);
        for (var aid : guide.path("aids")) {
            keys(aid, "page", "width", "height", "title");
            label(aid, "title");
            int page = integer(aid, "page");
            require(page > 1 && page <= count && pages.add(page)
                    && fields.values().stream().noneMatch(field -> field.page() == page));
            for (var key : List.of("width", "height")) {
                int size = integer(aid, key);
                require(size >= 240 && size <= 2048);
            }
        }
        boolean hasResult = resultPage == 0;
        for (var section : guide.path("sections")) {
            keys(section, "label", "pages");
            label(section, "label");
            var sequence = integers(section.get("pages"));
            for (int i = 0; i < sequence.size(); i++) {
                int page = sequence.get(i);
                // The Previous and Next commands step within a contiguous section.
                require(page > 1 && page <= count && pages.add(page));
                if (i > 0) require(page == sequence.get(i - 1) + 1);
                if (page == resultPage) {
                    require(i > 0 && i + 1 == sequence.size());
                    hasResult = true;
                }
            }
        }
        require(pages.size() == count && hasResult);
    }

    Map<String, Object> context() {
        return context.isEmpty() ? Map.of() : Map.of("rehab", Map.copyOf(context));
    }

    Set<String> validate(RehabSnapshot baseline, LegacyFormValues candidate, String acknowledgement) {
        if (context.isEmpty()) {
            require(acknowledgement == null);
            return Set.of();
        }
        var changed = new HashSet<String>();
        for (var field : fields.values()) {
            String key = field.key();
            if (field.kind().flag()) {
                if (!Objects.equals(candidate.flags().get(key), baseline.values().flags().get(key))) changed.add(key);
                continue;
            }
            String value = candidate.columns().get(key);
            if (!Objects.equals(value, baseline.values().columns().get(key))) changed.add(key);
            if ((baseline.source() != 0 && !changed.contains(key)) || blank(value)) continue;
            if (lengths.containsKey(key)) require(value.codePointCount(0, value.length()) <= lengths.get(key));
            if (numbers.containsKey(key)) {
                BigDecimal number = decimal(value);
                if ("integer".equals(numbers.get(key))) {
                    if (number.stripTrailingZeros().scale() > 0
                            || number.compareTo(BigDecimal.valueOf(Integer.MIN_VALUE)) < 0
                            || number.compareTo(BigDecimal.valueOf(Integer.MAX_VALUE)) > 0) {
                        throw new IllegalArgumentException("Expected a whole number");
                    }
                } else require(BigDecimal.valueOf(number.doubleValue()).compareTo(number) == 0);
            }
        }
        var confirmations = new TreeSet<String>();
        for (var range : workflow.path("ranges")) {
            for (var name : range.path("fields")) {
                String key = name.textValue();
                var raw = candidate.columns().get(key);
                if (!changed.contains(key) || blank(raw)) continue;
                var number = decimal(raw);
                require(number.compareTo(BigDecimal.valueOf(range.get("minimum").intValue())) >= 0);
                if (number.compareTo(BigDecimal.valueOf(range.get("maximum").intValue())) > 0) {
                    require(range.has("confirmation"));
                    confirmations.add(key);
                }
            }
        }
        require(Objects.equals(acknowledgement, confirmations.isEmpty() ? null : String.join(",", confirmations)));
        for (var rule : workflow.path("calculations")) {
            if (rule.has("transient")) continue;
            String key = rule.get("output").textValue();
            boolean edited = dependencies.get(key).stream().anyMatch(changed::contains);
            if (!edited && !changed.contains(key)) continue;
            require(edited);
            // A legacy record may have a non-Boolean byte or multiple checked
            // members in a choice. Preserve them on unrelated edits. Never use
            // unresolved selections to derive a replacement clinical score.
            var selected = new HashSet<String>();
            for (String input : dependencies.get(key)) {
                if (baseline.nonstandard().containsKey(input)) require(changed.contains(input));
                var group = fields.get(input).group();
                if (group != null && Boolean.TRUE.equals(candidate.flags().get(input))) require(selected.add(group));
            }
            String posted = candidate.columns().get(key);
            String expected = calculate(rule, candidate);
            require(expected.equals(posted == null ? "" : posted));
        }
        return Set.copyOf(outputs);
    }

    private static String calculate(JsonNode rule, LegacyFormValues candidate) {
        var inputs = rule.get("inputs");
        String operation = rule.get("operation").textValue();
        if ("bands".equals(operation) && rule.has("whenChecked")
                && !Boolean.TRUE.equals(candidate.flags().get(rule.get("whenChecked").textValue()))) {
            return rule.get("otherwise").asText();
        }
        if ("countChecked".equals(operation)) {
            return Long.toString(inputs.valueStream().filter(key -> Boolean.TRUE.equals(candidate.flags().get(key.textValue()))).count());
        }
        var values = rule.get("values");
        int missing = 0;
        BigDecimal sum = BigDecimal.ZERO;
        for (var key : inputs) {
            String raw = candidate.columns().get(key.textValue());
            if (blank(raw)) {
                missing++;
                continue;
            }
            var number = decimal(raw);
            if ("mappedSum".equals(operation)) {
                require(number.signum() >= 0 && number.stripTrailingZeros().scale() <= 0
                        && number.compareTo(BigDecimal.valueOf(values.size())) < 0);
                number = BigDecimal.valueOf(values.get(number.intValue()).intValue());
            }
            sum = sum.add(number);
        }
        return switch (operation) {
            case "mean" -> {
                if (missing > rule.get("maximumMissing").intValue()) yield "";
                var mean = sum.divide(BigDecimal.valueOf(inputs.size()), rule.get("digits").intValue(), RoundingMode.HALF_UP);
                yield (rule.has("sourceMissingMarker") ? mean : mean.stripTrailingZeros()).toPlainString();
            }
            case "round" -> missing > 0 ? "" : sum.setScale(0, RoundingMode.HALF_UP).toPlainString();
            case "mappedSum" -> sum.toPlainString();
            case "bands" -> {
                require(sum.signum() >= 0);
                int band = 0;
                var minimums = rule.get("minimums");
                while (band + 1 < minimums.size()
                        && sum.compareTo(BigDecimal.valueOf(minimums.get(band + 1).intValue())) >= 0) band++;
                yield values.get(band).asText();
            }
            default -> throw new IllegalArgumentException("Unknown operation");
        };
    }

    private boolean numeric(String key) {
        Field field = fields.get(key);
        return field != null && field.kind() == Kind.TEXT && field.semantics().valueType() == ValueType.DECIMAL;
    }

    private static BigDecimal decimal(String value) {
        if (value == null || !FieldValueRules.number(value)) {
            throw new IllegalArgumentException("Expected a finite decimal");
        }
        // The validator and browser both allow surrounding non-breaking spaces.
        return new BigDecimal(SPACE.matcher(value).replaceAll(""));
    }

    private static boolean blank(String value) {
        return value == null || value.isEmpty();
    }

    private static String label(JsonNode node, String name) {
        var text = node.path(name).textValue();
        require(text != null && !text.isBlank() && text.length() <= 256 && text.chars().noneMatch(Character::isISOControl));
        return text;
    }

    private static int integer(JsonNode node, String key) {
        require(node.path(key).isInt());
        return node.get(key).intValue();
    }

    private static List<Integer> integers(JsonNode list) {
        require(list != null && list.isArray() && !list.isEmpty() && list.size() <= 512);
        return list.valueStream().map(node -> {
            require(node.isInt() && node.intValue() >= 0 && node.intValue() <= 10000);
            return node.intValue();
        }).toList();
    }

    private static List<String> names(JsonNode node, String key) {
        JsonNode array = node.path(key);
        require(array.isArray() && !array.isEmpty() && array.size() <= 512);
        var values = array.valueStream().map(item -> {
            require(item.isTextual() && !item.textValue().isBlank());
            return item.textValue();
        }).toList();
        require(values.stream().distinct().count() == values.size());
        return values;
    }

    private static void keys(JsonNode node, String... names) {
        var allowed = Set.of(names);
        require(node.isObject() && node.propertyStream().allMatch(entry -> allowed.contains(entry.getKey())));
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid questionnaire calculation or range");
    }
}
