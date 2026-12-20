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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeFormPageAssembler;
import io.github.carlos_emr.carlos.form.structured.assembler.NativeScreenSpecification;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormRegistry.Definition;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class NativeFormCatalogIntegrationTest {
    private static final String ROOT = System.getProperty("carlos.forms.test.root");
    private static final Path CATALOG = Path.of("docs/native-forms/qualification-catalog.json").toAbsolutePath();

    private static ObjectNode walkPolicy(ObjectMapper mapper) throws IOException {
        var policy = mapper.createObjectNode().put("format", 2);
        var entries = policy.putArray("releases");
        for (var candidate : mapper.readTree(CATALOG.toFile()).required("releases")) {
            if ("2minwalk".equals(candidate.required("id").textValue())) entries.add(candidate);
        }
        assertThat(entries.size()).isOne();
        return policy;
    }

    @Test
    void removedOptionalPackageOnlyAllowsKnownUnpinnedHistory(@TempDir Path dir) throws IOException {
        var registry = new NativeFormRegistry();
        var mapper = new ObjectMapper();
        var policy = walkPolicy(mapper);
        var entry = (ObjectNode) policy.required("releases").required(0);
        entry.put("required", false);
        var file = dir.resolve("catalog.json");
        mapper.writeValue(file.toFile(), policy);
        String catalog = file.toString();
        Path active = Files.createDirectory(dir.resolve("forms"));
        String root = active.toString();
        String view = "form2minwalk";
        copyPackage(Path.of(ROOT, "2minwalk"), active.resolve("2minwalk"));
        var installed = registry.lookup(view, root, catalog, null).orElseThrow();
        String table = installed.table();
        Files.move(active.resolve("2minwalk"), dir.resolve("removed"));

        var ledger = mock(NativeFormLedger.class);
        when(ledger.hasReferences(table, 42, 17)).thenReturn(true);
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(NativeFormLedger.class)).thenReturn(ledger);
            assertThat(registry.chartLookup(view, 43, 18, root, catalog)).isEmpty();
            verify(ledger).hasReferences(table, 43, 18);
            assertThatThrownBy(() -> registry.chartLookup(view, 42, 17, root, catalog))
                    .isInstanceOf(IOException.class).hasMessageContaining("Referenced");
            assertThatThrownBy(() -> registry.chartLookup(view, 43, 0, root, catalog))
                    .isInstanceOf(IOException.class).hasMessageContaining("Previously installed");
            assertThatThrownBy(() -> registry.chartLookup(view, 0, 18, root, catalog))
                    .isInstanceOf(IOException.class).hasMessageContaining("Previously installed");
            Files.createDirectory(active.resolve("2minwalk"));
            assertThatThrownBy(() -> registry.chartLookup(view, 43, 18, root, catalog))
                    .isInstanceOf(IOException.class);
            Files.delete(active.resolve("2minwalk"));
            entry.put("required", true);
            mapper.writeValue(file.toFile(), policy);
            assertThatThrownBy(() -> registry.chartLookup(view, 43, 18, root, catalog))
                    .isInstanceOf(IOException.class).hasMessageContaining("Required");
        }
    }

    @Test
    void requiresApprovedActiveDigestAndPreservesLegacyPolicy(@TempDir Path dir) throws IOException {
        var mapper = new ObjectMapper();
        var policy = walkPolicy(mapper);
        var entry = (ObjectNode) policy.required("releases").required(0);
        var file = dir.resolve("catalog.json");
        var base = Files.createDirectory(dir.resolve("active"));
        String approved = entry.required("manifests").required(0).textValue();
        entry.remove("active");
        mapper.writeValue(file.toFile(), policy);
        assertThatThrownBy(() -> NativeFormCatalog.read(base, file.toString())).isInstanceOf(IOException.class);
        for (var invalid : List.of("unknown", "0".repeat(64))) {
            entry.put("active", invalid);
            mapper.writeValue(file.toFile(), policy);
            assertThatThrownBy(() -> NativeFormCatalog.read(base, file.toString())).isInstanceOf(IOException.class);
        }
        entry.put("active", approved);
        mapper.writeValue(file.toFile(), policy);
        assertThat(NativeFormCatalog.read(base, file.toString()).get("form2minwalk").active()).isEqualTo(approved);

        // A format downgrade cannot silently discard a version pin.
        policy.put("format", 1);
        mapper.writeValue(file.toFile(), policy);
        assertThatThrownBy(() -> NativeFormCatalog.read(base, file.toString())).isInstanceOf(IOException.class);
        entry.remove("active");
        mapper.writeValue(file.toFile(), policy);
        assertThat(NativeFormCatalog.read(base, file.toString()).get("form2minwalk").active()).isNull();
        assertThat(new NativeFormRegistry().lookup("form2minwalk", ROOT, file.toString(), null)).isPresent();
    }

    @Test
    void archivedDigestCanReadHistoryButCannotStartNewRecords(@TempDir Path dir)
            throws IOException, NoSuchAlgorithmException {
        var mapper = new ObjectMapper();
        var policy = walkPolicy(mapper);
        var entry = (ObjectNode) policy.required("releases").required(0);
        var file = dir.resolve("catalog.json");
        var base = Files.createDirectory(dir.resolve("active"));
        var source = Path.of(ROOT, "2minwalk");
        var live = base.resolve("2minwalk");
        copyPackage(source, live);
        var manifest = live.resolve("manifest.json");
        var digest = MessageDigest.getInstance("SHA-256");
        var bytes = Files.readAllBytes(manifest);
        var current = HexFormat.of().formatHex(digest.digest(bytes));

        // Change only whitespace to obtain a distinct digest without invalidating Questionnaire versions.
        var older = java.util.Arrays.copyOf(bytes, bytes.length + 1);
        older[bytes.length] = '\n';
        var archived = HexFormat.of().formatHex(digest.digest(older));
        entry.putArray("manifests").add(archived).add(current);
        entry.put("active", current);
        mapper.writeValue(file.toFile(), policy);

        var registry = new NativeFormRegistry();
        var active = registry.lookup("form2minwalk", base.toString(), file.toString(), null).orElseThrow();
        assertThat(active.digest()).isEqualTo(current);
        assertThat(NativeFormRegistry.preflight(base, file)).isOne();
        var historical = new Release("2minwalk", active.bindings().edition(), archived);
        var directory = Files.createDirectories(dir.resolve("active.archive").resolve(archived)).resolve("2minwalk");
        copyPackage(source, directory);
        // An otherwise approved current release cannot substitute for the referenced archive.
        assertThatThrownBy(() -> registry.lookup("form2minwalk", base.toString(), file.toString(), historical))
                .isInstanceOf(IOException.class).hasMessageContaining("expected digest");
        Files.write(directory.resolve("manifest.json"), older);
        var prior = registry.lookup("form2minwalk", base.toString(), file.toString(), historical).orElseThrow();
        assertThat(prior.release()).isEqualTo(historical);

        Files.write(manifest, older);
        assertThatThrownBy(() -> registry.lookup("form2minwalk", base.toString(), file.toString(), null))
                .isInstanceOf(IOException.class).hasMessageContaining("expected digest");
        assertThatThrownBy(() -> NativeFormRegistry.preflight(base, file))
                .isInstanceOf(IOException.class).hasMessageContaining("expected digest");
    }

    private static void copyPackage(Path source, Path target) throws IOException {
        try (var entries = Files.walk(source)) {
            for (var path : entries.toList()) Files.copy(path, target.resolve(source.relativize(path)));
        }
    }

    @Test
    void enforcesIndependentPolicyAndFourthFormWithoutCompiledEnrollment(@TempDir Path dir) throws IOException {
        var registry = new NativeFormRegistry();
        assertThat(registry.lookup("formfalls", ROOT)).isEmpty();
        var d = registry.lookup("formfalls", ROOT, CATALOG.toString(), null).orElseThrow();
        assertThat(d.bindings().fields()).hasSize(11);
        var empty = new LegacyFormValues(Map.of(), Map.of(), Map.of());
        assertThat(d.requiresCompletion("save", empty)).isFalse();
        assertThat(d.requiresCompletion("saveExit", empty)).isTrue();
        var mapper = new ObjectMapper();
        var catalog = mapper.readTree(CATALOG.toFile());
        var altered = dir.resolve("host.json");
        for (var entry : catalog.path("releases")) {
            if ("falls-history".equals(entry.path("id").textValue())) {
                ((ObjectNode)entry).putArray("manifests").add("0".repeat(64));
            }
        }
        mapper.writeValue(altered.toFile(), catalog);
        assertThatThrownBy(() -> registry.lookup("formfalls", ROOT, altered.toString(), null))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> new NativeFormRegistry().lookup("formfalls", dir.toString(),
                CATALOG.toString(), null)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> NativeFormCatalog.read(dir, altered.toString())).isInstanceOf(IOException.class);
        Files.writeString(altered, "{\"format\":1,\"format\":1,\"releases\":[]}");
        assertThatThrownBy(() -> registry.lookup("formfalls", ROOT, altered.toString(), null))
                .isInstanceOf(IOException.class);
    }

    @Test
    void verifiedOriginSelectsWordingAndPreservesBoundColumns() throws IOException {
        var d = new NativeFormRegistry().lookup("form2minwalk", ROOT, CATALOG.toString(), null).orElseThrow();
        var historical = NativeFormRegistry.historical(d, Optional.of(new Release("2minwalk-o19", "5036", d.digest())));
        assertThat(historical.bindings().id()).isEqualTo("2minwalk-o19");
        assertThat(historical.json()).contains("5X");
        assertThat(historical.bindings().fields()).extracting("key")
                .containsExactlyInAnyOrderElementsOf(d.bindings().fields().stream().map(field -> (Object)field.key()).toList());
        assertThatThrownBy(() -> NativeFormRegistry.historical(d, Optional.of(new Release("2minwalk", "9999", d.digest()))))
                .isInstanceOf(IOException.class);
    }

    @Test
    void sf36DistinguishesNewAndUnmarkedAnswersWithoutChangingTheStoredBindings() throws IOException {
        var current = new NativeFormRegistry().lookup("formSF36", ROOT, CATALOG.toString(), null).orElseThrow();
        assertThat(current.table()).isEqualTo("formSF36");
        assertThat(current.unmarked()).isEqualTo("unmarked");
        assertThat(current.release()).isEqualTo(new Release("sf36", "legacy", current.digest()));
        var history = NativeFormRegistry.historical(current, Optional.empty());
        assertThat(history.release()).isEqualTo(new Release("sf36", "legacy-unmarked", current.digest()));
        assertThat(history.bindings().fields()).hasSize(204).containsExactlyElementsOf(current.bindings().fields());
        assertThat(history.bindings().groups()).isEqualTo(current.bindings().groups());
        assertThat(history.bindings().pageCompletion()).isEqualTo(current.bindings().pageCompletion());

        // A continuation carries the selected edition. Neither a chart ID nor the answer can identify the prompt.
        assertThat(NativeFormRegistry.historical(current, Optional.of(current.release()))).isEqualTo(current);
        var continued = NativeFormRegistry.historical(current, Optional.of(history.release()));
        assertThat(continued.release()).isEqualTo(history.release());
        assertThat(continued.json()).isEqualTo(history.json());
        var unknown = new Release("sf36", "unknown", current.digest());
        assertThatThrownBy(() -> NativeFormRegistry.historical(current, Optional.of(unknown)))
                .isInstanceOf(IOException.class);

        var defaults = new Properties();
        defaults.setProperty("demographic_no", "42");
        defaults.setProperty("studyID", "Example");
        defaults.setProperty("formCreated", "2026/01/10");
        var fresh = RehabSnapshot.initial(RehabAdapter.type(current), 42, 17, defaults);
        var flags = new HashMap<>(fresh.values().flags());
        flags.put("Q5aAll", true);
        flags.put("Q5bNone", null);
        var columns = new HashMap<>(fresh.values().columns());
        columns.put("Q5cCmt", "Original comment");
        var answers = new LegacyFormValues(columns, flags, Map.of());
        var saved = new RehabSnapshot(42, 17, 17, fresh.created(), fresh.studyId(), answers, Map.of());
        assertSf36Prompt(current, fresh, "editor", "form.sf36.q5Prompt");
        assertSf36Prompt(history, saved, "", "form.sf36.q5Unmarked");
        assertSf36Prompt(continued, saved, "editor", "form.sf36.q5Unmarked");
    }

    private static void assertSf36Prompt(Definition definition, RehabSnapshot snapshot, String editor, String key)
            throws IOException {
        var paths = definition.asset("assets/screen.json").required("accessibleNames");
        String prompt = paths.required("Q5aAll").required(0).textValue();
        var labels = definition.asset("assets/presentation.json").required("labels");
        assertThat(labels.required(prompt).required(0).textValue()).isEqualTo(key);
        var fields = definition.bindings().fields().stream().filter(f -> f.key().startsWith("Q5")).toList();
        assertThat(fields).hasSize(18);
        var assembler = new NativeFormPageAssembler();
        var mapper = new ObjectMapper();
        String source = mapper.readTree(definition.json()).at(prompt).textValue().strip();
        assertThat(source).isEqualTo(ResourceBundle.getBundle("oscarResources", Locale.ENGLISH).getString(key));
        if (snapshot.source() == 0) {
            assertThat(source).contains("emotional problems").doesNotContain("physical health");
        } else {
            assertThat(source).contains("unknown", "physical health", "emotional problems");
        }
        for (var locale : List.of(Locale.ENGLISH, Locale.CANADA_FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            String expected = ResourceBundle.getBundle("oscarResources", locale).getString(key);
            var page = assembler.assemble(definition, snapshot, editor, locale);
            var data = mapper.readTree(page.scriptData());
            assertThat(data.required("readOnly").booleanValue()).isEqualTo(editor.isEmpty());
            assertThat(data.required("definition").at(prompt).textValue().strip()).isEqualTo(expected);
            var names = data.at("/context/accessibleNames");
            for (var field : fields) {
                assertThat(names.required(field.key()).textValue()).startsWith(expected + " ");
            }
            if (snapshot.source() > 0) {
                assertThat(data.at("/record/Q5aAll").booleanValue()).isTrue();
                assertThat(data.at("/record/Q5bNone").isNull()).isTrue();
                assertThat(data.at("/record/Q5cCmt").textValue()).isEqualTo("Original comment");
            }
        }
    }

    @Test
    void caregiverSf36KeepsItsOwnTableAndEmotionalPromptForUnmarkedHistory() throws IOException {
        var caregiver = new NativeFormRegistry().lookup("formSF36caregiver", ROOT, CATALOG.toString(), null)
                .orElseThrow();
        assertThat(caregiver.table()).isEqualTo("formSF36Caregiver");
        assertThat(caregiver.release()).isEqualTo(new Release("caregiver-sf36", "legacy", caregiver.digest()));
        assertThat(NativeFormRegistry.historical(caregiver, Optional.empty())).isEqualTo(caregiver);
        assertThat(caregiver.json()).contains("how well you are able")
                .doesNotContain("card card-body bg-body-tertiary");
        var screen = caregiver.asset("assets/screen.json");
        var mapper = new ObjectMapper();
        var names = NativeScreenSpecification.project(screen, mapper.readTree(caregiver.json()));
        String question = mapper.valueToTree(names).at("/accessibleNames/Q5aAll").textValue();
        assertThat(question).contains("emotional problems").doesNotContain("physical health", "unknown");
        var patient = new Release("sf36", "legacy-unmarked", caregiver.digest());
        assertThatThrownBy(() -> NativeFormRegistry.historical(caregiver, Optional.of(patient)))
                .isInstanceOf(IOException.class);
    }

    @Test
    void disallowsAmbiguousHistoricalOriginAndBadPageOrder(@TempDir Path dir) throws IOException {
        var registry = new NativeFormRegistry();
        var d = registry.lookup("form2minwalk", ROOT).orElseThrow();
        assertThatThrownBy(() -> NativeFormRegistry.historical(d, Optional.empty())).isInstanceOf(IOException.class);
        var mapper = new ObjectMapper();
        var policy = mapper.readTree(CATALOG.toFile());
        var altered = dir.resolve("host.json");
        for (var row : policy.get("releases")) {
            if (!row.get("id").asText().equals("bc-ar-2020")) continue;
            var views = (com.fasterxml.jackson.databind.node.ArrayNode)row.get("views");
            var one = views.get(0);
            views.set(0, views.get(1));
            views.set(1, one);
            mapper.writeValue(altered.toFile(), policy);
            assertThatThrownBy(() -> registry.lookup("formBCAR2020pg1", ROOT, altered.toString(), null))
                    .isInstanceOf(IOException.class);
            views.remove(1);
            mapper.writeValue(altered.toFile(), policy);
            assertThatThrownBy(() -> registry.lookup("formBCAR2020pg2", ROOT, altered.toString(), null))
                    .isInstanceOf(IOException.class);
        }
    }

    @Test
    void pageDestinationsUseOnlyOrderedHostRoutes() throws IOException {
        var d = new NativeFormRegistry().lookup("formBCAR2020pg4", ROOT, CATALOG.toString(), null).orElseThrow();
        assertThat(d.pageLink("1")).isEqualTo("formBCAR2020pg1.jsp");
        assertThat(d.pageLink("6")).isEqualTo("formBCAR2020Attachments.jsp");
        for (var value : new String[]{"0", "7", "-1", "01", "a.jsp", "1?formId=2"}) {
            assertThatThrownBy(() -> d.pageLink(value)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
