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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class NativeFormQuestionnaireUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String TEMPLATE = """
            {"format":1,"template":{"id":"sample","fields":{
             "a":{"type":"text","page":1},"b":{"type":"select","page":1,"emptyOption":0}},
             "pages":[{"items":["Question"]}]}}
            """;
    private static final String RESOURCE = """
            {"resourceType":"Questionnaire","language":"en","title":"Example","version":"1.0",
             "url":"https://carlos-emr.github.io/native-forms/Questionnaire/sample",
             "status":"draft","experimental":true,"copyright":"Test only",
             "implicitRules":"http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension",
             "modifierExtension":[{"url":"http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension",
              "valueCanonical":"https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout"}],
             "extension":[{"url":"https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout",
              "valueAttachment":{"contentType":"application/json","data":"DATA"}}],
             "item":[{"linkId":"page-1","type":"group","text":"First","item":[
             {"linkId":"a","type":"string","required":true,"maxLength":36},
             {"linkId":"b","type":"choice","readOnly":true,"answerOption":[{"valueCoding":{"code":"1","display":"One"}}]}]}]}
            """;
    private static final String LEGACY = """
            {"id":"sample","locale":"en","title":"Example","fields":{
             "a":{"type":"text","page":1,"required":true,"maxlength":36},
             "b":{"page":1,"type":"select","readOnly":true,"options":[["",""],["1","One"]]}},
             "pages":[{"label":"First","items":["Question"]}]}
            """;

    private static ObjectNode resource(String template) throws IOException {
        var encoded = Base64.getEncoder().encodeToString(template.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return (ObjectNode) JSON.readTree(RESOURCE.replace("DATA", encoded));
    }

    private static ObjectNode project(ObjectNode questionnaire) throws IOException {
        var assets = new HashMap<>(Map.of(NativeFormRequirements.ASSET, "{}"));
        return (ObjectNode) NativeQuestionnaire.project("sample", "1.0", JSON.readTree(LEGACY), assets,
                Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(questionnaire)));
    }

    @Test
    void alternateGeometryMustBePresentAndBoundToAVerifiedPrimaryLayout() throws IOException {
        var legacy = JSON.readTree(LEGACY);
        var assets = new HashMap<>(Map.of("assets/numeric-pages.json", "{}"));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of()))
                .isInstanceOf(IOException.class).hasMessageContaining("numeric");
        assets.put("assets/geometry-numeric.json", "{}");
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of()))
                .isInstanceOf(IOException.class).hasMessageContaining("primary");
    }

    @Test
    void reconstructsNativeControlsFromItemsAndInlineLayout() throws Exception {
        assertThat(project(resource(TEMPLATE))).isEqualTo(JSON.readTree(LEGACY));
    }

    @ParameterizedTest
    @ValueSource(strings = {"unmarked", "regional_v2", "previous-2026"})
    void verifiesEachManifestHistoryAgainstItsOwnQuestionnaire(String suffix) throws IOException {
        var legacy = JSON.readTree(LEGACY);
        var history = "assets/history-" + suffix + ".json";
        var resourcePath = "assets/questionnaire-" + suffix + ".json";
        var assets = new HashMap<>(Map.of(NativeFormRequirements.ASSET, "{}", history, LEGACY));
        assets.put("assets/workflow.json", """
                {"sourceSpecificHistory":{"previous":"%s"}}
                """.formatted(history));
        var primary = resource(TEMPLATE);
        var alternate = primary.deepCopy().put("url", primary.path("url").asText() + "-" + suffix);
        var resources = new HashMap<>(Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(primary)));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, resources))
                .isInstanceOf(IOException.class).hasMessageContaining("Missing");
        resources.put(resourcePath, resources.get(NativeQuestionnaire.PRIMARY));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, resources))
                .isInstanceOf(IOException.class).hasMessageContaining("identity");
        resources.put(resourcePath, JSON.writeValueAsBytes(alternate));
        assertThat(NativeQuestionnaire.project("sample", "1.0", legacy, assets, resources)).isEqualTo(legacy);
        assertThat(JSON.readTree(assets.get(history))).isEqualTo(legacy);
    }

    @ParameterizedTest
    @ValueSource(strings = {"numeric", "", "other/v1", "unknown.more"})
    void rejectsReservedOrMalformedHistoricalSuffixes(String suffix) throws IOException {
        var legacy = JSON.readTree(LEGACY);
        var assets = Map.of("assets/history-" + suffix + ".json", LEGACY, NativeFormRequirements.ASSET, "{}");
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of()))
                .isInstanceOf(IOException.class).hasMessageContaining("historical layout name");
    }

    @Test
    void requiresAnExactWorkflowAndPresentationInventoryWithoutRequiringItOfEarlyArchives() throws IOException {
        var legacy = JSON.readTree(LEGACY);
        var assets = new HashMap<>(Map.of("assets/history-unmarked.json", LEGACY));
        assertThat(NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of())).isSameAs(legacy);
        assets.put(NativeFormRequirements.ASSET, "{}");
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of()))
                .isInstanceOf(IOException.class).hasMessageContaining("unbound alternate");
        assets.remove("assets/history-unmarked.json");
        assets.put("assets/presentation-unmarked.json", "{}");
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of()))
                .isInstanceOf(IOException.class).hasMessageContaining("presentation");
        assets.remove("assets/presentation-unmarked.json");
        assets.put("assets/workflow.json", """
                {"storedPages":{"1":"assets/numeric-pages.json"}}
                """);
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of()))
                .isInstanceOf(IOException.class).hasMessageContaining("unbound alternate");
    }

    @Test
    void rejectsUnboundAlternateGeometryAndIgnoresUnrelatedImageNames() throws IOException {
        var legacy = JSON.readTree(LEGACY);
        var assets = new HashMap<>(Map.of("assets/geometry-unmarked.json", "{}", NativeGeometry.ASSET, "{}"));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy, assets, Map.of()))
                .isInstanceOf(IOException.class).hasMessageContaining("Unbound Questionnaire geometry");
        var images = Map.of("assets/history-logo.png", "history", "assets/geometry-icon.png", "geometry");
        assertThat(NativeQuestionnaire.project("sample", "1.0", legacy, images, Map.of())).isSameAs(legacy);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.4.0", "0.4.1", "2.1.0"})
    void onlyDistinctVerifiedArchivePinsPermitEarlyQuestionnaires(String release, @TempDir Path root) throws Exception {
        var folder = root.resolve("sample");
        var digest = writeArchive(folder, release);
        var active = "1".repeat(64);
        var route = route(digest, active);
        var service = new InstalledFormService();
        var archived = service.load(root, route, digest);
        assertThat(archived.manifestDigest()).isEqualTo(digest);
        assertThat(archived.form().release()).isEqualTo(release);
        assertThat(archived.definition()).isEqualTo(JSON.readTree(folder.resolve("form.json").toFile()));

        assertThatThrownBy(() -> service.discover(root)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> service.load(root, route.id())).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> service.load(root, route, null)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> service.load(root, route(digest, digest), digest)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> service.load(root, route(digest, null), digest)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> service.load(root, route, "2".repeat(64)))
                .isInstanceOf(IOException.class).hasMessageContaining("Unreviewed");
        var manifest = folder.resolve("manifest.json");
        var bytes = Files.readAllBytes(manifest);
        Files.writeString(manifest, "{}", java.nio.file.StandardOpenOption.APPEND);
        assertThatThrownBy(() -> service.load(root, route, digest))
                .isInstanceOf(IOException.class).hasMessageContaining("expected digest");
        Files.write(manifest, bytes);
        Files.writeString(folder.resolve(NativeQuestionnaire.PRIMARY), "{}");
        assertThatThrownBy(() -> service.load(root, route, digest))
                .isInstanceOf(IOException.class).hasMessageContaining("Digest mismatch");
    }

    private static NativeFormCatalog.Route route(String digest, String active) {
        var manifests = active == null || active.equals(digest) ? Set.of(digest) : Set.of(digest, active);
        return new NativeFormCatalog.Route("sample", "Sample", "formSample", "native-row", manifests,
                active, true, null, List.of("formSample"));
    }

    private static String writeArchive(Path folder, String release) throws Exception {
        Files.createDirectories(folder.resolve("assets"));
        var template = (ObjectNode) JSON.readTree(TEMPLATE);
        var legacy = (ObjectNode) JSON.readTree(LEGACY);
        for (var data : List.of(legacy, (ObjectNode) template.get("template"))) {
            data.put("profile", "simple").put("edition", "1").put("schema", 2).put("license", "AGPL-3.0-only");
            var items = ((ObjectNode) data.at("/pages/0")).putArray("items");
            for (String key : List.of("a", "b")) items.addObject().put("kind", "field").put("key", key);
        }
        var form = resource(template.toString()).put("version", release);
        ((ObjectNode) form.at("/item/0/item/1")).remove("readOnly");
        ((ObjectNode) legacy.at("/fields/b")).remove("readOnly");
        Files.writeString(folder.resolve("LICENSE.md"), "AGPL-3.0-only");
        Files.writeString(folder.resolve("form.json"), legacy.toString());
        Files.writeString(folder.resolve(NativeQuestionnaire.PRIMARY), form.toString());
        Files.writeString(folder.resolve(NativeFormRequirements.ASSET), """
                {"format":1,"form":"sample","edition":"1","scope":"candidate","requires":["shared-grid"],
                 "checks":[{"feature":"shared-grid","event":"open","fields":["a"],"when":"Open","expect":"Visible"}],
                 "gaps":[]}
                """);
        var manifest = JSON.createObjectNode().put("format", 1).put("id", "sample").put("edition", "1")
                .put("language", "en").put("region", "CA").put("license", "AGPL-3.0-only").put("release", release);
        var hashes = manifest.putObject("sha256");
        var sha = MessageDigest.getInstance("SHA-256");
        for (String path : List.of("LICENSE.md", "form.json", NativeQuestionnaire.PRIMARY, NativeFormRequirements.ASSET)) {
            hashes.put(path, HexFormat.of().formatHex(sha.digest(Files.readAllBytes(folder.resolve(path)))));
        }
        var bytes = JSON.writeValueAsBytes(manifest);
        Files.write(folder.resolve("manifest.json"), bytes);
        return HexFormat.of().formatHex(sha.digest(bytes));
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "geometry", "coded", "algorithm", "duplicate", "drift", "critical", "external"})
    void archiveCompatibilityDoesNotRelaxOtherChecks(String change) throws Exception {
        var assets = new HashMap<>(Map.of(NativeFormRequirements.ASSET, "{}"));
        var form = resource(TEMPLATE).put("version", "2.1.0");
        var extensions = form.withArray("extension");
        switch (change) {
            case "version" -> form.put("version", "02.1.0");
            case "geometry" -> assets.put(NativeGeometry.ASSET, "{}");
            case "coded" -> ((ObjectNode) form.at("/item/0/item/1/answerOption/0/valueCoding"))
                    .put("system", "https://carlos-emr.github.io/native-forms/CodeSystem/sample/b");
            case "algorithm" -> extensions.addObject().put("url",
                    "http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm").putObject("valueCoding")
                    .put("system", "http://hl7.org/fhir/version-algorithm").put("code", "semver");
            case "duplicate" -> extensions.add(extensions.get(0).deepCopy());
            case "drift" -> ((ObjectNode) form.at("/item/0/item/1/answerOption/0/valueCoding")).put("code", "2");
            case "critical" -> form.remove("modifierExtension");
            case "external" -> ((ObjectNode) form.at("/extension/0/valueAttachment")).put("url", "urn:external");
            default -> throw new AssertionError(change);
        }
        var resources = Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form));
        var legacy = JSON.readTree(LEGACY);
        String version = form.required("version").textValue();
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", version, legacy, assets, resources,
                NativeQuestionnaire.Source.VERIFIED_ARCHIVE)).isInstanceOf(IOException.class);
    }

    @Test
    void bindsItemsByLinkIdIndependentlyOfTemplatePropertyOrder() throws Exception {
        var template = JSON.readTree(TEMPLATE);
        var fields = (ObjectNode) template.at("/template/fields");
        fields.set("a", fields.remove("a"));
        assertThat(project(resource(template.toString()))).isEqualTo(JSON.readTree(LEGACY));
    }

    @Test
    void checksLocalAnswerCodeSystemAgainstTheFormAndItem() throws Exception {
        var form = resource(TEMPLATE);
        var coding = (ObjectNode) form.at("/item/0/item/1/answerOption/0/valueCoding");
        coding.put("system", "https://carlos-emr.github.io/native-forms/CodeSystem/sample/b");
        assertThat(project(form)).isEqualTo(JSON.readTree(LEGACY));
        coding.put("system", "https://carlos-emr.github.io/native-forms/CodeSystem/sample/a");
        assertThatThrownBy(() -> project(form)).isInstanceOf(IOException.class)
                .hasMessageContaining("code system");
    }

    @Test
    void currentSimpleLayoutRequiresVersionAlgorithmAndAnswerSystems() throws Exception {
        var legacy = JSON.readTree(LEGACY);
        var form = resource(TEMPLATE).put("version", "1.2.1");
        var assets = new HashMap<>(Map.of(NativeFormRequirements.ASSET, "{}"));
        var missingAlgorithm = Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.2.1", legacy, assets, missingAlgorithm))
                .isInstanceOf(IOException.class).hasMessageContaining("extensions");
        var marker = form.withArray("extension").addObject();
        marker.put("url", "http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm");
        marker.putObject("valueCoding").put("system", "http://hl7.org/fhir/version-algorithm").put("code", "semver");
        var missingAnswerSystem = Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.2.1", legacy, assets, missingAnswerSystem))
                .isInstanceOf(IOException.class);
        ((ObjectNode) form.at("/item/0/item/1/answerOption/0/valueCoding"))
                .put("system", "https://carlos-emr.github.io/native-forms/CodeSystem/sample/b");
        assertThat(NativeQuestionnaire.project("sample", "1.2.1", JSON.readTree(LEGACY), assets,
                Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form)))).isEqualTo(JSON.readTree(LEGACY));
    }

    @Test
    void geometricLayoutRequiresSdcCodeSystemEvenWhenLegacyCodesMatch() throws Exception {
        var legacy = JSON.readTree(LEGACY);
        var form = resource(TEMPLATE.replace("\"format\":1", "\"format\":1,\"geometry\":{}"));
        form.put("version", "1.0.0");
        var marker = form.withArray("extension").addObject();
        marker.put("url", "http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm");
        var algorithm = marker.putObject("valueCoding");
        algorithm.put("system", "http://hl7.org/fhir/version-algorithm").put("code", "semver");
        var assets = new HashMap<>(Map.of(NativeFormRequirements.ASSET, "{}", "assets/geometry.json", "{}"));
        var missingAnswerSystem = Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0.0", legacy, assets, missingAnswerSystem))
                .isInstanceOf(IOException.class);
        var coding = (ObjectNode) form.at("/item/0/item/1/answerOption/0/valueCoding");
        coding.put("system", "https://carlos-emr.github.io/native-forms/CodeSystem/sample/b");
        assertThat(NativeQuestionnaire.project("sample", "1.0.0", JSON.readTree(LEGACY), assets,
                Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form)))).isEqualTo(JSON.readTree(LEGACY));
        var extensions = form.withArray("extension");
        extensions.add(extensions.remove(0));
        assertThat(NativeQuestionnaire.project("sample", "1.0.0", JSON.readTree(LEGACY), assets,
                Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form)))).isEqualTo(JSON.readTree(LEGACY));
        algorithm.put("code", "integer");
        var invalidAlgorithm = Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0.0", legacy, assets, invalidAlgorithm))
                .isInstanceOf(IOException.class);
        extensions.remove(0);
        var missingAlgorithm = Map.of(NativeQuestionnaire.PRIMARY, JSON.writeValueAsBytes(form));
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0.0", legacy, assets, missingAlgorithm))
                .isInstanceOf(IOException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"implicitRules", "modifierExtension", "extension", "item", "copyright", "title"})
    void rejectsMissingMandatoryData(String key) throws Exception {
        var form = resource(TEMPLATE);
        form.remove(key);
        assertThatThrownBy(() -> project(form)).isInstanceOf(IOException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "unsupported", "wrongMarker", "wrongCanonical", "optionalLayout",
            "externalUrl", "invalidData", "mime", "duplicate", "otherType", "extra", "required", "code", "label"})
    void rejectsUnknownInstructionsAndDrift(String change) throws Exception {
        var form = resource(TEMPLATE);
        var marker = (ObjectNode) form.at("/modifierExtension/0");
        var attachment = (ObjectNode) form.at("/extension/0/valueAttachment");
        var first = (ObjectNode) form.at("/item/0/item/0");
        switch (change) {
            case "version" -> form.put("version", "2.0");
            case "unsupported" -> form.withArray("modifierExtension").addObject().put("url", "urn:unsupported");
            case "wrongMarker" -> marker.put("url", "urn:unknown");
            case "wrongCanonical" -> marker.put("valueCanonical", "urn:unknown");
            case "optionalLayout" -> form.put("implicitRules", "urn:unknown");
            case "externalUrl" -> attachment.put("url", "https://example.org/template");
            case "invalidData" -> attachment.put("data", "%%%");
            case "mime" -> attachment.put("contentType", "text/html");
            case "duplicate" -> first.put("linkId", "b");
            case "otherType" -> first.put("type", "date");
            case "extra" -> first.put("repeats", true);
            case "required" -> first.put("required", false);
            case "code" -> ((ObjectNode) form.at("/item/0/item/1/answerOption/0/valueCoding")).put("code", "2");
            case "label" -> ((ObjectNode) form.at("/item/0")).put("text", "Second");
            default -> throw new AssertionError(change);
        }
        assertThatThrownBy(() -> project(form)).isInstanceOf(IOException.class);
    }

    @Test
    void refusesAmbiguousTemplatesAndNewPackagesWithoutQuestionnaires() throws Exception {
        var duplicate = resource(TEMPLATE.replace("\"format\":1", "\"format\":1,\"format\":1"));
        assertThatThrownBy(() -> project(duplicate)).isInstanceOf(IOException.class);
        var legacy = JSON.readTree(LEGACY);
        assertThat(NativeQuestionnaire.project("sample", "1.0", legacy, Map.of(), Map.of())).isSameAs(legacy);
        assertThatThrownBy(() -> NativeQuestionnaire.project("sample", "1.0", legacy,
                Map.of(NativeFormRequirements.ASSET, "{}"), Map.of())).isInstanceOf(IOException.class);
    }
}
