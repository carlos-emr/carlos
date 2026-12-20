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
import io.github.carlos_emr.carlos.form.FrmRecord;
import io.github.carlos_emr.carlos.form.RehabStudyForm;
import io.github.carlos_emr.carlos.form.RehabStudyFormService;
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyColumn;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Issue;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One adapter covers all host-registered rehabilitation study questionnaires. */
public final class RehabAdapter implements NativeFormAdapter {
    private static final String EDITION = "edition";
    private static final String CURRENT = "current";
    private static final String SELECTION = "selection";

    private static final Set<String> WORKFLOW_KEYS = Set.of("format", "form", EDITION, "sourceRevision",
            "studyId", "demographicPrefill", "pages", "completionActions", "forwardNavigationPrompts",
            "ranges", "calculations", "corrections", "pendingHostCapabilities", CURRENT,
            "sourceSpecificHistory", SELECTION, "guide", "stepLabels");

    @Override public Set<String> capabilities() {
        return Set.of(
                "action-completion", "browser-print", "choice-group", "completion-prompt",
                "demographic-prefill", "edition-layout", "exclusive-choice", "historical-provenance",
                "multi-page", "multi-select", "numeric-precision", "page-completion",
                "repeat-groups", "sequential-pages", "shared-grid", "static-fields",
                "study-enrolment", "variant-storage", "weighted-sum", "helper-images", "range-validation",
                "count-checked", "arithmetic-mean", "missing-value-policy", "round-decimal",
                "mapped-sum", "band-score", "transient-result");
    }

    @Override public String legacyRoute(FrmRecord record) {
        return record instanceof RehabStudyForm form ? form.getType().view() : null;
    }
    @Override public boolean canFinishLegacyWindow() { return true; }

    public static RehabStudyFormType<?> type(Definition d) {
        return RehabStudyForms.forView(d.view()).orElseThrow();
    }

    @Override public String legacyTable(String view) { return RehabStudyForms.forView(view).map(RehabStudyFormType::table).orElse(null); }
    @Override public String family() { return "rehab"; }
    @Override public boolean supportsCompletionRules() { return true; }
    @Override public boolean sparse() { return false; }

    @Override public boolean supports(String view, String formClass, String table) {
        return RehabStudyForms.forView(view).filter(t -> t.formClass().equals(formClass)
                && t.table().equals(table)).isPresent();
    }

    @Override public void verify(Definition d) throws IOException {
        verifyColumns(type(d), d.bindings());
        verifyWorkflow(d, false);
        NativeFormScore.verify(d);
    }

    @Override public void verifyHistorical(Definition d) throws IOException {
        verifyColumns(type(d), d.bindings());
        verifyWorkflow(d, true);
        NativeFormScore.verify(d);
    }

    /** Inventory hints cannot implicitly enable an unimplemented calculation or a new writer. */
    private static void verifyWorkflow(Definition d, boolean historicalLayout) throws IOException {
        var workflow = d.asset("assets/workflow.json");
        if (workflow == null && historicalLayout) throw new IOException("Missing history declaration");
        if (workflow == null) return; // Old definitions can predate the workflow asset.
        NativeFormRequirements.validateWorkflow(workflow);
        if (!workflow.propertyStream().allMatch(entry -> WORKFLOW_KEYS.contains(entry.getKey()))) {
            throw new IOException("Unknown rehabilitation workflow property");
        }
        RehabWorkflow.verify(d);
        if (!historicalLayout && (workflow.has("form") || workflow.has(EDITION))
                && (!d.bindings().id().equals(workflow.path("form").textValue())
                || !d.bindings().edition().equals(workflow.path(EDITION).textValue()))) {
            throw new IOException("Rehabilitation workflow names another edition");
        }
        for (var label : workflow.path("pages")) {
            if (!label.isTextual() || label.textValue().isBlank()) {
                throw new IOException("Invalid rehabilitation workflow page");
            }
        }
        verifyHistorySelection(d, workflow, historicalLayout);
    }

    private static void verifyHistorySelection(Definition d, JsonNode workflow, boolean historicalLayout) throws IOException {
        var history = workflow.get("sourceSpecificHistory");
        if (history != null || workflow.has(CURRENT) || workflow.has(SELECTION)) {
            verifyHistory(d, workflow, history);
        }
        if (historicalLayout) {
            var selected = FormBindingParser.parse(d.json().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            if (history == null || history.valueStream().noneMatch(asset -> selected.equals(d.asset(asset.textValue())))) {
                throw new IOException("Unlisted rehabilitation history layout");
            }
        }
        // The first approved walk release used this marker before verified-origin selection
        // was available. Its exact feature is implemented, including on the historical route.
        var pending = workflow.path("pendingHostCapabilities");
        boolean resolvedLegacyHistory = !d.assets().containsKey(NativeFormRequirements.ASSET)
                && history != null && pending.isArray() && pending.size() == 1
                && "source-specific-history".equals(pending.get(0).textValue());
        if (!resolvedLegacyHistory) NativeFormRequirements.resolved(workflow);
    }

    private static void verifyHistory(Definition d, JsonNode workflow, JsonNode history) throws IOException {
        if (history == null || !history.isObject() || history.isEmpty()
                || !"form.json".equals(workflow.path(CURRENT).textValue())
                || !"verified-origin-only".equals(workflow.path(SELECTION).textValue())) {
            throw new IOException("Invalid rehabilitation history selection");
        }
        var files = new HashSet<String>();
        for (var entry : history.properties()) {
            String name = entry.getValue().textValue();
            if (entry.getKey().isBlank() || name == null || !name.matches("assets/history-[A-Za-z0-9_-]+[.]json")
                    || !files.add(name) || !d.assets().containsKey(name)) {
                throw new IOException("Invalid rehabilitation historical layout");
            }
            var variant = new FormBindingParser().project(d.asset(name));
            verifyColumns(type(d), variant);
        }
    }

    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view) throws IOException {
        return opening(SpringUtils.getBean(RehabStudyFormService.class).openStructured(actor, d, patient, source),
                RehabWorkflow.read(d).context());
    }

    public static Opening opening(RehabSnapshot source) {
        return opening(source, Map.of());
    }

    private static Opening opening(RehabSnapshot source, Map<String, Object> context) {
        var issues = new HashMap<String, String>();
        source.nonstandard().keySet().forEach(key -> issues.put(key, Issue.UNRECOGNIZED.code()));
        var display = new HashMap<>(context);
        if (source.source() > 0 && !source.nonstandard().isEmpty()) {
            display.putIfAbsent("rehab", Map.of());
            display.put("nonstandardFlags", source.nonstandard().keySet().stream().sorted().toList());
        }
        if (source.source() == 0 && "".equals(source.values().columns().get("dob"))) {
            display.put("birthDateUnavailable", true);
        }
        return new Opening(source.created(), source.studyId(), source.fingerprint(), source.values(),
                Set.of(), display, issues, false);
    }

    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source, String fingerprint,
                              Map<String, String> posted) {
        return SpringUtils.getBean(RehabStudyFormService.class).saveStructured(actor, d, patient, source,
                new RehabSubmission(fingerprint, posted));
    }

    /** Reject both missing columns and extra columns before projecting any patient values. */
    static void verifyColumns(RehabStudyFormType<?> type, FormBindings bindings) throws IOException {
        var remaining = new HashMap<String, FormBindings.Kind>();
        for (var column : type.columns()) {
            var kind = switch (column) {
                case RehabStudyColumn.Checkbox<?> _ -> FormBindings.Kind.CHECKBOX;
                case RehabStudyColumn.Text<?> _ -> FormBindings.Kind.TEXT;
                case RehabStudyColumn.Day<?> day -> {
                    if (!RehabSnapshot.immutable(type, day.name())) throw new IOException("Unsupported editable day");
                    yield FormBindings.Kind.TEXT;
                }
            };
            if (remaining.put(column.name(), kind) != null) throw new IOException("Repeated native column");
        }
        for (var field : bindings.fields()) {
            var storageKind = field.kind() == FormBindings.Kind.TEXTAREA ? FormBindings.Kind.TEXT : field.kind();
            if (remaining.remove(field.key()) != storageKind) throw new IOException("Invalid native binding");
            if (RehabSnapshot.immutable(type, field.key()) && (field.kind() != FormBindings.Kind.TEXT
                    || !field.readOnly() || field.semantics().valueType() != FormBindings.ValueType.PLAIN)) {
                throw new IOException("Editable questionnaire demographic copy");
            }
        }
        if (!remaining.isEmpty()) throw new IOException("Incomplete native binding");
    }
}
