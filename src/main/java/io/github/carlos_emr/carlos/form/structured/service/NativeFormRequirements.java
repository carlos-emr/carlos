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
import io.github.carlos_emr.carlos.form.structured.assembler.NativeScreenSpecification;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Acceptance examples are data for reviewers. They never grant permission, select a writer or
 * execute a formula. Only capabilities implemented by the trusted adapter can pass admission.
 */
final class NativeFormRequirements {
    private static final String SCOPE = "scope";
    private static final String FORMAT = "format";
    private static final String PAGES = "pages";
    private static final String SCORES = "scores";
    private static final String PENDING_HOST_CAPABILITIES = "pendingHostCapabilities";

    static final String ASSET = "assets/capabilities.json";
    private static final Set<String> KEYS = Set.of(FORMAT, "form", "edition", SCOPE, "requires", "checks", "gaps");
    private static final Set<String> CHECK = Set.of("feature", "event", "fields", "when", "expect");
    private static final Set<String> EVENTS = Set.of("open", "change", "calculate", "navigate", "import",
            "save", "reopen", "print", "cancel", "autosave", "lookup", "sign", "export");
    private static final Pattern FEATURE = Pattern.compile("[a-z](?:-?[a-z0-9])*+");

    private NativeFormRequirements() {}

    /** An inventory may contain review-only packages. It must still have consistent references. */
    static Set<String> read(JsonNode contract, FormBindings bindings) throws IOException {
        keys(contract, KEYS);
        require(contract.path(FORMAT).isInt() && contract.path(FORMAT).intValue() == 1, "Unknown requirements version");
        require(bindings.id().equals(contract.path("form").textValue())
                && bindings.edition().equals(contract.path("edition").textValue()), "Requirements name another edition");
        require(Set.of("review", "candidate").contains(contract.path(SCOPE).asText("")), "Unknown requirements scope");
        var features = strings(contract.path("requires"), 1, 128, 64);
        for (var feature : features) require(FEATURE.matcher(feature).matches(), "Invalid feature identifier");
        var fields = bindings.fields().stream().map(FormBindings.Field::key).collect(Collectors.toUnmodifiableSet());
        var checks = contract.path("checks");
        require(checks.isArray() && !checks.isEmpty() && checks.size() <= 128, "Missing or excessive review scenarios");
        for (var check : checks) {
            keys(check, CHECK);
            require(features.contains(check.path("feature").asText("")), "Undeclared feature in review scenario");
            require(EVENTS.contains(check.path("event").asText("")), "Unknown review event");
            require(fields.containsAll(strings(check.path("fields"), 0, 32, 128)), "Unknown field in review scenario");
            text(check.path("when"), 1024);
            text(check.path("expect"), 1024);
        }
        strings(contract.path("gaps"), 0, 64, 1024);
        return features;
    }

    static void verify(Definition form, boolean required) throws IOException {
        var workflow = form.asset("assets/workflow.json");
        var contract = form.asset(ASSET);
        if (contract == null) {
            // Version-one installations and pinned archives predate explicit requirements.
            require(!required, "Active release lacks a capability specification");
            return;
        }
        var features = read(contract, form.bindings());
        require("candidate".equals(contract.path(SCOPE).textValue()), "Review-only package cannot be installed");
        require(form.adapter().capabilities().containsAll(features), "Required behavior unavailable for this adapter");
        validateWorkflow(workflow);
        resolved(workflow);
        for (var page : workflow.path(PAGES)) resolved(page);
        var screen = NativeScreenSpecification.project(form.asset("assets/screen.json"),
                FormBindingParser.parse(form.json().getBytes(StandardCharsets.UTF_8)));
        require(features.contains("character-count") == screen.containsKey("textCounters"),
                "Counter requirements do not match the mounted screen");
        checkScores(form, workflow, features);
        if (form.assets().containsKey("assets/rules.json")
                || (workflow.has("completionActions") && !form.completionActions().isEmpty())) {
            require(features.contains("action-completion"), "Undeclared completion rules");
        }
        require(!form.adapter().autosave() || features.contains("autosave"), "Undeclared autosave");
        require(!workflow.has("sourceSpecificHistory") || features.contains("historical-provenance"),
                "Undeclared historical variants");
        require(!features.contains("reference-document") || form.assets().containsKey("assets/notes.pdf"),
                "Missing reference document");
    }

    static void validateWorkflow(JsonNode workflow) throws IOException {
        require(workflow != null && workflow.isObject() && workflow.path(FORMAT).isInt()
                && workflow.path(FORMAT).intValue() == 1, "Missing or invalid native workflow");
        require(!workflow.has(PAGES) || workflow.path(PAGES).isArray(), "Invalid workflow page list");
    }

    static void resolved(JsonNode workflow) throws IOException {
        if (workflow.has(PENDING_HOST_CAPABILITIES)) {
            require(workflow.get(PENDING_HOST_CAPABILITIES).isArray()
                    && workflow.get(PENDING_HOST_CAPABILITIES).isEmpty(), "Unresolved workflow requirements");
        }
    }

    private static void keys(JsonNode node, Set<String> keys) throws IOException {
        require(node != null && node.isObject() && node.size() == keys.size() && keys.stream().allMatch(node::has),
                "Invalid capability specification");
    }

    private static Set<String> strings(JsonNode list, int min, int max, int length) throws IOException {
        require(list.isArray() && list.size() >= min && list.size() <= max, "Invalid capability list");
        var values = new HashSet<String>();
        for (var value : list) require(values.add(text(value, length)), "Repeated capability entry");
        return Set.copyOf(values);
    }

    private static String text(JsonNode node, int max) throws IOException {
        require(node.isTextual() && !node.textValue().isBlank() && node.textValue().length() <= max
                && node.textValue().chars().noneMatch(Character::isISOControl), "Invalid capability text");
        return node.textValue();
    }

    private static void require(boolean condition, String error) throws IOException {
        if (!condition) throw new IOException(error);
    }

    private static void checkScores(Definition form, JsonNode workflow, Set<String> features) throws IOException {
        // A displayed calculation has no persistent column. Require exactly one
        // source of scoring rules and leave type and weight checks to the adapter.
        boolean persistedScore = form.assets().containsKey("assets/scoring.json");
        if (workflow.has(SCORES)) {
            require(!persistedScore && workflow.path(SCORES).isArray() && !workflow.path(SCORES).isEmpty(),
                    "Expected one scoring source");
            persistedScore = true;
        }
        boolean displayScore = false;
        for (var rule : workflow.path("calculations")) {
            if ("weightedSum".equals(rule.path("operation").textValue())) {
                require(!displayScore && rule.path("transient").isBoolean() && rule.path("transient").booleanValue(),
                        "Expected one transient weighted sum");
                displayScore = true;
            }
        }
        require(!(persistedScore && displayScore) && features.contains("weighted-sum") == (persistedScore || displayScore),
                "Score requirements do not match the mounted screen");
    }
}
