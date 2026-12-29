/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.catalog;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("Command line check of packages")
class VerifyFormsMainUnitTest {
    @TempDir
    private Path root;
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    private int run(String... arguments) {
        output.reset();
        return new VerifyFormsMain(SamplePackage.compiler()).run(new PrintStream(output, true, StandardCharsets.UTF_8), arguments);
    }

    private JsonNode json() throws IOException {
        return new ObjectMapper().readTree(output.toByteArray());
    }

    @Test
    @DisplayName("should list every package of a sound generation")
    void shouldAnswerZero_forSoundGeneration() throws IOException {
        var generation = SampleGeneration.ofSamples(root);
        assertThat(run("verify", generation.directory().toString(), "--json")).isZero();
        assertThat(json().get("format").intValue()).isEqualTo(1);
        assertThat(json().get("generation").textValue()).isEqualTo(generation.name());
        assertThat(json().get("problems")).isEmpty();
        assertThat(json().at("/packages/1")).isEqualTo(SamplePackage.parse("{'id': 'shape-map', 'release': '2.1.0', 'manifest': '"
                + generation.line(1).get("manifest").textValue() + "', 'state': 'AVAILABLE', 'detail': null}"));
        assertThat(run("verify", generation.directory().toString())).isZero();
        assertThat(output.toString(StandardCharsets.UTF_8)).isEqualTo("AVAILABLE visit-check 1.0.0\nAVAILABLE shape-map 2.1.0\n");
    }

    @Test
    @DisplayName("should name file, place and rule of a damaged package and of an undescribed source")
    void shouldAnswerOne_forPackageProblems() throws IOException {
        var generation = new SampleGeneration(root, 1);
        String visit = generation.add(SamplePackage.of("visit-check").set("behaviour", "/calculations/0/item", "'nothing'"), "active", _ -> { });
        generation.add(SamplePackage.of("shape-map"), "active", line -> {
            SampleGeneration.grantShapes(line);
            line.withArray("sources").add("elsewhere");
        });
        generation.write();
        assertThat(run("verify", generation.directory().toString(), "--json")).isEqualTo(1);
        assertThat(json().at("/packages/0/state").textValue()).isEqualTo("INVALID");
        assertThat(json().at("/problems/0")).isEqualTo(SamplePackage.parse("{'file': 'assets/behaviour.json', 'pointer': '/calculations/0/item', 'rule': 'REFERENCE',"
                + " 'message': 'Unknown question \\'nothing\\'', 'id': 'visit-check', 'manifest': '" + visit + "'}"));
        assertThat(json().at("/problems/1/file").textValue()).isEqualTo("inventory.json");
        assertThat(json().at("/problems/1/message").textValue()).contains("elsewhere").doesNotContain("fakeShapes");
    }

    private SampleGeneration shapes(String directory, String state, Consumer<ObjectNode> source) throws IOException {
        var generation = new SampleGeneration(root.resolve(directory), 1);
        generation.add(SamplePackage.of("shape-map"), state, SampleGeneration::grantShapes);
        generation.write();
        Path file = generation.directory().resolve("inventory.json");
        var inventory = (ObjectNode) new ObjectMapper().readTree(file.toFile());
        source.accept((ObjectNode) inventory.at("/sources/0"));
        Files.writeString(file, inventory.toString());
        return generation;
    }

    private static ObjectNode relation(ObjectNode source, String role) {
        return (ObjectNode) source.at("/relations/" + role);
    }

    /** The site would install the form, and nobody could open it. The storage refuses with the same words. */
    @Test
    @DisplayName("should compare what a package stores with what the site grants its source")
    void shouldAnswerOne_forGrantsThatDoNotFit() throws IOException {
        var changes = new LinkedHashMap<String, Consumer<ObjectNode>>();
        changes.put("does not accept new records", source -> source.put("write", "none"));
        changes.put("fakeShapes does not accept new records", source -> source.put("write", "frozen"));
        changes.put("Source fakeShapes does not accept new records", source -> source.remove("write"));
        changes.put("relation record", source -> relation(source, "record").put("id", "other"));
        changes.put("relation record as", source -> relation(source, "record").put("patient", "other"));
        changes.put("relation cells", source -> ((ObjectNode) source.get("relations")).set("cell", ((ObjectNode) source.get("relations")).remove("cells")));
        changes.put("relation cells as", source -> relation(source, "cells").put("owner", "other"));
        changes.put("relation cells as mapped", source -> relation(source, "cells").put("patient", "demographic_no"));
        changes.put("relation marks", source -> relation(source, "marks").withObject("match").put("form_class", "Other"));
        for (var change : changes.entrySet()) {
            var generation = shapes(change.getKey(), "active", change.getValue());
            assertThat(run("verify", generation.directory().toString(), "--json")).as(change.getKey()).isEqualTo(1);
            assertThat(json().at("/packages/0/state").textValue()).isEqualTo("STORAGE_MISMATCH");
            assertThat(json().get("problems")).singleElement().satisfies(problem -> {
                assertThat(problem.get("message").textValue()).startsWith("Source fakeShapes does not ").contains(change.getKey());
                assertThat(problem.get("rule").textValue() + ' ' + problem.get("file").textValue() + ' ' + problem.get("pointer").textValue()).isEqualTo("NOT_GRANTED inventory.json /sources/0");
            });
        }
    }

    @Test
    @DisplayName("should compare an older presentation with what the site grants, too")
    void shouldAnswerOne_forGrantsThatDoNotFitAnOlderPresentation() throws IOException {
        for (String column : List.of("ID", "other")) {
            var content = SamplePackage.of("shape-map").alternate("earlier", _ -> { }).set("registration", "/presentations", "[{'alternate': 'earlier', 'origins': ['oscar19']}]");
            var older = (ObjectNode) content.json("assets/storage.json");
            ((ObjectNode) older.get("record")).put("id", column);
            content.file("assets/storage-earlier.json", older.toString().getBytes(StandardCharsets.UTF_8))
                    .attachment("assets/questionnaire-earlier.json", root -> root.withObject("/companions/storage").put("path", "assets/storage-earlier.json"));
            var generation = new SampleGeneration(root.resolve(column), 1);
            generation.add(content, "active", SampleGeneration::grantShapes);
            generation.write();
            assertThat(run("verify", generation.directory().toString(), "--json")).as(column).isEqualTo(column.equals("ID") ? 0 : 1);
            if (column.equals("ID")) assertThat(json().get("problems")).isEmpty();
            else assertThat(json().get("problems")).singleElement().satisfies(problem -> assertThat(problem.get("message").textValue()).contains("fakeShapes", "relation record"));
        }
    }

    @Test
    @DisplayName("should say nothing about what only the database knows or what the package does not need")
    void shouldAnswerZero_forGrantsThatFit() throws IOException {
        var known = shapes("known", "active", source -> relation(source, "record").remove(List.of("id", "patient")));
        assertThat(run("verify", known.directory().toString())).isZero();
        var kept = shapes("kept", "history", source -> source.put("write", "none"));
        assertThat(run("verify", kept.directory().toString())).isZero();
        // Each province can have its own description of a source.
        var province = shapes("province", "active", source -> { });
        Path file = province.directory().resolve("inventory.json");
        var inventory = (ObjectNode) new ObjectMapper().readTree(file.toFile());
        var other = (ObjectNode) inventory.at("/sources/0").deepCopy();
        relation(other, "cells").put("owner", "other");
        other.putArray("provinces").add("BC");
        inventory.withArray("sources").insert(0, other);
        Files.writeString(file, inventory.toString());
        assertThat(run("verify", province.directory().toString())).isZero();
    }

    @Test
    @DisplayName("should refuse a generation in which two packages claim the same thing and name both")
    void shouldAnswerOne_forContestedClaims() throws IOException {
        for (String contest : new String[] {"name \"FakeShapes\"", "address /form/fakeshapes", "source fakeShapes"}) {
            var generation = new SampleGeneration(root.resolve(Integer.toString(contest.hashCode())), 1);
            generation.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
            var other = SamplePackage.of("shape-map").edit("manifest.json", manifest -> manifest.put("id", "shape-copy"))
                    .edit(SamplePackage.QUESTIONNAIRE, form -> form.put("url", "https://carlos-emr.github.io/native-forms/Questionnaire/shape-copy"));
            if (!contest.startsWith("source")) other.file("assets/storage.json", "{\"format\": 1, \"backend\": \"generic\"}".getBytes(StandardCharsets.UTF_8)).set("registration", "/history", "{}");
            other.set("registration", "/aliases", switch (contest.charAt(0)) {
                case 'n' -> "{'classes': ['FakeShapes']}";
                case 'a' -> "{'paths': [{'path': '/form/fakeshapes'}]}";
                default -> "{}";
            });
            generation.add(other, "active", SampleGeneration::grantShapes);
            generation.write();
            assertThat(run("verify", generation.directory().toString(), "--json")).as(contest).isEqualTo(1);
            assertThat(json().get("problems")).as(contest).hasSize(2).allSatisfy(problem -> {
                assertThat(problem.get("rule").textValue()).isEqualTo("INVALID");
                assertThat(problem.get("message").textValue()).isEqualTo("The " + contest + " belongs to several packages: shape-map 2.1.0, shape-copy 2.1.0");
            });
            assertThat(json().get("packages")).allSatisfy(entry -> assertThat(entry.get("state").textValue()).isEqualTo("INVALID"));
        }
    }

    @Test
    @DisplayName("should check releases for earlier records too but accept revoked ones")
    void shouldCheckHistory_butNotRevoked() throws IOException {
        var generation = new SampleGeneration(root, 1);
        generation.add(SamplePackage.of("visit-check").remove("assets/locale/fr.json"), "history", _ -> { });
        generation.add(SamplePackage.of("shape-map"), "revoked", SampleGeneration::grantShapes);
        generation.write();
        assertThat(run("verify", generation.directory().toString(), "--json")).isEqualTo(1);
        assertThat(json().at("/packages/1/state").textValue()).isEqualTo("REVOKED");
        assertThat(json().get("problems")).singleElement().extracting(problem -> problem.get("id").textValue()).isEqualTo("visit-check");
    }

    @Test
    @DisplayName("should report an unreadable policy without a package")
    void shouldAnswerOne_forUnreadablePolicy() throws IOException {
        var generation = SampleGeneration.ofSamples(root);
        Files.writeString(generation.directory().resolve("policy.json"), "[]");
        assertThat(run("verify", generation.directory().toString(), "--json")).isEqualTo(1);
        assertThat(json().at("/problems/0/file").textValue()).isEqualTo("policy.json");
        assertThat(json().at("/problems/0/id").isNull()).isTrue();
        assertThat(json().get("packages")).isEmpty();
    }

    @Test
    @DisplayName("should check single packages for authors")
    void shouldCheckPackages_withoutGeneration() throws IOException {
        assertThat(run("check", SamplePackage.directory("visit-check").toString(), SamplePackage.directory("shape-map").toString(), "--json")).isZero();
        assertThat(json().get("packages")).hasSize(2);
        assertThat(json().get("generation").isNull()).isTrue();
        assertThat(run("check", root.toString())).isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8)).startsWith("UNREADABLE ").contains("manifest.json: is missing");
    }

    @Test
    @DisplayName("should list every problem and hint of an author's package under the name of the author's file")
    void shouldListEverything_forAuthors() throws IOException {
        Path wrong = root.resolve("wrong");
        SamplePackage.of("visit-check").set("behaviour", "/calculations/0/item", "'gone'").set("layout", "/navigation/initial", "'gone'").write(wrong);
        Path odd = root.resolve("odd");
        SamplePackage.of("visit-check").set("assets/locale/fr.json", "/messages/forgotten", "'FAKE'").write(odd);
        assertThat(run("check", wrong.toString(), odd.toString())).isEqualTo(1);
        assertThat(output.toString(StandardCharsets.UTF_8).lines()).containsExactly("INVALID wrong", "  REFERENCE layout.json#/navigation/initial: Unknown page \"gone\"",
                "  REFERENCE behaviour.json#/calculations/0/item: Unknown question \"gone\"", "AVAILABLE visit-check 1.0.0",
                "  HINT locale/fr.json#/messages/forgotten: is used nowhere in the package");
        assertThat(run("check", wrong.toString(), "--json")).isEqualTo(1);
        assertThat(json().get("problems")).hasSize(2);
        assertThat(json().at("/problems/1")).isEqualTo(SamplePackage.parse("{'file': 'assets/behaviour.json', 'pointer': '/calculations/0/item', 'source': 'behaviour.json#/calculations/0/item',"
                + " 'message': 'Unknown question \\'gone\\'', 'id': 'wrong', 'rule': 'REFERENCE', 'manifest': null}"));
        // A hint forbids nothing.
        assertThat(run("check", odd.toString(), "--json")).isZero();
        assertThat(json().get("problems")).isEmpty();
        assertThat(json().at("/hints/0/source").textValue()).isEqualTo("locale/fr.json#/messages/forgotten");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            assets/questionnaire.json!native-layout       | /layout/pages/0/items/1                     | layout.json#/pages/0/items/1
            assets/questionnaire-small.json!native-layout | /layout                                     | alternates/small/layout.json
            assets/questionnaire.json!native-layout       | /companions/behaviour                       |
            assets/questionnaire.json                     | /item/1/item/0/item/2/linkId                | form.json#/pages/1/items/0/items/2/id
            assets/questionnaire.json                     | /item/11/item                               | form.json#/pages/11/items
            assets/questionnaire.json                     | /item/1/item/1/answerOption/3/valueCoding/code | form.json#/pages/1/items/1/options/3/code
            assets/questionnaire-small.json               | /item/1/item/0/extension/0/valueInteger     | alternates/small/form.json#/pages/1/items/0/max
            assets/locale/fr-CA.json                      | /messages/a                                 | locale/fr-CA.json#/messages/a
            assets/small/reports.json                     | /reports/a                                  | alternates/small/reports.json#/reports/a
            manifest.json                                 | /requires                                   |
            """)
    @DisplayName("should know in which file of the author a place of the package was written")
    void shouldFindTheSource_ofPackedPlace(String file, String pointer, String source) {
        assertThat(AuthorPlace.of(file, pointer)).isEqualTo(source);
    }

    @Test
    @DisplayName("should answer two when nothing can be checked")
    void shouldAnswerTwo_forWrongArguments() {
        assertThat(run()).isEqualTo(2);
        assertThat(run("verify")).isEqualTo(2);
        assertThat(run("verify", root.toString(), root.toString())).isEqualTo(2);
        assertThat(run("remove", root.toString())).isEqualTo(2);
        assertThat(run("verify", root.resolve("absent").toString(), "--json")).isEqualTo(2);
        assertThat(output.size()).isZero();
    }
}
