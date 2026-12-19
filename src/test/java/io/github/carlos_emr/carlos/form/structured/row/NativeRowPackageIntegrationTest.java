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
        for (String file : List.of("assets/workflow.json", "assets/geometry.json", "assets/storage.json")) {
            assets.put(file, Files.readString(directory.resolve(file)));
        }
        var formFile = directory.resolve("form.json");
        try (var source = Files.newInputStream(formFile)) {
            var bindings = new FormBindingParser().load(source);
            var adapter = new NativeRowAdapter();
            var real = new Definition(adapter.family(), form.table, form.formClass, form.table, bindings,
                    "a".repeat(64), form.id, Files.readString(formFile), assets, null, List.of(form.table));
            adapter.verify(real);
            assertEquals(form.controls.size(), bindings.fields().size());
            for (String key : List.copyOf(assets.keySet())) {
                var modified = new HashMap<>(assets);
                modified.put(key, "{}");
                var bad = new Definition(real.family(), real.view(), real.formClass(), real.table(), bindings,
                        real.digest(), real.title(), real.json(), modified, null, real.views());
                assertThrows(IOException.class, () -> adapter.verify(bad), key);
            }
        }
    }
}
