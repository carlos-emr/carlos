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

import io.github.carlos_emr.carlos.form.structured.service.FormBindingParser;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class NativeRowPackageIntegrationTest {
    @ParameterizedTest
    @EnumSource(NativeRowForm.class)
    void deployedPackageMatchesItsApprovedColumnsControlsAndWorkflow(NativeRowForm form) throws IOException {
        var directory = Path.of(System.getProperty("carlos.forms.test.root"), form.id);
        var assets = new HashMap<String, String>();
        for (String file : List.of("assets/workflow.json", "assets/geometry.json", "assets/storage.json", "assets/capabilities.json", "assets/routes.json")) {
            assets.put(file, Files.readString(directory.resolve(file)));
        }
        var formFile = directory.resolve("form.json");
        try (var source = Files.newInputStream(formFile)) {
            var bindings = new FormBindingParser().load(source);
            var adapter = new NativeRowAdapter(form.navigation());
            var mounted = new Definition(adapter.family(), form.view(), form.formClass, form.table, bindings,
                    "a".repeat(64), form.id, Files.readString(formFile), assets, null, form.routes());
            var real = adapter.bindViews(mounted);
            adapter.verify(real);
            if (form.paged()) {
                assertEquals(form.pages(), real.views());
                assertEquals(form.pages().getFirst(), adapter.initialView(null, real, 23, 0));
                assertThrows(IOException.class, () -> adapter.bindViews(real));
            }
            var route = real.asset("assets/routes.json");
            assertEquals("form/" + form.view() + ".jsp", route.required("path").textValue());
            assertEquals(form.table, route.required("table").textValue());
            assertEquals(form.formClass, route.required("formClass").textValue());
            assertEquals(form.controls.size(), bindings.fields().size());
            if (form == NativeRowForm.LETTERHEAD) {
                var geometry = real.asset("assets/geometry.json");
                var referral = (com.fasterxml.jackson.databind.node.ObjectNode) geometry.findValue("referral");
                referral.put("address", "comments");
                var modified = new HashMap<>(assets);
                modified.put("assets/geometry.json", geometry.toString());
                var swapped = new Definition(real.family(), real.view(), real.formClass(), real.table(), bindings,
                        real.digest(), real.title(), real.json(), modified, null, real.views());
                assertThrows(IOException.class, () -> adapter.verify(swapped));
            }
            if (form.birth()) {
                var row = new HashMap<String, String>();
                form.columns.keySet().forEach(key -> row.put(key, null));
                row.put("demographic_no", "8");
                var original = new NativeRowSnapshot(form, 8, 0, 0, row, java.util.Map.of());
                for (int slot = 1; slot <= 5; slot++) {
                    String key = "birTimeDate" + slot;
                    var next = original.apply(bindings, java.util.Map.of(key, "2024-02-29"), "42");
                    var reopened = new NativeRowSnapshot(form, 8, 0, 0, next, java.util.Map.of()).opening();
                    assertFalse(reopened.issues().containsKey(key), key);
                    assertEquals("2024-02-29", reopened.values().columns().get(key));
                    next.put(key, "2025-02-29");
                    assertTrue(new NativeRowSnapshot(form, 8, 0, 0, next, java.util.Map.of())
                            .opening().issues().containsKey(key), key);
                    var invalidDate = java.util.Map.of(key, "2025-02-29");
                    assertThrows(IllegalArgumentException.class,
                            () -> original.apply(bindings, invalidDate, "42"));
                }
            }
            if (form == NativeRowForm.CHART_CHECKLIST) {
                var row = new HashMap<String, String>();
                form.columns.keySet().forEach(k -> row.put(k, null));
                row.put("demographic_no", "8");
                var chart = new NativeRowSnapshot(form, 8, 0, 0, row, java.util.Map.of());
                var edited = chart.apply(bindings, java.util.Map.of("dateCon0", "2024-02-29",
                        "date3rd26", "29/2/2024", "status3rd26", "High"), "42");
                assertEquals("2024-02-29", edited.get("dateCon0"));
                assertEquals("2024-02-29", edited.get("date3rd26"));
                assertEquals("High", edited.get("status3rd26"));
                var invalidChecklistDate = java.util.Map.of("dateCon0", "2025-02-29");
                assertThrows(IllegalArgumentException.class,
                        () -> chart.apply(bindings, invalidChecklistDate, "42"));
            }
            var requirements = real.asset("assets/capabilities.json");
            for (var feature : requirements.required("requires")) {
                assertTrue(adapter.capabilities().contains(feature.textValue()), feature.toString());
            }
            for (String key : List.of("assets/workflow.json", "assets/geometry.json", "assets/storage.json")) {
                var modified = new HashMap<>(assets);
                modified.put(key, "{}");
                var bad = new Definition(real.family(), real.view(), real.formClass(), real.table(), bindings,
                        real.digest(), real.title(), real.json(), modified, null, real.views());
                assertThrows(IOException.class, () -> adapter.verify(bad), key);
            }
        }
    }
}
