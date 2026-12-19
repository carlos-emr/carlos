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
package io.github.carlos_emr.carlos.form.structured.specialized;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** BC WCB reports use the billing service and its WCB row, never the general chart-row writer. */
public final class WcbFormAdapter {
    private static final String CLINIC_INFO = "w_clinicinfo";
    private static final String PROBLEM = "w_problem";
    private static final String CAPACITY_REASON = "w_capreason";
    private static final String FORM_NEEDED = "formNeeded";

    public static final String VIEW = "viewformwcb";
    static final Set<String> ACTIONS = Set.of("save", "saveAndClose", "saveandbill");
    static final Set<String> NARRATIVES = Set.of(PROBLEM, CAPACITY_REASON, CLINIC_INFO);
    static final Set<String> ASCII = Set.of(PROBLEM, "w_diagnosis", CAPACITY_REASON, CLINIC_INFO);
    static final Set<String> DATES = Set.of("w_servicedate", "w_workdate", "w_estimatedate", "w_doi");
    static final Set<String> PROTECTED = Set.of("w_dob", "w_gender", "w_payeeno", "w_pracno");
    static final Map<String, String> CODES = Map.of(
            "w_reporttype", "FC", "w_rphysician", "YN", "w_duration", "129", "w_work", "YN", "w_capability", "YN",
            "w_estimate", "01239", "w_rehab", "YN", "w_rehabtype", "CO", "w_wcbadvisor", "YN", "w_tofollow", "YN");
    static final Map<String, Integer> LIMITS = Map.ofEntries(
            Map.entry("w_wcbno", 25), Map.entry("w_empname", 25), Map.entry("w_opaddress", 25),
            Map.entry("w_opcity", 25), Map.entry("w_emparea", 3), Map.entry("w_empphone", 7),
            Map.entry("w_lname", 18), Map.entry("w_fname", 12), Map.entry("w_mname", 1),
            Map.entry("w_gender", 1), Map.entry("w_phn", 12), Map.entry("w_area", 3), Map.entry("w_phone", 7),
            Map.entry("w_address", 25), Map.entry("w_city", 20), Map.entry("w_postal", 6),
            Map.entry("w_ftreatment", 25), Map.entry(PROBLEM, 160), Map.entry("w_diagnosis", 120),
            Map.entry("w_feeitem", 5), Map.entry("w_extrafeeitem", 5), Map.entry("w_icd9", 5),
            Map.entry("w_bp", 5), Map.entry("w_noi", 5), Map.entry(CLINIC_INFO, 800),
            Map.entry(CAPACITY_REASON, 240), Map.entry("w_payeeno", 10), Map.entry("w_pracno", 10),
            Map.entry("w_dob", 10), Map.entry("w_side", 2));

    private WcbFormAdapter() {}

    public static SpecializedFormAdapter adapter() {
        return new SpecializedFormAdapter("bc-wcb", "bc-wcb", VIEW, "WCB", "wcb",
                Set.of("billing-submit", "browser-print", "character-count", "choice-group", "conditional-layout",
                        "date-picker", "demographic-prefill", "dependent-fields", "payer-lookup", "provider-prefill",
                        "read-only-history"), ACTIONS, WcbFormAdapter::verify);
    }

    static String key(String column, int index) {
        return index == 0 ? column : column + "_" + (index + 1);
    }

    static JsonNode configuration(Definition definition) {
        return definition.asset("assets/workflow.json").path("wcb");
    }

    /** Keep the native code values authoritative while permitting the file to define labels and placement. */
    private static void verify(Definition definition) throws IOException {
        var settings = configuration(definition);
        var layout = definition.asset("assets/geometry.json");
        var screen = definition.asset("assets/screen.json");
        check(settings.isObject() && settings.size() == 6 && screen != null && layout != null
                && layout.path("pages").size() == 1 && "single".equals(layout.at("/navigation/mode").textValue()));
        var groups = settings.path("groups");
        var remaining = new HashSet<>(LIMITS.keySet());
        remaining.addAll(DATES);
        remaining.add(FORM_NEEDED);
        verifyChoices(groups, remaining);
        verifyFields(definition, groups, screen, remaining);
        check(remaining.isEmpty());
        check(strings(settings, "actions").equals(List.of("save", "saveAndClose", "saveandbill", "cancel", "print")));
        check(strings(settings, "lookups").equals(List.of("w_feeitem", "w_extrafeeitem", "w_icd9", "w_bp", "w_noi")));
        check(strings(settings, "ascii").size() == ASCII.size() && ASCII.containsAll(strings(settings, "ascii")));
        var conditions = strings(settings, "conditions");
        check(conditions.size() == 23);
        for (int index = 0; index < conditions.size(); index++) {
            var key = switch (index) {
                case 6 -> "w_rphysician";
                case 12 -> "w_work";
                case 16 -> "w_capability_2";
                case 19 -> "w_rehab";
                default -> FORM_NEEDED;
            };
            check(key.equals(conditions.get(index)));
        }
        var fees = new HashSet<String>();
        check(settings.path("fees").isArray() && !settings.path("fees").isEmpty() && settings.path("fees").size() <= 100);
        for (var fee : settings.path("fees")) {
            check(fee.isArray() && fee.size() == 2 && fee.path(0).asText("").matches("\\d{5}")
                    && fees.add(fee.path(0).asText()) && fee.path(1).isTextual()
                    && !fee.path(1).textValue().isBlank() && fee.path(1).textValue().length() <= 240);
        }
    }

    private static List<String> strings(JsonNode settings, String name) throws IOException {
        check(settings.path(name).isArray());
        return settings.path(name).valueStream().map(JsonNode::textValue).toList();
    }

    private static void check(boolean valid) throws IOException {
        if (!valid) throw new IOException("Incompatible BC WCB form package");
    }

    private static void verifyChoices(JsonNode groups, Set<String> remaining) throws IOException {
        int choices = 0;
        for (var codes : CODES.entrySet()) {
            for (int i = 0; i < codes.getValue().length(); i++) {
                var name = key(codes.getKey(), i);
                var option = groups.path(name);
                check(option.size() == 2 && codes.getKey().equals(option.path("name").textValue())
                        && codes.getValue().substring(i, i + 1).equals(option.path("value").textValue()));
                remaining.add(name);
                choices++;
            }
        }
        check(groups.size() == choices);
    }

    private static void verifyFields(Definition definition, JsonNode groups, JsonNode screen, Set<String> remaining)
            throws IOException {
        for (var field : definition.bindings().fields()) {
            var name = field.key();
            var kind = switch (name) {
                case FORM_NEEDED -> Kind.CHECKBOX;
                case "w_side" -> Kind.SELECT;
                default -> {
                    if (groups.has(name)) yield Kind.RADIO;
                    yield NARRATIVES.contains(name) ? Kind.TEXTAREA : Kind.TEXT;
                }
            };
            check(remaining.remove(name) && field.kind() == kind && field.page() == 1
                    && field.readOnly() == PROTECTED.contains(name) && screen.path("accessibleNames").has(name));
            if (kind == Kind.RADIO) check(field.group().equals("p1_" + groups.path(name).path("name").textValue()));
            if (kind == Kind.TEXTAREA) check(screen.path("textCounters").path(name).path("characters").asInt() == LIMITS.get(name));
        }
    }
}
