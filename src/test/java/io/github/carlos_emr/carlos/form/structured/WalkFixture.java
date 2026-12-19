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
package io.github.carlos_emr.carlos.form.structured;

import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.model.rehab.Form2MinWalk;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyColumn;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.form.structured.service.RehabSnapshot;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/** Synthetic host bindings. The production definition stays in the separate data repository. */
public final class WalkFixture {
    private WalkFixture() {}

    public static final RehabStudyFormType<Form2MinWalk> TYPE = new RehabStudyFormType<>("2MinWalk",
            "form2minwalk", "form2MinWalk", Form2MinWalk.class, Form2MinWalk::new, Form2MinWalk.columns(), Set.of());
    private static final Set<String> GROUP = Set.of("Q1tried", "Q1FullTandem10");

    public static Definition definition() {
        var fields = TYPE.columns().stream().map(column -> new FormBindings.Field(column.name(),
                column instanceof RehabStudyColumn.Checkbox<?> ? FormBindings.Kind.CHECKBOX : FormBindings.Kind.TEXT,
                1, false, GROUP.contains(column.name()) ? "Q1" : null, List.of(),
                "distance".equals(column.name()) ? new FormBindings.Semantics(FormBindings.ValueType.DECIMAL,
                        4, 1, 255, true, false, FormBindings.Enter.DEFAULT, FormBindings.DoubleClick.DEFAULT, "")
                        : FormBindings.Semantics.PLAIN)).toList();
        var bindings = new FormBindings("2minwalk", "legacy", fields, List.of(GROUP), List.of(), 2,
                List.of(FormBindings.Action.SAVE, FormBindings.Action.SAVE_EXIT), new FormBindings.Completion(1, 1));
        String display = """
                {"id":"2minwalk","title":"Sample","fields":{"distance":{}},"pages":[{"items":["Balance"]}]}
                """;
        String presentation = """
                {"format":1,"layout":{"subjectHeight":19,"studyOffset":-1},
                 "labels":{"/title":["form.2MinWalk.title"],"/pages/0/items/0":["form.2MinWalk.balance"]},
                 "buttons":{"studyId":"form.common.studyId"}}
                """;
        return new Definition("rehab", TYPE.view(), TYPE.formClass(), TYPE.table(), bindings,
                "test-digest", "Sample", display, Map.of("assets/presentation.json", presentation),
                null, List.of(TYPE.view()));
    }

    public static RehabSnapshot blank() {
        var headers = new Properties();
        headers.setProperty("demographic_no", "12");
        headers.setProperty("formCreated", "2026/03/01");
        headers.setProperty("studyID", "N/A");
        return RehabSnapshot.initial(TYPE, 12, 0, headers);
    }

    public static RehabSnapshot display(int patient, int source) {
        var blank = blank();
        return new RehabSnapshot(patient, source, source, blank.created(), blank.studyId(), blank.values(), Map.of());
    }

    public static Map<String, String> post(RehabSnapshot snapshot) {
        var values = new HashMap<String, String>();
        values.put("form_class", TYPE.formClass());
        values.put("form_link", TYPE.view() + ".jsp");
        values.put("demographic_no", Integer.toString(snapshot.patient()));
        values.put("formId", Integer.toString(snapshot.source()));
        values.put("studyID", snapshot.studyId());
        values.put("formCreated", snapshot.created());
        values.put("submit", "save");
        values.put("confirmedIncomplete", "true");
        values.put("structuredEditor", "sample");
        snapshot.values().columns().forEach((key, value) ->
                values.put(key, value == null ? "" : value.replace("\n", "").replace("\r", "")));
        snapshot.values().flags().forEach((key, value) -> {
            if (Boolean.TRUE.equals(value)) values.put(key, "on");
        });
        return values;
    }
}
