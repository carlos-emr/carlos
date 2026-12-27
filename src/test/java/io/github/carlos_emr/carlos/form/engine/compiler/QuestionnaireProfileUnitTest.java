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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ca.uhn.fhir.context.FhirContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.hl7.fhir.r4.context.IWorkerContext;
import org.hl7.fhir.r4.fhirpath.FHIRPathEngine;
import org.hl7.fhir.r4.model.Bundle;
import org.hl7.fhir.r4.model.Questionnaire;
import org.hl7.fhir.r4.model.Resource;
import org.hl7.fhir.r4.model.StructureDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The rules of the published FHIR profile and those of the compiler agree about pages, questions and repeating groups. */
@Tag("unit")
@DisplayName("FHIR profile of the Questionnaire")
class QuestionnaireProfileUnitTest {
    private static final Path PROFILE = Path.of("docs/native-forms/fhir/native-questionnaire.json");
    private static final Map<String, StructureDefinition> TYPES = types();

    @TempDir
    private Path directory;

    /** The definitions of all data types as HL7 published them, by name. */
    private static Map<String, StructureDefinition> types() {
        try (var file = new InputStreamReader(QuestionnaireProfileUnitTest.class.getResourceAsStream("/org/hl7/fhir/r4/model/profile/profiles-types.xml"), StandardCharsets.UTF_8)) {
            return FhirContext.forR4Cached().newXmlParser().parseResource(Bundle.class, file).getEntry().stream()
                    .map(entry -> (StructureDefinition) entry.getResource()).collect(Collectors.toMap(StructureDefinition::getName, type -> type));
        } catch (IOException wrong) {
            throw new UncheckedIOException(wrong);
        }
    }

    /** Keys of the rules for the whole resource that it breaks. */
    private static List<String> broken(String questionnaire) throws Exception {
        // The rules use no terminology and no other profile, only the data types of FHIR R4.
        var context = mock(IWorkerContext.class);
        when(context.fetchTypeDefinition(anyString())).thenAnswer(call -> TYPES.get(call.<String>getArgument(0)));
        when(context.fetchResource(eq(StructureDefinition.class), anyString(), any(Resource.class))).thenAnswer(call -> TYPES.get(call.<String>getArgument(1).replaceFirst("^.*/", "")));
        var paths = new FHIRPathEngine(context, null);
        var form = FhirContext.forR4Cached().newJsonParser().parseResource(Questionnaire.class, questionnaire);
        var result = new ArrayList<String>();
        for (var rule : new ObjectMapper().readTree(PROFILE.toFile()).at("/differential/element/0/constraint")) {
            if (!paths.evaluateToBoolean(form, form, form, rule.get("expression").textValue())) result.add(rule.get("key").textValue());
        }
        return result;
    }

    private static List<String> broken(SamplePackage content) throws Exception {
        return broken(content.json(SamplePackage.QUESTIONNAIRE).toString());
    }

    @Test
    @DisplayName("should refuse a valid FHIR Questionnaire that is no native form")
    void shouldRefuseQuestionnaire_ofAnotherProgram() throws Exception {
        assertThat(broken("""
                {"resourceType": "Questionnaire", "status": "active", "item": [{"linkId": "weight", "type": "quantity", "text": "Weight"}]}
                """)).containsExactly("carlos-nq-1", "carlos-nq-2", "carlos-nq-3");
    }

    @Test
    @DisplayName("should accept forms with and without a repeating group")
    void shouldAcceptSamples_withAndWithoutGroup() throws Exception {
        assertThat(broken(SamplePackage.of("visit-check"))).isEmpty();
        assertThat(broken(SamplePackage.of("shape-map"))).isEmpty();
    }

    @Test
    @DisplayName("should know the data types of FHIR and only these")
    void shouldLookUpTypes_inPublishedDefinitions() {
        assertThat(TYPES).containsKeys("canonical", "Coding", "uri").doesNotContainKeys("Questionnaire", "layout");
        assertThat(TYPES.get("canonical").getBaseDefinition()).isEqualTo("http://hl7.org/fhir/StructureDefinition/uri");
    }

    /** {@code medicines} is the first entry of the second page, and a choice follows it. A canonical address is also a uri, but not the other way round. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /modifierExtension/0/url                         | 'https://example.org/other'                                        | carlos-nq-1
            /modifierExtension/0                             | {'url': 'http://hl7.org/fhir/uv/sdc/StructureDefinition/sdc-rendering-criticalExtension', 'valueUri': 'https://carlos-emr.github.io/native-forms/StructureDefinition/native-layout'} | carlos-nq-1
            /extension/1                                     | {'url': 'http://hl7.org/fhir/StructureDefinition/artifact-versionAlgorithm', 'valueString': 'semver'} | carlos-nq-2
            /item/0/linkId                                   | 'first'                                                            | carlos-nq-3
            /item/0/item/0/type                              | 'url'                                                              | carlos-nq-4
            /item/0/item/0/item                              | [{'linkId': 'inner', 'type': 'string'}]                            | carlos-nq-4
            /item/1/item/0/repeats                           | false                                                              | carlos-nq-4
            /item/1/item/0/text                              | null                                                               | carlos-nq-4
            /item/1/item/0/item                              | []                                                                 | carlos-nq-4
            /item/1/item/0/item/0/type                       | 'quantity'                                                         | carlos-nq-4
            /item/1/item/0/item/0                            | {'linkId': 'inner', 'type': 'group', 'text': 'x', 'repeats': true, 'item': [{'linkId': 'x', 'type': 'string'}]} | carlos-nq-4
            /item/1/item/1/answerOption/0/valueCoding/display | null                                                              | carlos-nq-5
            /item/1/item/0/item/0                            | {'linkId': 'inner', 'type': 'choice', 'answerOption': [{'valueCoding': {'code': 'x'}}]} | carlos-nq-5
            """)
    @DisplayName("should refuse what the compiler refuses")
    void shouldRefuse_likeTheCompiler(String place, String json, String rule) throws Exception {
        var content = SamplePackage.of("visit-check").set("questionnaire", place, json);
        assertThat(broken(content)).containsExactly(rule);
        content.write(directory);
        assertThatExceptionOfType(SpecException.class).isThrownBy(() -> SamplePackage.compiler().compile(directory))
                .satisfies(refusal -> assertThat(refusal.file()).isEqualTo(SamplePackage.QUESTIONNAIRE));
    }
}
