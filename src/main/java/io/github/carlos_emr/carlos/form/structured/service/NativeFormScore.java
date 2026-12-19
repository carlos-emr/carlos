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
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * A button may sum nonnegative integer weights over complete, named checkbox groups.
 * An unselected group contributes zero. No calculated result is inferred on opening history.
 * Saving an unchanged historical answer preserves its original score, including SQL NULL.
 */
public final class NativeFormScore {
    private final String output;
    private final Map<String, Integer> weights;
    private final List<Set<String>> groups;

    private NativeFormScore(String output, Map<String, Integer> weights, List<Set<String>> groups) {
        this.output = output;
        this.weights = Map.copyOf(weights);
        this.groups = List.copyOf(groups);
    }

    /** Validate both halves of the contract before offering the form. */
    static void verify(Definition definition) {
        var score = configured(definition);
        var form = FormBindingParser.parse(definition.json().getBytes(StandardCharsets.UTF_8));
        int controls = 0;
        for (var page : form.required("pages")) {
            controls += buttons(page, score.map(s -> s.output).orElse(null));
        }
        require(controls == (score.isPresent() ? 1 : 0));
    }

    private static int buttons(JsonNode node, String output) {
        if ("calculate".equals(node.path("kind").textValue())) {
            require(output != null && output.equals(node.path("target").textValue()));
            return 1;
        }
        int count = 0;
        for (var item : node.path("items")) count += buttons(item, output);
        return count;
    }

    /**
     * @param definition verified native layout and package assets
     * @return the compiled score, or an empty optional if the package lacks a scoring asset
     * @throws IllegalArgumentException for malformed rules or incompatible fields, groups or limits
     */
    public static Optional<NativeFormScore> configured(Definition definition) {
        return Optional.ofNullable(definition.asset("assets/scoring.json")).map(node -> compile(node, definition.bindings()));
    }

    static NativeFormScore compile(JsonNode score, FormBindings bindings) {
        require(score.isObject() && score.size() == 6 && score.path("format").isInt()
                && score.path("format").intValue() == 1 && "weightedSum".equals(score.path("operation").textValue()));
        var label = score.path("label").textValue();
        require(label != null && !label.isBlank() && label.length() <= 100
                && label.chars().noneMatch(Character::isISOControl));
        var fields = new HashMap<String, Field>();
        for (var field : bindings.fields()) fields.put(field.key(), field);
        var output = fields.get(score.path("output").textValue());
        require(output != null && output.kind() == Kind.TEXT && !output.readOnly()
                && output.semantics().valueType() == FormBindings.ValueType.DECIMAL
                && output.semantics().integerDigits() == 0 && !output.semantics().required());
        var inputs = score.path("inputs");
        var values = score.path("weights");
        require(inputs.isArray() && values.isArray() && inputs.size() == values.size()
                && !inputs.isEmpty() && inputs.size() <= 512);
        var weights = new HashMap<String, Integer>();
        for (int i = 0; i < inputs.size(); i++) {
            var field = fields.get(inputs.get(i).textValue());
            var weight = values.get(i);
            require(field != null && field.kind() == Kind.CHECKBOX && field.group() != null
                    && weight.isInt() && weight.intValue() >= 0 && weight.intValue() <= 1000
                    && weights.put(field.key(), weight.intValue()) == null);
        }
        var groups = bindings.groups().stream().filter(group -> group.stream().anyMatch(weights::containsKey)).toList();
        int upperBound = 0;
        int covered = 0;
        for (var group : groups) {
            require(weights.keySet().containsAll(group));
            covered += group.size();
            upperBound = Math.addExact(upperBound, group.stream().mapToInt(weights::get).max().orElseThrow());
        }
        int limit = output.semantics().maxLength();
        require(covered == weights.size() && (limit == 0 || Integer.toString(upperBound).length() <= limit));
        return new NativeFormScore(output.key(), weights, groups);
    }

    int calculate(LegacyFormValues values) {
        int total = 0;
        for (var group : groups) {
            boolean selected = false;
            for (String key : group) {
                require(values.flags().containsKey(key));
                if (Boolean.TRUE.equals(values.flags().get(key))) {
                    require(!selected);
                    total = Math.addExact(total, weights.get(key));
                    selected = true;
                }
            }
        }
        return total;
    }

    /**
     * Compare a submitted total with the weighted selections. Skip null or empty totals and
     * preserve a historical total when both the score and every contributing answer are unchanged.
     * @param baseline snapshot loaded from the original version under the write lock
     * @param candidate full set of proposed answers
     * @throws IllegalArgumentException for missing inputs, conflicting selections or a mismatched total
     */
    public void validate(RehabSnapshot baseline, LegacyFormValues candidate) {
        var source = baseline.values();
        var score = candidate.columns().get(output);
        if (baseline.source() != 0 && Objects.equals(source.columns().get(output), score)
                && weights.keySet().stream().allMatch(k -> Objects.equals(source.flags().get(k), candidate.flags().get(k)))) {
            return;
        }
        if (score != null && !score.isEmpty() && !Integer.toString(calculate(candidate)).equals(score)) {
            throw new IllegalArgumentException("Incorrect calculated score");
        }
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid questionnaire score");
    }
}
