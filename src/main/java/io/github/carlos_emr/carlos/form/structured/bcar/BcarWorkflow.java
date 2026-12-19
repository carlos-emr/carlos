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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Validated behavior declarations from the installed release. Endpoints and supported operations stay in CARLOS. */
record BcarWorkflow(List<String> labels, Map<String, String> dialog, Map<String, String> defaults,
                    Map<Integer, Map<String, Object>> screens, Map<String, List<Import>> imports) {
    private static final String PAGE_LABELS = "pageLabels";
    private static final String PRINT_DIALOG = "printDialog";

    record Import(String label, String code, String method) {}

    static BcarWorkflow read(JsonNode data, Map<String, Binding> fields) throws IOException {
        var labels = new ArrayList<String>();
        var dialog = new HashMap<String, String>();
        var defaults = new HashMap<String, String>();
        boolean original = !data.has(PAGE_LABELS) && !data.has(PRINT_DIALOG) && !data.has("defaults");
        if (original) {
            readOriginal(data, fields, labels, dialog, defaults);
        } else {
            for (var item : data.path(PAGE_LABELS)) labels.add(label(item));
            check(labels.size() == 6 && data.path(PAGE_LABELS).isArray());
            for (var key : List.of("title", "reminder", "selectAll")) {
                dialog.put(key, label(data.path(PRINT_DIALOG).path(key)));
            }
        }
        readDefaults(data, fields, defaults);
        var screens = new HashMap<Integer, Map<String, Object>>();
        var imports = new HashMap<String, List<Import>>();
        int page = 0;
        for (var screen : data.path("pages")) {
            page++;
            var context = new HashMap<String, Object>();
            readMeasurements(screen, fields, page, context);
            readCopies(screen, fields, page, context);
            readDependencies(screen, fields, page, context);
            readImports(screen, fields, page, imports);
            new BcarInteractions(fields, page).project(screen, context);
            screens.put(page, Map.copyOf(context));
        }
        return new BcarWorkflow(List.copyOf(labels), Map.copyOf(dialog), Map.copyOf(defaults),
                Map.copyOf(screens), Map.copyOf(imports));
    }

    private static void readOriginal(JsonNode data, Map<String, Binding> fields, List<String> labels,
                                     Map<String, String> dialog, Map<String, String> defaults) throws IOException {
        // The first approved workflow stored the labels and choices on the first screen.
        // Project those declarations directly from the verified archive, never from today's release.
        var first = data.path("pages").path(0);
        var options = new HashMap<String, String>();
        for (var choice : first.path("transientControls")) {
            var id = choice.path("id").asText("");
            if (id.startsWith("print_")) options.put(id, label(choice.path("label")));
        }
        for (var id : List.of("print_pr1", "print_pr2", "print_pr3", "print_pr4", "print_pr5", "print_att")) {
            check(options.containsKey(id));
            labels.add(options.get(id));
        }
        for (var key : List.of("title", "reminder")) {
            dialog.put(key, label(first.path(PRINT_DIALOG).path(key)));
        }
        check(options.containsKey("print_all"));
        dialog.put("selectAll", options.get("print_all"));
        fields.forEach((key, binding) -> {
            if (binding.field().kind() == Kind.SELECT && binding.field().optionValues().contains("UN")) {
                defaults.put(key, "UN");
            }
        });
    }

    private static void readDefaults(JsonNode data, Map<String, Binding> fields, Map<String, String> defaults)
            throws IOException {
        for (var entry : data.path("defaults").properties()) {
            var target = fields.get(entry.getKey());
            var value = label(entry.getValue());
            check(target != null && target.field().kind() == Kind.SELECT && target.field().optionValues().contains(value));
            defaults.put(entry.getKey(), value);
        }
    }

    private static void readMeasurements(JsonNode screen, Map<String, Binding> fields, int page,
                                         Map<String, Object> context) throws IOException {
        var weights = new ArrayList<String>();
        for (var key : screen.path("toKilograms")) {
            check(is(fields, key.asText(), page, Kind.TEXT));
            weights.add(key.asText());
        }
        context.put("toKilograms", List.copyOf(weights));
        var measurements = new HashMap<String, String>();
        for (var entry : screen.path("measurements").properties()) {
            String type = entry.getValue().asText();
            check(page == 1 && is(fields, entry.getKey(), page, Kind.TEXT)
                    && Set.of("BP", "HR", "HT", "WT").contains(type));
            measurements.put(entry.getKey(), type);
        }
        if (!measurements.isEmpty()) context.put("measurements", Map.copyOf(measurements));
    }

    private static void readCopies(JsonNode screen, Map<String, Binding> fields, int page,
                                   Map<String, Object> context) throws IOException {
        var copies = new HashMap<String, Map<String, String>>();
        for (var entry : screen.path("copyFields").properties()) {
            check(is(fields, entry.getKey(), page, Kind.CHECKBOX));
            var mapping = new HashMap<String, String>();
            for (var pair : entry.getValue().properties()) {
                var target = pair.getValue().asText();
                check(!pair.getKey().equals(target) && is(fields, pair.getKey(), page, Kind.TEXT)
                        && is(fields, target, page, Kind.TEXT));
                mapping.put(pair.getKey(), target);
            }
            check(!mapping.isEmpty());
            copies.put(entry.getKey(), Map.copyOf(mapping));
        }
        if (!copies.isEmpty()) context.put("copyFields", Map.copyOf(copies));
    }

    private static void readDependencies(JsonNode screen, Map<String, Binding> fields, int page,
                                         Map<String, Object> context) throws IOException {
        var dependent = new HashMap<String, List<String>>();
        for (var entry : screen.path("dependentFields").properties()) {
            check(is(fields, entry.getKey(), page, Kind.CHECKBOX));
            var targets = new ArrayList<String>();
            for (var key : entry.getValue()) {
                check(is(fields, key.asText(), page, Kind.TEXTAREA));
                targets.add(key.asText());
            }
            check(!targets.isEmpty());
            dependent.put(entry.getKey(), List.copyOf(targets));
        }
        if (!dependent.isEmpty()) context.put("dependentFields", Map.copyOf(dependent));
    }

    private static void readImports(JsonNode screen, Map<String, Binding> fields, int page,
                                    Map<String, List<Import>> imports) throws IOException {
        for (var entry : screen.path("imports").properties()) {
            check(page == 6 && is(fields, entry.getKey(), page, Kind.TEXTAREA));
            var actions = new ArrayList<Import>();
            for (var button : entry.getValue()) {
                var code = button.path("code").asText("");
                var method = button.path("method").asText("");
                check(code.isEmpty() != method.isEmpty());
                if (method.isEmpty()) {
                    check(Set.of("OMeds", "SocHistory", "FamHistory", "MedHistory", "Concerns", "Reminders")
                            .contains(code));
                } else {
                    check(Set.of("fetchMedications", "fetchLongTermMedications", "fetchAllergies", "fetchRiskFactors")
                            .contains(method));
                }
                actions.add(new Import(label(button.path("label")), code, method));
            }
            check(!actions.isEmpty());
            imports.put(entry.getKey(), List.copyOf(actions));
        }
    }

    private static boolean is(Map<String, Binding> fields, String key, int page, Kind kind) {
        var field = fields.get(key);
        return field != null && field.field().page() == page && field.field().kind() == kind && !field.field().readOnly();
    }

    private static String label(JsonNode node) throws IOException {
        check(node.isTextual() && !node.textValue().isBlank() && node.textValue().length() <= 240);
        return node.textValue();
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Invalid BC-AR workflow");
    }
}
