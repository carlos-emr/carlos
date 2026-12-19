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
package io.github.carlos_emr.carlos.form.structured.row;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/**
 * Check the clinician-facing relationships before a chart is opened. A review package may
 * supply labels, dose options and placement, but cannot direct a derived value to another
 * visit. The recorded assessment and estimate remain editable clinical answers.
 */
final class NativeObservationWorkflow {
    private static final String DECIMAL_FORMAT = "decimal";
    private static final String CREATININE = "creat";

    private NativeObservationWorkflow() {}

    private static final List<String> MEDICATIONS = List.of("ACE", "bb", "ARB");
    private static final List<String> FINDINGS = List.of("JVP", "edema", "crackles");
    private static final List<String> FUNCTION = List.of("NYHAI", "NYHAII", "NYHAIII", "NYHAIV");
    private static final Map<String, String> FORMATS = Map.of(
            "weight", DECIMAL_FORMAT, "BP", "blood-pressure", "Na", DECIMAL_FORMAT, "K", "single-decimal",
            CREATININE, "whole", "eGFR", "whole", "spironolactone", DECIMAL_FORMAT, "digoxin", "fraction", "ASA", "integer");
    private static final int VISITS = 3;

    static void verify(NativeRowForm form, JsonNode workflow) throws IOException {
        var spec = workflow.path("observations");
        if (form != NativeRowForm.CHF) {
            require(spec.isMissingNode());
            return;
        }
        require(spec.isObject() && spec.size() == 8);
        var actions = entries(spec, "links", 2);
        require("reference".equals(actions.path(0).path("action").textValue())
                && "order".equals(actions.path(1).path("action").textValue()));
        for (var action : actions) require(action.size() == 2 && !text(action, "label").isBlank());
        verifyMedicationPickers(spec);
        verifyVisits(spec);
        verifyFormats(spec);
    }

    private static void verifyMedicationPickers(JsonNode spec) throws IOException {
        var menus = spec.path("menus");
        require(menus.isObject() && menus.size() == MEDICATIONS.size());
        var pickers = entries(spec, "pickers", MEDICATIONS.size() * VISITS);
        int position = 0;
        for (var medication : MEDICATIONS) {
            verifyMenu(menus.path(medication));
            for (int visit = 1; visit <= VISITS; visit++) {
                var selector = pickers.path(position++);
                require(selector.size() == 4 && medication.equals(text(selector, "menu"))
                        && (medication + visit).equals(text(selector, "key"))
                        && (medication + "targetY" + visit).equals(text(selector, "yes"))
                        && (medication + "targetN" + visit).equals(text(selector, "no")));
            }
        }
    }

    private static void verifyVisits(JsonNode spec) throws IOException {
        var inputs = entries(spec, "conversions", VISITS);
        var ranks = entries(spec, "priorities", VISITS);
        var findings = entries(spec, "opposites", FINDINGS.size() * VISITS);
        var estimates = entries(spec, "estimates", VISITS);
        for (int visit = 1; visit <= VISITS; visit++) {
            var input = inputs.path(visit - 1);
            require(input.size() == 5 && ("weight" + visit).equals(text(input, "key"))
                    && "lb".equals(text(input, "unit")) && integer(input, "width") == 3
                    && integer(input, "maxLength") == (visit == 1 ? 5 : 4)
                    && integer(input, "tabIndex") == 20 + 100 * (visit - 1));
            var rank = ranks.path(visit - 1);
            var levels = entries(rank, "levels", 4);
            require(rank.size() == 2);
            keys(levels.path(0), List.of());
            keys(levels.path(1), List.of("fatigue" + visit, "dizzy" + visit));
            keys(levels.path(2), List.of("SOBOE" + visit));
            keys(levels.path(3), List.of("SOBresting" + visit, "orthopnea" + visit, "PND" + visit));
            keys(rank.path("outputs"), numbered(FUNCTION, visit));
            for (int i = 0; i < FINDINGS.size(); i++) {
                var field = FINDINGS.get(i);
                keys(findings.path((visit - 1) * FINDINGS.size() + i), List.of(field + "yes" + visit, field + "no" + visit));
            }
            var estimate = estimates.path(visit - 1);
            require(estimate.size() == 4 && (CREATININE + visit).equals(text(estimate, "input"))
                    && ("eGFR" + visit).equals(text(estimate, "output"))
                    && "mdrd-186".equals(text(estimate, "method")) && "umol/L".equals(text(estimate, "unit")));
        }
    }

    private static void verifyFormats(JsonNode spec) throws IOException {
        var checked = new HashSet<String>();
        for (var rule : entries(spec, "formats", FORMATS.size())) {
            var fields = entries(rule, "keys", VISITS);
            var first = fields.path(0).textValue();
            require(rule.size() == 2 && first != null && first.endsWith("1"));
            var key = first.substring(0, first.length() - 1);
            require(checked.add(key) && text(rule, "format").equals(FORMATS.get(key)));
            keys(fields, List.of(key + "1", key + "2", key + "3"));
        }
    }

    private static void verifyMenu(JsonNode menu) throws IOException {
        var choices = menu.path("choices");
        require(menu.size() == 2 && !text(menu, "heading").isBlank()
                && choices.isArray() && !choices.isEmpty() && choices.size() <= 100);
        var labels = new HashSet<String>();
        for (var choice : choices) {
            var label = text(choice, "label");
            require(choice.size() == 2 && labels.add(label) && label.length() <= 40);
            if (choice.has("conflict")) require(!label.equals(text(choice, "conflict")));
            else require(choice.path("target").isBoolean());
        }
    }

    private static List<String> numbered(List<String> keys, int visit) {
        return keys.stream().map(key -> key + visit).toList();
    }

    /** Never rewrite conflicting historical flags when editing an unrelated field. */
    static void checkRevisions(Map<String, String> edits, Map<String, String> candidate) {
        for (int visit = 1; visit <= VISITS; visit++) {
            checkCreatinine(visit, edits, candidate);
            exclusive(numbered(FUNCTION, visit), edits, candidate);
            for (String field : FINDINGS) exclusive(List.of(field + "yes" + visit, field + "no" + visit), edits, candidate);
            for (String field : MEDICATIONS) {
                exclusive(List.of(field + "targetY" + visit, field + "targetN" + visit), edits, candidate);
            }
        }
    }

    /** A changed creatinine must not silently inherit an estimate from the previous result. */
    private static void checkCreatinine(int visit, Map<String, String> edits, Map<String, String> candidate) {
        String value = edits.get(CREATININE + visit);
        if (value == null) return;
        if (!value.isEmpty() && (!value.matches("\\d{2,3}") || Integer.parseInt(value) == 0)) {
            throw new IllegalArgumentException("Invalid serum creatinine");
        }
        // Calculated, manually entered and cleared estimates are all deliberate answers.
        String output = "eGFR" + visit;
        String estimate = candidate.get(output);
        if (!edits.containsKey(output) && estimate != null && !estimate.isEmpty()) {
            throw new IllegalArgumentException("Review eGFR after changing creatinine");
        }
    }

    private static void exclusive(List<String> fields, Map<String, String> edits, Map<String, String> candidate) {
        if (fields.stream().anyMatch(edits::containsKey)
                && fields.stream().filter(key -> "1".equals(candidate.get(key))).count() > 1) {
            throw new IllegalArgumentException("Conflicting clinical assessment");
        }
    }

    private static JsonNode entries(JsonNode parent, String name, int count) throws IOException {
        var rows = parent.path(name);
        require(rows.isArray() && rows.size() == count);
        return rows;
    }

    private static void keys(JsonNode values, List<String> expected) throws IOException {
        require(values.isArray() && expected.equals(values.valueStream().map(JsonNode::textValue).toList()));
    }

    private static String text(JsonNode parent, String key) throws IOException {
        String value = parent.path(key).textValue();
        require(value != null && !value.isBlank() && value.length() <= 128 && value.chars().noneMatch(Character::isISOControl));
        return value;
    }

    private static int integer(JsonNode parent, String key) throws IOException {
        require(parent.path(key).isInt());
        return parent.path(key).intValue();
    }

    private static void require(boolean condition) throws IOException {
        if (!condition) throw new IOException("Incompatible observation workflow");
    }
}
