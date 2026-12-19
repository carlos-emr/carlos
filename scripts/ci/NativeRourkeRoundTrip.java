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
import io.github.carlos_emr.carlos.form.structured.assembler.StructuredFormViewModelAssembler;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.ColumnEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.ExtensionEdit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Offline conformance test with externally mounted packages and synthetic snapshots.
 * No clinical template, chart, credentials or database are needed in the checkout.
 * Run via scripts/native-rourke-roundtrip.sh after packaging CARLOS with JDK 25.
 */
public final class NativeRourkeRoundTrip {
    private static final Map<String, Integer> EXPECTED = Map.of(
            "rourke-2000", 400, "rourke-2006", 618, "rourke-2009", 1217,
            "rourke-2017", 1505, "rourke-2020", 1551);
    private static final Set<String> NOTES = Set.of("p3_immunization", "p4_immunization");
    private static final String MEMO = "p1_pConcern1w";
    private static final String DATE = "p1_date1w";
    private static final String CHANGE = "Test 'é'";
    private static final StructuredFormViewModelAssembler ASSEMBLER = new StructuredFormViewModelAssembler();

    private NativeRourkeRoundTrip() {}

    public static void main(String[] args) throws IOException, NoSuchAlgorithmException {
        if (args.length == 0) throw new IllegalArgumentException("Supply a package root");
        Path root = Path.of(args[0]).toAbsolutePath().normalize();
        var selected = args.length == 1 ? EXPECTED.keySet().stream().sorted().toList()
                : List.of(args).subList(1, args.length);
        check(new HashSet<>(selected).size() == selected.size(), "Duplicate package");
        var loader = new InstalledFormService();
        for (String id : selected) {
            check(EXPECTED.containsKey(id), "Unsupported package");
            var installed = loader.load(root, id).form();
            var bindings = installed.bindings();
            check(bindings.schema() == 2 && bindings.fields().size() == EXPECTED.get(id),
                    "Review changed binding schema or inventory");
            if (id.equals("rourke-2017")) {
                var policy = verifiedJson(root, installed, "assets/workflow.json");
                check(policy.at("/newRecord/requiresVerifiedImport").isBoolean()
                        && !policy.at("/newRecord/requiresVerifiedImport").booleanValue()
                        && policy.at("/oscar19Import/requiresVerifiedImport").booleanValue()
                        && policy.at("/oscar19Import/archiveAloneIsSufficient").isBoolean()
                        && !policy.at("/oscar19Import/archiveAloneIsSufficient").booleanValue()
                        && "none".equals(policy.at("/historicalRecord/prefill").textValue()),
                        "New and imported record requirements must be distinct");
                exercise(bindings, NOTES);
            }
            if (id.equals("rourke-2000")) {
                var other = new FormBindingParser().project(verifiedJson(root, installed, "assets/numeric-pages.json"));
                check(other.id().equals(id) && other.edition().equals(bindings.edition())
                        && other.fields().size() == 419, "Unexpected alternate history layout");
                exercise(other, Set.of());
            }
            // A site with verified native columns must not also write extensions.
            exercise(bindings, Set.of());
        }
    }

    private static JsonNode verifiedJson(Path root, InstalledFormService.InstalledForm installed, String name)
            throws IOException, NoSuchAlgorithmException {
        String expected = installed.sha256().get(name);
        check(expected != null, "Required asset absent from verified manifest");
        byte[] bytes;
        try (var stream = Files.newInputStream(root.resolve(installed.id()).resolve(name), LinkOption.NOFOLLOW_LINKS)) {
            bytes = stream.readNBytes(FormBindingParser.BYTE_LIMIT + 1);
        }
        check(expected.equals(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))),
                "Mounted asset changed during inspection");
        return FormBindingParser.parse(bytes);
    }

    private static void exercise(FormBindings bindings, Set<String> extensions) {
        var keys = new HashSet<String>();
        var columns = new HashMap<String, String>();
        var flags = new HashMap<String, Boolean>();
        var independent = new ArrayList<String>();
        for (var field : bindings.fields()) {
            check(keys.add(field.key()), "Duplicate key");
            if (field.kind().flag()) {
                if (field.group() == null) independent.add(field.key());
            } else if (!extensions.contains(field.key())) {
                columns.put(field.key(), field.optionValues().isEmpty() ? "" : field.optionValues().getFirst());
            }
        }
        check(columns.keySet().containsAll(List.of(MEMO, DATE)) && independent.size() >= 3, "Incomplete bindings");
        var blank = new LegacyFormValues(columns, Map.of(), Map.of());
        var patcher = new LegacyPatchService(Set.of(MEMO, DATE), Set.of(), List.of(), extensions);
        var edits = List.of(new ColumnEdit(MEMO, CHANGE),
                new ColumnEdit(DATE, bindings.edition().equals("2000") ? "2024/02/29" : "29/02/2024"));
        var created = patcher.apply(blank, "a", "a", edits);
        FormSubmissionValidator.validate(bindings, blank, created, true, false, extensions);
        var saved = ASSEMBLER.assemble(bindings, created, keys, extensions);
        check(CHANGE.equals(saved.record().get(MEMO)) && created.flags().isEmpty()
                && created.extensions().isEmpty(), "First save persisted display defaults");
        reject(() -> patcher.apply(created, "b", "a", edits));
        reject(() -> patcher.apply(created, "b", "b", List.of(edits.getFirst(), edits.getFirst())));
        var invalid = patcher.apply(created, "b", "b", List.of(new ColumnEdit(DATE, "2025-02-29")));
        reject(() -> FormSubmissionValidator.validate(bindings, created, invalid, false, true, extensions));

        // Preserve nulls, unknown values, omitted flags and conflicting imported choices.
        columns.put("c_pName", null);
        columns.put(DATE, "legacy");
        columns.put("extraColumn", "preserved");
        if (columns.containsKey("c_APGAR1min")) columns.put("c_APGAR1min", "99");
        flags.put(independent.get(0), null);
        flags.put(independent.get(1), false);
        flags.put("extraFlag", true);
        if (!bindings.groups().isEmpty()) {
            for (String key : bindings.groups().getFirst()) flags.put(key, true);
        }
        var original = new LegacyFormValues(columns, flags, Map.of("other", "untouched"));
        var before = ASSEMBLER.assemble(bindings, original, keys, extensions);
        check(!before.record().containsKey("extraColumn") && !before.record().containsKey("extraFlag")
                && !before.record().containsKey(independent.get(2))
                && Boolean.FALSE.equals(before.record().get(independent.get(1)))
                && before.record().containsKey(independent.getFirst()) && before.record().get(independent.getFirst()) == null
                && "unrecognized".equals(before.issues().get(DATE)), "Lost value state or leaked unmapped data");
        if (!bindings.groups().isEmpty()) {
            for (String key : bindings.groups().getFirst()) {
                check("conflict".equals(before.issues().get(key)), "Historical conflict suppressed");
            }
        }
        var updated = patcher.apply(original, "c", "c", List.of(new ColumnEdit(MEMO, CHANGE)));
        FormSubmissionValidator.validate(bindings, original, updated, false, false, extensions);
        var after = ASSEMBLER.assemble(bindings, updated, keys, extensions);
        columns.put(MEMO, CHANGE);
        check(updated.equals(new LegacyFormValues(columns, flags, original.extensions()))
                && before.issues().equals(after.issues()) && CHANGE.equals(after.record().get(MEMO))
                && !CHANGE.equals(original.columns().get(MEMO)), "Unrelated edit changed imported history");

        if (!extensions.isEmpty()) {
            var noteEdits = extensions.stream().map(k -> new ExtensionEdit(k, CHANGE)).toList();
            var noStore = new LegacyPatchService(Set.of(MEMO), Set.of(), List.of());
            reject(() -> noStore.apply(updated, "d", "d", noteEdits));
            var withNotes = patcher.apply(updated, "d", "d", noteEdits);
            FormSubmissionValidator.validate(bindings, updated, withNotes, false, false, extensions);
            var notes = ASSEMBLER.assemble(bindings, withNotes, keys, extensions);
            for (String key : extensions) {
                check(!after.record().containsKey(key) && CHANGE.equals(notes.record().get(key)), "Note lost");
            }
        }
        System.out.printf("PASS %s, %d keys, %d extension fields, synthetic first save and historical reopen%n",
                bindings.id(), bindings.fields().size(), extensions.size());
    }

    private static void reject(Runnable attempt) {
        try {
            attempt.run();
            throw new AssertionError("Unsafe save accepted");
        } catch (IllegalArgumentException expected) {
            check(expected.getCause() == null, "Unexpected diagnostic content");
        }
    }

    private static void check(boolean result, String diagnostic) {
        if (!result) throw new AssertionError(diagnostic);
    }
}
