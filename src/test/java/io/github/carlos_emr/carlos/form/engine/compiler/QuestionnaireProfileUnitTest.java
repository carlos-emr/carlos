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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;

import ca.uhn.fhir.context.FhirContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.hl7.fhir.r4.context.IWorkerContext;
import org.hl7.fhir.r4.fhirpath.FHIRPathEngine;
import org.hl7.fhir.r4.model.Questionnaire;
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

    @TempDir
    private Path directory;

    /** Keys of the rules for the whole resource that it breaks. */
    private static List<String> broken(SamplePackage content) throws Exception {
        // The rules use no terminology and no other profile, so the engine needs nothing from its context.
        var paths = new FHIRPathEngine(mock(IWorkerContext.class), null);
        var form = FhirContext.forR4Cached().newJsonParser().parseResource(Questionnaire.class, content.json(SamplePackage.QUESTIONNAIRE).toString());
        var result = new ArrayList<String>();
        for (var rule : new ObjectMapper().readTree(PROFILE.toFile()).at("/differential/element/0/constraint")) {
            if (!paths.evaluateToBoolean(form, form, form, rule.get("expression").textValue())) result.add(rule.get("key").textValue());
        }
        return result;
    }

    @Test
    @DisplayName("should accept forms with and without a repeating group")
    void shouldAcceptSamples_withAndWithoutGroup() throws Exception {
        assertThat(broken(SamplePackage.of("visit-check"))).isEmpty();
        assertThat(broken(SamplePackage.of("shape-map"))).isEmpty();
    }

    /** {@code medicines} is the first entry of the second page, and a choice follows it. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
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
