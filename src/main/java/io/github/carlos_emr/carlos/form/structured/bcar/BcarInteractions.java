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
package io.github.carlos_emr.carlos.form.structured.bcar;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.bcar.BcarLayout.Binding;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;

import java.io.IOException;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Closed set of client actions. No source code, selectors, formulas or URLs come from the package. */
record BcarInteractions(Map<String, Binding> fields, int page) {
    private static final String TARGET = "target";
    private static final String LABEL = "label";
    private static final String MULTI_SELECT = "multiSelect";
    private static final String DEPENDENCIES = "dependencies";

    // Match the browser's String.trim(), including non-breaking spaces and the byte order mark.
    private static final Pattern EDGE_SPACE = Pattern.compile("(?:^[\\s\\p{Z}\\uFEFF])|(?:[\\s\\p{Z}\\uFEFF]$)");

    void project(JsonNode screen, Map<String, Object> context) throws IOException {
        var targets = new HashSet<String>();
        for (var item : entries(screen, "calculations")) {
            verifyCalculation(item, targets);
        }
        for (var group : entries(screen, "bulkChoices")) {
            check(group.size() == 3);
            text(group, LABEL);
            var members = flags(group.path("keys"));
            check(members.contains(text(group, "before")));
        }
        if (screen.has(MULTI_SELECT)) {
            verifyMultiSelect(screen.path(MULTI_SELECT));
        }
        targets.clear();
        for (var rule : entries(screen, DEPENDENCIES)) {
            var target = text(rule, TARGET);
            check(rule.size() == 3 && targets.add(target) && (editable(target, Kind.CHECKBOX)
                    || editable(target, Kind.TEXT) || editable(target, Kind.TEXTAREA)));
            var on = flags(rule.path("all"));
            var off = flags(rule.path("none"));
            check(!on.contains(target) && !off.contains(target) && !(on.isEmpty() && off.isEmpty()));
            check(on.stream().noneMatch(off::contains));
        }
        for (var key : Set.of("calculations", "bulkChoices", MULTI_SELECT, DEPENDENCIES)) {
            if (screen.has(key)) context.put(key, screen.get(key).deepCopy());
        }
    }

    private void verifyCalculation(JsonNode item, Set<String> targets) throws IOException {
        String target = text(item, TARGET);
        check(targets.add(target) && editable(target, Kind.TEXT));
        String operation = text(item, "operation");
        var inputs = item.path("inputs");
        check(inputs.isArray());
        for (var input : inputs) {
            var field = fields.get(input.asText());
            check(input.isTextual() && field != null && field.field().kind() == Kind.TEXT);
            // Only the age-at-EDD shortcut reads a global value displayed on another screen.
            check(field.field().page() == page || operation.equals("ageInYears") && field.coordinate().page() == 0);
        }
        switch (operation) {
            case "bmi", "ageInYears" -> check(item.size() == 3 && inputs.size() == 2);
            case "gestationalAge", "addDays" -> check(item.size() == 4 && item.path("days").isInt()
                    && item.path("days").intValue() == 280
                    && inputs.size() == (operation.equals("addDays") ? 1 : 2));
            case "setText" -> {
                check(item.size() == 5 && inputs.isEmpty()
                        && text(item, "text").length() <= fields.get(target).field().semantics().maxLength());
                text(item, "prompt");
            }
            default -> throw new IOException("Unsupported BC-AR calculation");
        }
    }

    private void verifyMultiSelect(JsonNode select) throws IOException {
        check(select.size() == 3 && editable(text(select, "key"), Kind.TEXTAREA));
        text(select, LABEL);
        var options = new HashSet<String>();
        for (var option : entries(select, "options")) {
            var value = text(option, "value");
            check(option.size() == 3 && !EDGE_SPACE.matcher(value).find() && !value.contains(",")
                    && options.add(value)
                    && option.path("hint").isTextual() && option.path("hint").textValue().length() <= 256);
            text(option, LABEL);
        }
        check(!options.isEmpty());
    }

    /** Historical contradictions survive untouched. Reassess a rule only when its inputs or output change. */
    static void validateChoices(Map<String, Object> context, Map<String, Boolean> flags,
                                Map<String, String> columns, Map<String, String> patch) {
        if (!(context.get(DEPENDENCIES) instanceof JsonNode dependencies)) return;
        for (var rule : dependencies) {
            String key = rule.path(TARGET).textValue();
            boolean changed = patch.containsKey(key);
            boolean enabled = true;
            for (var controller : rule.path("all")) {
                changed |= patch.containsKey(controller.textValue());
                enabled &= Boolean.TRUE.equals(flags.get(controller.textValue()));
            }
            for (var controller : rule.path("none")) {
                changed |= patch.containsKey(controller.textValue());
                enabled &= !Boolean.TRUE.equals(flags.get(controller.textValue()));
            }
            if (changed && !enabled && (Boolean.TRUE.equals(flags.get(key))
                    || !patch.getOrDefault(key, columns.getOrDefault(key, "")).isEmpty())) {
                throw new IllegalArgumentException("BC-AR answer conflicts with the selection");
            }
        }
    }

    private Set<String> flags(JsonNode keys) throws IOException {
        check(keys.isArray());
        var result = new HashSet<String>();
        for (var key : keys) check(key.isTextual() && editable(key.asText(), Kind.CHECKBOX) && result.add(key.asText()));
        return result;
    }

    private boolean editable(String key, Kind kind) {
        var binding = fields.get(key);
        return binding != null && binding.field().page() == page && !binding.field().readOnly()
                && binding.field().kind() == kind;
    }

    private static JsonNode entries(JsonNode node, String key) throws IOException {
        check(!node.has(key) || node.get(key).isArray());
        return node.path(key);
    }

    private static String text(JsonNode node, String key) throws IOException {
        var value = node.path(key);
        check(value.isTextual() && !value.textValue().isBlank() && value.textValue().length() <= 256);
        return value.textValue();
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid BC-AR interaction");
    }
}
