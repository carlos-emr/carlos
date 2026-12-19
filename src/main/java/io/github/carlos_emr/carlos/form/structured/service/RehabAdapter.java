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
import java.util.Map;
import java.util.Set;

/** One adapter covers all host-registered rehabilitation study questionnaires. */
public final class RehabAdapter implements NativeFormAdapter {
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
        NativeFormScore.verify(d);
    }

    @Override public Opening open(LoggedInInfo actor, Definition d, int patient, int source, String view) {
        return opening(SpringUtils.getBean(RehabStudyFormService.class).openStructured(actor, d, patient, source));
    }

    public static Opening opening(RehabSnapshot source) {
        var issues = new HashMap<String,String>();
        source.nonstandard().keySet().forEach(key -> issues.put(key, Issue.UNRECOGNIZED.code()));
        return new Opening(source.created(), source.studyId(), source.fingerprint(), source.values(),
                Set.of(), Map.of(), issues, false);
    }

    @Override public int save(LoggedInInfo actor, Definition d, int patient, int source, String fingerprint,
                              Map<String,String> posted) {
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
