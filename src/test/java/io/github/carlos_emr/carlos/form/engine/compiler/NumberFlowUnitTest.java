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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A part of the number of a person, a practice or a telephone is the number of somebody else, and a shortened code is another code. The
 * compiler follows it by its value and not by the name that a package gives to it.
 */
@Tag("unit")
@DisplayName("Numbers of somebody and codes")
class NumberFlowUnitTest {
    private static final String SHORTENED = "shortens a number of somebody or a code";

    @TempDir
    private Path directory;

    private FormPlan compile(SamplePackage content) throws SpecException {
        content.write(directory);
        return SamplePackage.compiler().compile(directory);
    }

    private String refusal(SamplePackage content) {
        var refusal = catchThrowableOfType(SpecException.class, () -> compile(content));
        assertThat(refusal).isNotNull();
        return refusal.toString();
    }

    private static SamplePackage visit() {
        return SamplePackage.of("visit-check").set("behaviour", "/operations", "{'doctors': {'operation': 'directory.provider@1'}, 'medicines': {'operation': 'medication.list@1'}}")
                .set("manifest.json", "/requires/operations", "['directory.provider@1', 'medication.list@1']").set("behaviour", "/derived/card", "{'value': {'fact': 'patient.hin'}}");
    }

    /** Every expression ends in a place where somebody reads the result. The last column is the place of the slice. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {'slice': [{'fact': 'patient.hin'}, 0, 10]}                                                         | /slice
            {'slice': [{'fact': 'patient.hin'}, 0]}                                                             | /slice
            {'slice': [{'fact': 'patient.extension.other_phone'}, 0, 10]}                                       | /slice
            {'slice': [{'fact': 'site.setting.clinic_line'}, 0, 10]}                                            | /slice
            {'slice': [{'derived': 'card'}, 0, 9]}                                                              | /slice
            {'slice': [{'concat': ['Tel. ', {'fact': 'patient.phone'}]}, 0, 12]}                                | /slice
            {'join': [' ', 'Tel.', {'slice': [{'fact': 'patient.phone'}, 0, 12]}]}                              | /join/2/slice
            {'if': [{'record': 'isNew'}, 'x', {'slice': [{'fact': 'patient.chartNo'}, 0, 5]}]}                  | /if/2/slice
            {'cases': [[{'record': 'isNew'}, {'slice': [{'fact': 'patient.chartNo'}, 0, 5]}]]}                  | /cases/0/1/slice
            {'slice': [{'first': [{'fact': 'patient.lastName'}, {'fact': 'patient.phoneCell'}]}, 0, 12]}        | /slice
            {'slice': [{'replace': [{'trim': {'fact': 'clinic.fax'}}, '-', '']}, 0, 10]}                        | /slice
            {'slice': [{'at': [{'fact': 'clinic.phones'}, 0]}, 0, 12]}                                          | /slice
            {'slice': [{'fact': 'mrp.specialtyCode'}, 0, 2]}                                                    | /slice
            {'join': [', ', {'each': [{'result': 'medicines'}, {'slice': [{'var': 'row', 'field': 'atc'}, 0, 5]}]}]} | /join/1/each/1/slice
            {'slice': [{'at': [{'each': [{'result': 'doctors'}, {'var': 'row', 'field': 'number'}]}, 0]}, 0, 5]} | /slice
            {'join': [', ', {'each': [{'result': 'doctors'}, {'slice': [{'var': 'row', 'field': 'number'}, 0, 5]}]}]} | /join/1/each/1/slice
            {'slice': [{'first': [{'each': [{'where': [{'result': 'doctors'}, {'eq': [{'var': 'row', 'field': 'formattedName'}, 'x']}]}, {'var': 'row', 'field': 'number'}]}]}, 0, 5]} | /slice
            """)
    @DisplayName("should refuse to shorten such a number, whatever stands between the number and the reader")
    void shouldRefuseSlice_ofANumberOfSomebody(String value, String place) {
        assertThat(refusal(visit().set("behaviour", "/prefill/-", "{'item': 'comments', 'value': " + value + "}")))
                .startsWith("COVERAGE assets/behaviour.json#/prefill/3/value" + place + ": " + SHORTENED).contains("\"part\"");
    }

    /** What nobody reads as a number is no number: a comparison, a count, a name chosen by one, and a part that the package calls a part. */
    @ParameterizedTest
    @ValueSource(strings = {
        "{'if': [{'eq': [{'slice': [{'fact': 'patient.hin'}, 0, 1]}, '9']}, 'nine', 'other']}",
        "{'map': [{'startsWith': [{'slice': [{'derived': 'card'}, 0, 3]}, '9']}, {'true': 'nine', 'false': 'other'}]}",
        "{'text': {'length': {'slice': [{'fact': 'patient.phone'}, 0, 20]}}}",
        "{'slice': [{'if': [{'answered': {'fact': 'patient.hin'}}, {'fact': 'patient.lastName'}, 'none']}, 0, 5]}",
        "{'slice': [{'at': [{'each': [{'result': 'doctors'}, {'var': 'row', 'field': 'formattedName'}]}, 0]}, 0, 5]}",
        "{'slice': [{'fact': 'patient.fullName'}, 0, 5]}",
        "{'slice': [{'join': [', ', {'each': [{'result': 'medicines'}, {'var': 'row', 'field': 'name'}]}]}, 0, 50]}",
        "{'if': [{'gt': [{'countRows': [{'result': 'medicines'}, {'eq': [{'slice': [{'var': 'row', 'field': 'atc'}, 0, 5]}, 'N02BE']}]}, 0]}, 'yes', 'no']}",
        "{'join': [', ', {'each': [{'result': 'medicines'}, {'part': [{'var': 'row', 'field': 'atc'}, 0, 5]}]}]}",
        "{'part': [{'fact': 'patient.phone'}, 0, 3]}",
        "{'join': ['-', {'part': [{'derived': 'card'}, 0, 4]}, {'part': [{'derived': 'card'}, 4, 7]}, {'part': [{'derived': 'card'}, 7]}]}"})
    @DisplayName("should accept a comparison, a word and a part that is meant")
    void shouldAccept_whatShortensNoNumber(String value) {
        assertThatCode(() -> compile(visit().set("behaviour", "/prefill/-", "{'item': 'comments', 'value': " + value + "}"))).doesNotThrowAnyException();
    }

    /** The rules of a package are compiled before it is known which of its questions take a number. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /prefill/-      | {'item': 'comments', 'value': {'fact': 'patient.hin'}}
            /live           | [{'item': 'comments', 'value': {'fact': 'patient.hin'}}]
            /calculations/- | {'item': 'comments', 'value': {'concat': ['No. ', {'fact': 'patient.hin'}]}}
            /commands/fill  | {'steps': [{'do': 'assign', 'assign': [{'item': 'comments', 'value': {'fact': 'patient.hin'}}]}]}
            /commands/fill  | {'steps': [{'do': 'choose', 'as': 'one', 'from': {'result': 'doctors'}, 'label': 'x'}, {'do': 'assign', 'assign': [{'item': 'comments', 'value': {'var': 'one', 'field': 'number'}}]}]}
            """)
    @DisplayName("should refuse to shorten the answer of a question that takes such a number")
    void shouldRefuseSlice_ofAnAnswerThatIsANumber(String place, String rule) throws SpecException {
        String part = "{'value': {'slice': [{'item': 'comments'}, 0, 5]}}";
        assertThat(compile(visit().set("behaviour", "/derived/start", part)).behaviour().derived().get("start").readsNumber()).isFalse();
        assertThat(refusal(visit().set("behaviour", place, rule).set("behaviour", "/derived/start", part)))
                .startsWith("COVERAGE assets/behaviour.json#/derived/start/value/slice: " + SHORTENED);
        var meant = compile(visit().set("behaviour", place, rule).set("behaviour", "/derived/start", part.replace("slice", "part")));
        assertThat(meant.behaviour().derived().get("start").readsNumber()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'do': 'choose', 'as': 'one', 'from': {'result': 'doctors'}, 'label': 'x'}", "{'do': 'choose', 'as': 'one', 'from': {'where': [{'result': 'doctors'}, true]}, 'label': 'x'}"})
    @DisplayName("should refuse to shorten a number of the row that somebody has chosen")
    void shouldRefuseSlice_ofAVariable(String choose) {
        String assign = "{'do': 'assign', 'assign': [{'item': 'comments', 'value': {'%s': [{'var': 'one', 'field': '%s'}, 0, 5]}}]}";
        assertThat(refusal(visit().set("behaviour", "/commands/fill", "{'steps': [" + choose + ", " + assign.formatted("slice", "number") + "]}")))
                .startsWith("COVERAGE assets/behaviour.json#/commands/fill/steps/1/assign/0/value/slice: " + SHORTENED);
        for (String accepted : new String[] {assign.formatted("part", "number"), assign.formatted("slice", "formattedName")}) {
            assertThatCode(() -> compile(visit().set("behaviour", "/commands/fill", "{'steps': [" + choose + ", " + accepted + "]}"))).doesNotThrowAnyException();
        }
    }

    /** Nobody can shorten such a column on the page, and for a number nobody may. */
    @Test
    @DisplayName("should hand a number to a column of the record completely")
    void shouldKeepNumberWhole_inAColumnOfTheRecord() throws SpecException {
        String column = "{'set': 'create', 'value': %s}";
        for (String whole : new String[] {"{'fact': 'patient.hin'}", "{'join': [' ', {'fact': 'patient.hin'}, {'fact': 'patient.hinVersion'}]}", "{'part': [{'fact': 'patient.phone'}, 0, 3]}"}) {
            var number = compile(SamplePackage.of("shape-map").set("storage", "/columns/extra", column.formatted(whole))).storage().columns().get("extra");
            assertThat(number.isWhole()).as(whole).isTrue();
            assertThat(number.longest()).isZero();
        }
        var name = compile(SamplePackage.of("shape-map").set("storage", "/columns/extra", column.formatted("{'slice': [{'fact': 'patient.lastName'}, 0, 9]}"))).storage().columns().get("extra");
        assertThat(name.isWhole()).isFalse();
        assertThat(name.longest()).isEqualTo(9);
        assertThat(refusal(SamplePackage.of("shape-map").set("storage", "/columns/extra", column.formatted("{'slice': [{'fact': 'patient.hin'}, 0, 10]}"))))
                .startsWith("COVERAGE assets/storage.json#/columns/extra/value/slice: " + SHORTENED);
    }
}
