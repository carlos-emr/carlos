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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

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
