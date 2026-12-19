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
import io.github.carlos_emr.carlos.form.structured.service.InstalledFormService;

import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry;

import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;

/**
 * Check a staged forms directory before deploying it. Only package directories
 * belong in the stage. Pass the independently expected IDs after the directory.
 */
public final class VerifyNativeForms {
    private VerifyNativeForms() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 3 && "--catalog".equals(args[0])) {
            int count = NativeFormRegistry.preflight(Path.of(args[1]), Path.of(args[2]));
            System.out.println("Verified " + count + " host-approved native routes");
            return;
        }
        if (args.length < 2) {
            throw new IllegalArgumentException("Usage: VerifyNativeForms /absolute/path id [id ...]");
        }
        Set<String> expected = Set.of(java.util.Arrays.copyOfRange(args, 1, args.length));
        var report = new InstalledFormService().inspect(Path.of(args[0]), expected);
        var unexpected = new TreeSet<>(report.forms().keySet());
        unexpected.removeAll(expected);
        if (!report.failures().isEmpty() || !unexpected.isEmpty()) {
            throw new IllegalStateException("Failures " + report.failures() + ", unexpected " + unexpected);
        }
        for (var id : new TreeSet<>(expected)) {
            var form = report.forms().get(id);
            System.out.printf("%s %s %s %d fields %s%n", id, form.release(), form.region(),
                    form.bindings().fields().size(), form.sha256().get("form.json"));
        }
        System.out.println("Verified " + expected.size() + " installed packages");
    }
}
