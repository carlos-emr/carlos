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
import io.github.carlos_emr.carlos.form.FrmBCAR2020Record;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/** A display key is unique across all screens. Its legacy coordinate can be shared or page-local. */
record BcarLayout(Map<String, Binding> bindings, Map<Integer, List<List<String>>> groups,
                  BcarWorkflow workflow) {
    private static final String PAGES = "pages";

    static final String COPY = "biologicalFatherSameCheck";
    private static final Set<String> CHART = Set.of(
            "t_patientSurname", "t_patientGivenName", "t_patientHIN", "t_patientDOB");
    private static final List<Integer> CONTROLS = List.of(349, 306, 369, 52, 52, 16);
    record Coordinate(int page, String name) {}
    record Binding(Field field, Coordinate coordinate) {
        String name() { return coordinate.name(); }

        // The native field name determines storage even when two screens use different widgets.
        boolean longText() { return name().startsWith("mt_"); }
    }

    static BcarLayout read(FormBindings fields, JsonNode workflow) throws IOException {
        if (!"bc-ar-2020".equals(fields.id()) || workflow == null || !workflow.path(PAGES).isArray()
                || workflow.path(PAGES).size() != CONTROLS.size()) {
            throw new IOException("Wrong BC-AR edition or missing page mapping");
        }
        var pending = new HashMap<String, Field>();
        fields.fields().forEach(field -> pending.put(field.key(), field));
        var result = new LinkedHashMap<String, Binding>();
        var groups = new HashMap<Integer, List<List<String>>>();
        int page = 0;
        for (var screen : workflow.path(PAGES)) {
            page++;
            readControls(screen, page, pending, result);
            groups.put(page, exclusiveGroups(screen.path("exclusiveGroups"), result, page));
        }
        if (!pending.isEmpty()) throw new IOException("Unmapped BC-AR fields");
        return new BcarLayout(Map.copyOf(result), Map.copyOf(groups), BcarWorkflow.read(workflow, result));
    }

    private static void readControls(JsonNode screen, int page, Map<String, Field> pending,
                                     Map<String, Binding> result) throws IOException {
        var controls = screen.path("controls");
        if (!controls.isArray() || controls.size() != CONTROLS.get(page - 1)) {
            throw new IOException("Incomplete BC-AR controls");
        }
        var names = new HashSet<String>();
        for (var control : controls) {
            var name = control.path("name").asText("");
            var key = control.path("key").asText("");
            Field field = pending.remove(key);
            if (field == null || field.page() != page || !validName(name, field)
                    || !field.kind().name().toLowerCase(Locale.ROOT).equals(control.path("type").asText())
                    || field.readOnly() != CHART.contains(name) || !names.add(name) && !field.readOnly()) {
                throw new IOException("Ambiguous or unauthorized BC-AR binding");
            }
            var coordinate = new Coordinate(FrmBCAR2020Record.isGlobalFieldName(name) ? 0 : page, name);
            result.put(key, new Binding(field, coordinate));
        }
        if (names.contains(COPY) && !(names.contains("t_partnerName") && names.contains("t_biologicalFatherName"))) {
            throw new IOException("Missing BC-AR copy fields on the same screen");
        }
    }

    private static boolean validName(String name, Field field) {
        if (!field.key().equals(name) && !(field.key().startsWith(name + "_")
                && field.key().substring(name.length()).matches("_[2346]"))) return false;
        return switch (field.kind()) {
            case CHECKBOX -> name.startsWith("c_") || name.equals(COPY);
            case SELECT -> name.startsWith("s_");
            case TEXT, TEXTAREA -> name.startsWith("t_") || name.startsWith("d_") || name.startsWith("mt_att");
            case RADIO -> false;
        };
    }

    private static List<List<String>> exclusiveGroups(JsonNode definitions, Map<String, Binding> fields,
                                                       int page) throws IOException {
        if (!definitions.isArray()) throw new IOException("Missing BC-AR option rules");
        var result = new ArrayList<List<String>>();
        for (var group : definitions) {
            if (!group.isArray() || group.size() < 2) throw new IOException("Invalid BC-AR choice");
            var keys = new ArrayList<String>();
            for (var member : group) {
                String key = member.asText("");
                Binding binding = fields.get(key);
                if (binding == null || binding.field().kind() != Kind.CHECKBOX
                        || binding.field().page() != page || keys.contains(key)) {
                    throw new IOException("Invalid BC-AR choice binding");
                }
                keys.add(key);
            }
            result.add(List.copyOf(keys));
        }
        return List.copyOf(result);
    }

    /** Writable names are unique per screen. The same name on another screen may have a different key. */
    String displayKey(int page, String name) {
        return bindings.values().stream().filter(b -> b.field().page() == page && b.name().equals(name))
                .map(b -> b.field().key()).findFirst().orElseThrow();
    }

    Map<String, Object> context(int page) {
        var result = new HashMap<>(workflow.screens().get(page));
        result.put("pageNumber", page);
        result.put("pageLabels", workflow.labels());
        var print = new HashMap<String, Object>(workflow.dialog());
        print.put("pageKeys", IntStream.rangeClosed(1, workflow.labels().size())
                .mapToObj(n -> "printPg" + n).toList());
        print.put("submitMethod", "print");
        result.put("printDialog", Map.copyOf(print));
        result.put("printUrl", "/form/BCAR2020");
        result.put("printPages", true);
        result.put("exclusiveGroups", groups.get(page));
        result.put("storageDateRange", Map.of("minYear", 1900, "maxYear", 9900));
        result.put("dateKeys", matching(page, "d_"));
        return Map.copyOf(result);
    }

    private List<String> matching(int page, String prefix) {
        return bindings.values().stream().filter(b -> b.field().page() == page && b.name().startsWith(prefix))
                .map(b -> b.field().key()).sorted().toList();
    }
}
