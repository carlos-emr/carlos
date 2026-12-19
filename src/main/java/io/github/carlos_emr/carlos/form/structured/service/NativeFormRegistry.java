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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.form.RehabStudyFormType;
import io.github.carlos_emr.carlos.form.RehabStudyForms;
import io.github.carlos_emr.carlos.form.model.rehab.RehabStudyColumn;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The host selects the trusted edition, persistence adapter and operations. A package cannot
 * register a route, a class or an arbitrary column by supplying its own metadata or checksums.
 */
public final class NativeFormRegistry {
    private record Release(String id, String version, String digest) {}

    private static final Map<String, Release> REHAB = Map.of(
            "form2minwalk", new Release("2minwalk", "1.0.0",
                    "64a3795b4e72228df09374ce6ff61d942993ad56ebbb46f696de7e1b258bf99f"),
            "formInternetAccess", new Release("internet-access", "1.0.0",
                    "b599698cbcdd0c40434d9bb6a4eb89afd55e30392227b380afa6bbf7e01c9a95"),
            "formtreatmentpref", new Release("treatment-preference", "1.0.0",
                    "06775bfa338422130f655636547c2ce14b5000a472b74a55bca7c7d01b012deb"));

    private static final NativeFormRegistry INSTANCE = new NativeFormRegistry();
    private final InstalledFormService packages = new InstalledFormService();
    private final Set<String> installed = ConcurrentHashMap.newKeySet();

    /** JSON is immutable and has already passed strict parsing and the release check. */
    public record Definition(RehabStudyFormType<?> type, FormBindings bindings, String digest,
                             String title, String json) {}

    /** Legacy routes stay in place until their reviewed package is present. */
    public static Optional<Definition> resolve(String view) throws IOException {
        if (!REHAB.containsKey(view)) return Optional.empty();
        String configured = System.getProperty("carlos.forms.root");
        if (configured == null && CarlosProperties.getInstance() != null) {
            configured = CarlosProperties.getInstance().getProperty("structured_forms_root");
        }
        return INSTANCE.lookup(view, configured);
    }

    Optional<Definition> lookup(String view, String root) throws IOException {
        Release release = REHAB.get(view);
        if (release == null) return Optional.empty();
        try {
            var verified = root == null ? null : packages.load(Path.of(root), release.id());
            if (verified == null) {
                if (installed.contains(view)) throw new IOException("Installed package removed");
                return Optional.empty();
            }
            var form = verified.form();
            if (!release.digest().equals(form.sha256().get("form.json"))
                    || !release.version().equals(form.release()) || !"CA".equals(form.region())) {
                throw new IOException("Unreviewed native form release");
            }
            var type = RehabStudyForms.forView(view).orElseThrow();
            verifyColumns(type, form.bindings());
            installed.add(view);
            return Optional.of(new Definition(type, form.bindings(), release.digest(),
                    verified.definition().required("title").textValue(), verified.definition().toString()));
        } catch (IllegalArgumentException ex) {
            throw new IOException("Invalid native form configuration", ex);
        }
    }

    /** Reject both missing columns and extra columns before projecting any patient values. */
    static void verifyColumns(RehabStudyFormType<?> type, FormBindings bindings) throws IOException {
        var remaining = new HashMap<String, FormBindings.Kind>();
        for (var column : type.columns()) {
            var kind = switch (column) {
                case RehabStudyColumn.Checkbox<?> _ -> FormBindings.Kind.CHECKBOX;
                case RehabStudyColumn.Text<?> _ -> FormBindings.Kind.TEXT;
                case RehabStudyColumn.Day<?> _ -> throw new IOException("Unsupported day column");
            };
            if (remaining.put(column.name(), kind) != null) throw new IOException("Repeated native column");
        }
        for (var field : bindings.fields()) {
            if (remaining.remove(field.key()) != field.kind()) throw new IOException("Invalid native binding");
        }
        if (!remaining.isEmpty()) throw new IOException("Incomplete native binding");
    }
}
