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
    private static final String RISK_VIEW = "formselfadministered";
    private static final String RISK_ID = "risk-assessment";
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
    void walkKeepsVerifiedInstructionsSeparateFromUnmarkedObservations() throws IOException {
        var current = studyEdition("form2minwalk", "2minwalk", 16);
        var unmarked = NativeFormRegistry.historical(current, Optional.empty());
        assertThat(current.json()).contains("Stand 5X", "ending with standing", "without using arms",
                "When the respondent starts", "1 to 4 digits and one decimal place");
        assertThat(unmarked.json()).contains("number of chair stands", "arm use criterion unknown")
                .doesNotContain("Stand 5X");
        assertStudyLabels(current, Map.of("Q3Unable", "form.2MinWalk.stable.unableToStand"));
        assertStudyLabels(unmarked, Map.of("Q3Unable", "form.2MinWalk.unmarked.unableToStand"));

        var older = new Release("2minwalk-o19", "5036", current.digest());
        var verified = NativeFormRegistry.historical(current, Optional.of(older));
        assertThat(verified.release()).isEqualTo(older);
        assertThat(verified.json()).contains("Stand 5X", "####.#").doesNotContain("arm use criterion unknown");
    }

    @Test
    void homeFastRetainsTheLightingCriteriaAndAllThreeAnswerStates() throws IOException {
        var current = studyEdition("formhomefalls", "home-fast", 63);
        var unmarked = NativeFormRegistry.historical(current, Optional.empty());
        assertThat(current.json()).contains("inside and outside", "home environment at night", "well lit at night");
        assertThat(unmarked.json()).contains("original assessment instructions are unknown",
                "presence or adequacy of lighting");
        assertStudyLabels(current, lightingAnswers("form.homeFalls.stable.q9"));
        assertStudyLabels(unmarked, lightingAnswers("form.homeFalls.unmarked.q9"));
    }

    private static Map<String, String> lightingAnswers(String prompt) {
        return Map.of("lighting9Y", prompt, "lighting9N", prompt, "lighting9NA", prompt);
    }

    @Test
    void internetLocationPromptKeepsItsTextBoxAndOriginalPunctuation() throws IOException {
        var current = new NativeFormRegistry().lookup("formInternetAccess", ROOT, CATALOG.toString(), null).orElseThrow();
        assertThat(current.bindings().fields()).hasSize(12);
        assertThat(current.json()).contains("Other; Specify where:");
        assertThat(NativeFormRegistry.historical(current, Optional.empty())).isEqualTo(current);
        assertStudyLabels(current, Map.of("internetOtherTx", "form.internetAccess.stable.specifyWhere"));
    }

    @Test
    void riskAssessmentNeverInfersARecallPeriodFromSavedAnswers() throws IOException {
        var current = studyEdition(RISK_VIEW, RISK_ID, 27);
        var unmarked = NativeFormRegistry.historical(current, Optional.empty());
        assertThat(current.json()).contains("previous 12 months", "stayed overnight", "physician or clinic",
                "did you have diabetes", "Have you ever had", "for a few days").doesNotContain("last month");
        assertThat(unmarked.json()).contains("wording of questions 2, 3, 4, 5 and 7 is unknown",
                "previous 12 months", "last month", "at the time of the questionnaire");
        assertStudyLabels(current, riskLabels("form.selfAdministered.stable."));
        assertStudyLabels(unmarked, riskLabels("form.selfAdministered.unmarked."));
    }

    private static Map<String, String> riskLabels(String prefix) {
        return Map.of("stayInHospNo", prefix + "q2", "visitPhy1", prefix + "q3", "diabetesY", prefix + "q4",
                "heartDiseaseY", prefix + "q5", "relativeTakeCareY", prefix + "q7");
    }

    @Test
    void riskAssessmentRequiresTheExactEarlierManifestForMarkedOneMonthVisits() throws IOException {
        var registry = new NativeFormRegistry();
        var approved = NativeFormCatalog.read(Path.of(ROOT), CATALOG.toString()).get(RISK_VIEW);
        // These three earlier CARLOS editions all use one month and the same storage columns.
        for (var digest : List.of(
                "ab997fdd5eb8c309dc4ee2c2b8f2f008379b5fad83d241e62bdf601557fe98cb",
                "4773e12b19cc0decc78a863dfe10f65bc77f47fc680abcff05f30a89021d60c2",
                "3f5546978cec2e3513219f415f4c39860871a55f6dc0b697448fa99bcf05261e")) {
            assertThat(approved.manifests()).contains(digest);
            assertThat(approved.active()).isNotEqualTo(digest);
            var earlier = new Release(RISK_ID, "legacy", digest);
            var root = Path.of(ROOT);
            var archive = root.resolveSibling(root.getFileName() + ".archive").resolve(digest);
            if (Files.notExists(archive)) {
                // An installation with only the current content must refuse a marked older visit.
                assertThatThrownBy(() -> registry.lookup(RISK_VIEW, ROOT, CATALOG.toString(), earlier))
                        .isInstanceOf(IOException.class);
            } else {
                var prior = registry.lookup(RISK_VIEW, ROOT, CATALOG.toString(), earlier).orElseThrow();
                assertThat(prior.release()).isEqualTo(earlier);
                assertThat(prior.json()).contains("last month", "Do you have diabetes?", "Does a relative take care")
                        .doesNotContain("previous 12 months");
                // Risk 1.1.0 predates the screen asset. It still supplies every displayed prompt.
                assertThat(prior.assets().containsKey("assets/screen.json"))
                        .isEqualTo(!digest.equals("3f5546978cec2e3513219f415f4c39860871a55f6dc0b697448fa99bcf05261e"));
                assertStudyLabels(prior, riskLabels("form.selfAdministered."));
            }
        }
    }

    private static Definition studyEdition(String view, String id, int count) throws IOException {
        var current = new NativeFormRegistry().lookup(view, ROOT, CATALOG.toString(), null).orElseThrow();
        assertThat(current.release()).isEqualTo(new Release(id, "legacy", current.digest()));
        assertThat(current.unmarked()).isEqualTo("unmarked");
        assertThat(NativeFormRegistry.historical(current, Optional.of(current.release()))).isEqualTo(current);
        var unmarked = NativeFormRegistry.historical(current, Optional.empty());
        assertThat(unmarked.release()).isEqualTo(new Release(id, "legacy-unmarked", current.digest()));
        assertThat(unmarked.bindings().fields()).hasSize(count).containsExactlyElementsOf(current.bindings().fields());
        assertThat(unmarked.bindings().groups()).isEqualTo(current.bindings().groups());
        assertThat(unmarked.bindings().pageCompletion()).isEqualTo(current.bindings().pageCompletion());
        var continued = NativeFormRegistry.historical(current, Optional.of(unmarked.release()));
        assertThat(continued.release()).isEqualTo(unmarked.release());
        assertThat(continued.json()).isEqualTo(unmarked.json());
        return current;
    }

    private static void assertStudyLabels(Definition definition, Map<String, String> keys) throws IOException {
        var defaults = new Properties();
        defaults.setProperty("demographic_no", "42");
        defaults.setProperty("studyID", "Example");
        defaults.setProperty("formCreated", "2026/01/10");
        var fresh = RehabSnapshot.initial(RehabAdapter.type(definition), 42, 17, defaults);
        var saved = new RehabSnapshot(42, 17, 17, fresh.created(), fresh.studyId(), fresh.values(), Map.of());
        var assembler = new NativeFormPageAssembler();
        var mapper = new ObjectMapper();
        for (var locale : List.of(Locale.ENGLISH, Locale.CANADA_FRENCH, Locale.of("es"), Locale.of("pl"),
                Locale.of("pt", "BR"))) {
            var bundle = ResourceBundle.getBundle("oscarResources", locale);
            var data = mapper.readTree(assembler.assemble(definition, saved, "", locale).scriptData());
            assertThat(data.required("readOnly").booleanValue()).isTrue();
            var names = data.at("/context/accessibleNames");
            var presentation = definition.asset("assets/presentation.json").required("labels");
            boolean hasScreen = definition.assets().containsKey("assets/screen.json");
            assertThat(names.isObject()).isEqualTo(hasScreen);
            for (var label : keys.entrySet()) {
                String expected = bundle.getString(label.getValue()).replaceAll("\\s+", " ").strip();
                var targets = presentation.propertyStream()
                        .filter(entry -> entry.getValue().valueStream().anyMatch(token -> label.getValue().equals(token.textValue())))
                        .map(Map.Entry::getKey).toList();
                assertThat(targets).hasSize(1);
                assertThat(data.required("definition").at(targets.getFirst()).textValue()).contains(expected);
                if (hasScreen) assertThat(names.required(label.getKey()).textValue()).contains(expected);
            }
        }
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
    void bundledRoutesPinQualifiedReleasesAndKeepWalkHistoryUnmarked() throws IOException {
        var bundled = NativeFormCatalog.read(null, null);
        var qualified = NativeFormCatalog.read(Path.of(ROOT), CATALOG.toString());
        assertThat(bundled.keySet()).containsExactlyInAnyOrder("form2minwalk", "formInternetAccess", "formtreatmentpref");
        for (var entry : bundled.entrySet()) {
            var route = entry.getValue();
            var expected = qualified.get(entry.getKey());
            assertThat(route.required()).isFalse();
            assertThat(route.active()).isNotNull().isEqualTo(expected.active());
            assertThat(route.manifests()).isEqualTo(expected.manifests());
            assertThat(route.unmarked()).isEqualTo(expected.unmarked());
        }
        var current = new NativeFormRegistry().lookup("form2minwalk", ROOT).orElseThrow();
        var unmarked = NativeFormRegistry.historical(current, Optional.empty());
        assertThat(unmarked.release()).isEqualTo(new Release("2minwalk", "legacy-unmarked", current.digest()));
        assertThat(unmarked.json()).contains("arm use criterion unknown").doesNotContain("Stand 5X");
    }

    @Test
    void disallowsAmbiguousHistoricalOriginAndBadPageOrder(@TempDir Path dir) throws IOException {
        var registry = new NativeFormRegistry();
        var mapper = new ObjectMapper();
        var altered = dir.resolve("host.json");
        var walk = walkPolicy(mapper);
        ((ObjectNode) walk.required("releases").required(0)).remove("unmarked");
        mapper.writeValue(altered.toFile(), walk);
        var d = registry.lookup("form2minwalk", ROOT, altered.toString(), null).orElseThrow();
        assertThatThrownBy(() -> NativeFormRegistry.historical(d, Optional.empty())).isInstanceOf(IOException.class);

        var policy = mapper.readTree(CATALOG.toFile());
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
