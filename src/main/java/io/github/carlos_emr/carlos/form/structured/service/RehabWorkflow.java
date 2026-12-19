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
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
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
    private static final String PAGES = "pages";
    private static final String LABEL = "label";
    private static final String GUIDE = "guide";
    private static final String STEP_LABELS = "stepLabels";
    private static final String PREVIOUS = "previous";
    private static final String RESULT_PAGE = "resultPage";
    private static final String SECTIONS = "sections";
    private static final String RANGE_FIELDS = "fields";
    private static final String TRANSIENT_FIELDS = "transient";
    private static final String RANGES = "ranges";
    private static final String CONFIRMATION = "confirmation";
    private static final String TRIGGER = "trigger";
    private static final String MINIMUM = "minimum";
    private static final String MAXIMUM = "maximum";
    private static final String CALCULATIONS = "calculations";
    private static final String OUTPUT = "output";
    private static final String OPERATION = "operation";
    private static final String INPUTS = "inputs";
    private static final String ROUND = "round";
    private static final String COUNT_CHECKED = "countChecked";
    private static final String DIGITS = "digits";
    private static final String MAXIMUM_MISSING = "maximumMissing";
    private static final String SOURCE_MISSING_MARKER = "sourceMissingMarker";
    private static final String MAPPED_SUM = "mappedSum";
    private static final String VALUES = "values";
    private static final String BANDS = "bands";
    private static final String WHEN_CHECKED = "whenChecked";
    private static final String MINIMUMS = "minimums";
    private static final String OTHERWISE = "otherwise";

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
            var declared = compiled.workflow.path(PAGES);
            var actual = FormBindingParser.parse(definition.json().getBytes(StandardCharsets.UTF_8)).path(PAGES);
            require(actual.isArray() && declared.isArray() && actual.size() == declared.size());
            for (int page = 0; page < actual.size(); page++) {
                require(declared.get(page).equals(actual.get(page).path(LABEL)));
            }
            for (var rule : compiled.workflow.path(CALCULATIONS)) {
                if (!rule.has(TRANSIENT_FIELDS)) continue;
                var result = actual.get(rule.get(RESULT_PAGE).intValue() - 1);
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
        readContext();
        if (context.isEmpty()) return;
        for (Field field : definition.bindings().fields()) fields.put(field.key(), field);
        require(!fields.containsKey("confirmedRanges"));
        var type = RehabAdapter.type(definition);
        readStorageLimits(type);
        int pageCount = workflow.path(PAGES).size();
        var grouped = new HashMap<String, Set<String>>();
        for (var group : definition.bindings().groups()) for (String key : group) grouped.put(key, group);
        verifyRanges();
        int resultPage = verifyCalculations(type, grouped, pageCount);
        if (workflow.has(GUIDE)) verifyGuide(workflow.path(GUIDE), pageCount, resultPage);
    }

    private void readContext() {
        for (String key : List.of(RANGES, CALCULATIONS)) {
            if (!workflow.has(key)) continue;
            JsonNode nodes = workflow.path(key);
            require(nodes.isArray() && nodes.size() <= 128);
            if (!nodes.isEmpty()) context.put(key, nodes);
        }
        if (workflow.has(GUIDE)) context.put(GUIDE, workflow.get(GUIDE));
        if (workflow.has(STEP_LABELS)) {
            readStepLabels();
        }
    }

    private void readStepLabels() {
        var steps = workflow.path(STEP_LABELS);
        require(steps.isArray() && steps.size() == workflow.path(PAGES).size());
        for (var step : steps) {
            keys(step, PREVIOUS, "next");
            if (step.has(PREVIOUS)) label(step, PREVIOUS);
            if (step.has("next")) label(step, "next");
        }
        context.put(STEP_LABELS, steps);
    }

    private void readStorageLimits(RehabStudyFormType<?> type) {
        // MySQL int(N) denotes display width. Decimal input to these fields
        // would otherwise be silently rounded by the native database.
        for (var property : type.entity().getDeclaredFields()) {
            Column column = property.getAnnotation(Column.class);
            if (column == null || !fields.containsKey(column.name())) continue;
            String sql = column.columnDefinition();
            if (sql.startsWith("int(")) numbers.put(column.name(), "integer");
            if (sql.equals("double")) numbers.put(column.name(), "double");
            if (sql.matches("varchar\\(\\d+\\)"))
                lengths.put(column.name(), Integer.parseInt(sql.substring(8, sql.length() - 1)));
        }
        if (!numbers.isEmpty()) context.put("numbers", Map.copyOf(numbers));
        if (!lengths.isEmpty()) context.put("lengths", Map.copyOf(lengths));
    }

    private void verifyRanges() {
        var ranged = new HashSet<String>();
        for (var range : workflow.path(RANGES)) {
            keys(range, MINIMUM, MAXIMUM, RANGE_FIELDS, TRIGGER, CONFIRMATION);
            require(integer(range, MINIMUM) <= integer(range, MAXIMUM));
            if (range.has(TRIGGER)) require("forward".equals(range.path(TRIGGER).textValue()));
            if (range.has(CONFIRMATION)) label(range, CONFIRMATION);
            for (String key : names(range, RANGE_FIELDS)) {
                require(ranged.add(key) && numeric(key));
                if (range.has(CONFIRMATION)) require(!fields.get(key).readOnly());
            }
        }
    }

    private int verifyCalculations(RehabStudyFormType<?> type, Map<String, Set<String>> grouped, int pageCount) {
        Set<String> consumed = new HashSet<>();
        int resultPage = 0;
        for (var rule : workflow.path(CALCULATIONS)) {
            String output = label(rule, OUTPUT);
            String operation = label(rule, OPERATION);
            String trigger = label(rule, TRIGGER);
            var inputs = names(rule, INPUTS);
            if ("weightedSum".equals(operation)) {
                resultPage = verifyWeightedSum(rule, trigger, output, inputs, grouped, resultPage, pageCount);
                continue;
            }
            Field field = fields.get(output);
            require(field != null && field.kind() == Kind.TEXT && outputs.add(output)
                    && !RehabSnapshot.immutable(type, output));
            boolean rounding = ROUND.equals(operation);
            require(field.readOnly() != rounding && ("change".equals(trigger)
                    || COUNT_CHECKED.equals(operation) && "click".equals(trigger)));
            var watched = dependenciesFor(field, operation, inputs, grouped);
            verifyCalculation(rule, operation, inputs, field, output, grouped, watched);
            if (!rounding) consumed.addAll(watched);
            require(dependencies.putIfAbsent(output, Set.copyOf(watched)) == null);
        }
        require(consumed.stream().noneMatch(outputs::contains));
        return resultPage;
    }

    private int verifyWeightedSum(JsonNode rule, String trigger, String output, List<String> inputs,
                                  Map<String, Set<String>> grouped, int resultPage, int pageCount) {
        keys(rule, OPERATION, INPUTS, OUTPUT, TRIGGER, TRANSIENT_FIELDS, "weights", LABEL, RESULT_PAGE);
        int page = integer(rule, RESULT_PAGE);
        require("button".equals(trigger) && rule.path(TRANSIENT_FIELDS).isBoolean()
                && rule.path(TRANSIENT_FIELDS).booleanValue() && !fields.containsKey(output)
                && resultPage == 0 && page > 0 && page <= pageCount && workflow.has(GUIDE)
                && fields.values().stream().noneMatch(field -> field.page() == page));
        label(rule, LABEL);
        require(integers(rule.get("weights")).size() == inputs.size());
        for (var key : inputs) require(grouped.containsKey(key) && inputs.containsAll(grouped.get(key)));
        require(dependencies.putIfAbsent(output, Set.copyOf(inputs)) == null);
        return page;
    }

    private Set<String> dependenciesFor(Field field, String operation, List<String> inputs, Map<String, Set<String>> grouped) {
        Set<String> watched = new HashSet<>();
        for (var key : inputs) {
            Field input = fields.get(key);
            require(input != null && !input.readOnly() && input.page() == field.page());
            require(COUNT_CHECKED.equals(operation) ? input.kind() == Kind.CHECKBOX : numeric(key));
            watched.addAll(grouped.getOrDefault(key, Set.of(key)));
        }
        return watched;
    }

    private void verifyCalculation(JsonNode rule, String operation, List<String> inputs, Field field, String output,
                                   Map<String, Set<String>> grouped, Set<String> watched) {
        switch (operation) {
            case "mean" -> {
                keys(rule, OPERATION, INPUTS, OUTPUT, TRIGGER, "divisor", DIGITS, MAXIMUM_MISSING,
                        "missingValue", SOURCE_MISSING_MARKER);
                require(integer(rule, "divisor") == inputs.size() && integer(rule, DIGITS) == 2);
                require(integer(rule, MAXIMUM_MISSING) >= 0 && integer(rule, MAXIMUM_MISSING) < inputs.size());
                require("blank".equals(rule.path("missingValue").textValue()));
                if (rule.has(SOURCE_MISSING_MARKER)) label(rule, SOURCE_MISSING_MARKER);
            }
            case ROUND -> {
                keys(rule, OPERATION, INPUTS, OUTPUT, TRIGGER, DIGITS);
                require(inputs.equals(List.of(output)) && integer(rule, DIGITS) == 0);
            }
            case COUNT_CHECKED -> keys(rule, OPERATION, INPUTS, OUTPUT, TRIGGER);
            case MAPPED_SUM -> {
                keys(rule, OPERATION, INPUTS, OUTPUT, TRIGGER, VALUES);
                integers(rule.get(VALUES));
            }
            case BANDS -> verifyBands(rule, inputs, field, grouped, watched);
            default -> throw new IllegalArgumentException("Unknown calculation");
        }
    }

    private void verifyBands(JsonNode rule, List<String> inputs, Field field,
                             Map<String, Set<String>> grouped, Set<String> watched) {
        keys(rule, OPERATION, INPUTS, OUTPUT, TRIGGER, VALUES, MINIMUMS, WHEN_CHECKED, OTHERWISE);
        var lower = integers(rule.get(MINIMUMS));
        require(inputs.size() == 1 && lower.getFirst() == 0 && integers(rule.get(VALUES)).size() == lower.size());
        for (int i = 1; i < lower.size(); i++) require(lower.get(i) > lower.get(i - 1));
        require(rule.has(OTHERWISE) == rule.has(WHEN_CHECKED));
        if (rule.has(WHEN_CHECKED)) {
            integer(rule, OTHERWISE);
            var check = fields.get(label(rule, WHEN_CHECKED));
            require(check != null && check.kind() == Kind.CHECKBOX && check.page() == field.page());
            watched.addAll(grouped.getOrDefault(check.key(), Set.of(check.key())));
        }
    }

    private void verifyGuide(JsonNode guide, int count, int resultPage) {
        keys(guide, "intro", LABEL, "aids", SECTIONS);
        label(guide, LABEL);
        require(integer(guide, "intro") == 1 && guide.path("aids").isArray()
                && !guide.path("aids").isEmpty() && guide.path(SECTIONS).isArray()
                && !guide.path(SECTIONS).isEmpty());
        var pages = new HashSet<Integer>();
        pages.add(1);
        verifyAids(guide, count, pages);
        boolean hasResult = resultPage == 0;
        for (var section : guide.path(SECTIONS)) {
            keys(section, LABEL, PAGES);
            label(section, LABEL);
            var sequence = integers(section.get(PAGES));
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

    private void verifyAids(JsonNode guide, int count, Set<Integer> pages) {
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
    }

    Map<String, Object> context() {
        return context.isEmpty() ? Map.of() : Map.of("rehab", Map.copyOf(context));
    }

    Set<String> validate(RehabSnapshot baseline, LegacyFormValues candidate, String acknowledgement) {
        if (context.isEmpty()) {
            require(acknowledgement == null);
            return Set.of();
        }
        var changed = changedFields(baseline, candidate);
        validateRanges(candidate, changed, acknowledgement);
        for (var rule : workflow.path(CALCULATIONS)) {
            if (!rule.has(TRANSIENT_FIELDS)) validateScore(rule, baseline, candidate, changed);
        }
        return Set.copyOf(outputs);
    }

    private Set<String> changedFields(RehabSnapshot baseline, LegacyFormValues candidate) {
        var changed = new HashSet<String>();
        for (var field : fields.values()) {
            String key = field.key();
            if (field.kind().flag()) {
                if (!Objects.equals(candidate.flags().get(key), baseline.values().flags().get(key))) changed.add(key);
            } else {
                checkText(baseline, candidate, changed, key);
            }
        }
        return changed;
    }

    private void checkText(RehabSnapshot baseline, LegacyFormValues candidate, Set<String> changed, String key) {
        String value = candidate.columns().get(key);
        if (!Objects.equals(value, baseline.values().columns().get(key))) changed.add(key);
        if ((baseline.source() != 0 && !changed.contains(key)) || blank(value)) return;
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

    private void validateRanges(LegacyFormValues candidate, Set<String> changed, String acknowledgement) {
        var confirmations = new TreeSet<String>();
        for (var range : workflow.path(RANGES)) {
            for (var name : range.path(RANGE_FIELDS)) {
                String key = name.textValue();
                var raw = candidate.columns().get(key);
                if (!changed.contains(key) || blank(raw)) continue;
                var number = decimal(raw);
                require(number.compareTo(BigDecimal.valueOf(range.get(MINIMUM).intValue())) >= 0);
                if (number.compareTo(BigDecimal.valueOf(range.get(MAXIMUM).intValue())) > 0) {
                    require(range.has(CONFIRMATION));
                    confirmations.add(key);
                }
            }
        }
        require(Objects.equals(acknowledgement, confirmations.isEmpty() ? null : String.join(",", confirmations)));
    }

    private void validateScore(JsonNode rule, RehabSnapshot baseline, LegacyFormValues candidate, Set<String> changed) {
        String key = rule.get(OUTPUT).textValue();
        boolean edited = dependencies.get(key).stream().anyMatch(changed::contains);
        if (!edited && !changed.contains(key)) return;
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

    private static String calculate(JsonNode rule, LegacyFormValues candidate) {
        var inputs = rule.get(INPUTS);
        String operation = rule.get(OPERATION).textValue();
        if (BANDS.equals(operation) && rule.has(WHEN_CHECKED)
                && !Boolean.TRUE.equals(candidate.flags().get(rule.get(WHEN_CHECKED).textValue()))) {
            return rule.get(OTHERWISE).asText();
        }
        if (COUNT_CHECKED.equals(operation)) {
            return Long.toString(inputs.valueStream().filter(key -> Boolean.TRUE.equals(candidate.flags().get(key.textValue()))).count());
        }
        var values = rule.get(VALUES);
        int missing = 0;
        BigDecimal sum = BigDecimal.ZERO;
        for (var key : inputs) {
            String raw = candidate.columns().get(key.textValue());
            if (blank(raw)) {
                missing++;
                continue;
            }
            var number = decimal(raw);
            if (MAPPED_SUM.equals(operation)) {
                require(number.signum() >= 0 && number.stripTrailingZeros().scale() <= 0
                        && number.compareTo(BigDecimal.valueOf(values.size())) < 0);
                number = BigDecimal.valueOf(values.get(number.intValue()).intValue());
            }
            sum = sum.add(number);
        }
        return switch (operation) {
            case "mean" -> {
                if (missing > rule.get(MAXIMUM_MISSING).intValue()) yield "";
                var mean = sum.divide(BigDecimal.valueOf(inputs.size()), rule.get(DIGITS).intValue(), RoundingMode.HALF_UP);
                yield (rule.has(SOURCE_MISSING_MARKER) ? mean : mean.stripTrailingZeros()).toPlainString();
            }
            case ROUND -> missing > 0 ? "" : sum.setScale(0, RoundingMode.HALF_UP).toPlainString();
            case MAPPED_SUM -> sum.toPlainString();
            case BANDS -> {
                require(sum.signum() >= 0);
                int band = 0;
                var minimums = rule.get(MINIMUMS);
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
