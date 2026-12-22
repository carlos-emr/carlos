/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.letter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Problem;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateException.Reason;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Placeholder and conditional attribute validation unit tests for
 * {@link PatientLetterTemplateParser}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterTemplateParser placeholders and conditions")
@Tag("unit")
@Tag("report")
class PatientLetterTemplateParserPlaceholderUnitTest {

    private static final Set<String> KNOWN_TOKENS = Set.of(
            "clinic_name",
            "clinic_addressLineFull",
            "clinic_phone",
            "today",
            "first_last_name",
            "addressline",
            "patient_nameF",
            "next_appt_date",
            "doctor",
            "dob_MONTH-dd-yyyy",
            "typh-o_immunization_date"
    );

    private final PatientLetterTemplateParser parser = new PatientLetterTemplateParser(KNOWN_TOKENS);

    private static byte[] starterBytes() throws IOException {
        try (var stream = PatientLetterTemplateParserPlaceholderUnitTest.class
                .getResourceAsStream("/patient-letter-templates/starter-letter.html")) {
            assertThat(stream).as("starter-letter.html").isNotNull();
            return stream.readAllBytes();
        }
    }

    private static byte[] fixture(String relativePath) throws IOException {
        try (var stream = PatientLetterTemplateParserPlaceholderUnitTest.class
                .getResourceAsStream("/patient-letter-templates/" + relativePath)) {
            assertThat(stream).as("fixture %s", relativePath).isNotNull();
            return stream.readAllBytes();
        }
    }

    @Test
    void shouldRecordTokens_forStarterLetter() throws Exception {
        PatientLetterTemplateDto dto = parser.parse(starterBytes());
        assertThat(dto.tokens()).containsExactly(
                "clinic_name",
                "clinic_addressLineFull",
                "clinic_phone",
                "today",
                "first_last_name",
                "addressline",
                "patient_nameF",
                "next_appt_date",
                "doctor"
        );
    }

    @Test
    void shouldAcceptTokenName_whenItContainsAHyphen() throws Exception {
        byte[] bytes = ("<!DOCTYPE html><html><body><p>${dob_MONTH-dd-yyyy} ${typh-o_immunization_date}</p></body></html>")
                .getBytes(StandardCharsets.UTF_8);
        PatientLetterTemplateDto dto = parser.parse(bytes);
        assertThat(dto.tokens()).containsExactly("dob_MONTH-dd-yyyy", "typh-o_immunization_date");
    }

    static Stream<Arguments> refusedPlaceholderCases() {
        return Stream.of(
                Arguments.of("refused/placeholder-unknown.html", Reason.UNKNOWN_PLACEHOLDER, "${patient_nmae}"),
                Arguments.of("refused/placeholder-split-bold.html", Reason.MALFORMED_PLACEHOLDER, ""),
                Arguments.of("refused/placeholder-split-span.html", Reason.MALFORMED_PLACEHOLDER, ""),
                Arguments.of("refused/placeholder-unclosed.html", Reason.MALFORMED_PLACEHOLDER, ""),
                Arguments.of("refused/placeholder-in-attribute.html", Reason.MALFORMED_PLACEHOLDER, "img:alt"),
                Arguments.of("refused/placeholder-json-token.html", Reason.UNKNOWN_PLACEHOLDER, "${risk_factors_json}"),
                Arguments.of("refused/condition-unknown.html", Reason.UNKNOWN_PLACEHOLDER, "${patient_nmae}")
        );
    }

    @ParameterizedTest
    @MethodSource("refusedPlaceholderCases")
    void shouldRefuseTemplate_whenAPlaceholderIsSplit(String file, Reason reason, String detail) throws Exception {
        byte[] bytes = fixture(file);
        assertThat(parser.accepts(bytes)).isFalse();
        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class, ex -> {
                    assertThat(ex.problems()).isNotEmpty();
                    assertThat(ex.problems().get(0)).isEqualTo(new Problem(reason, detail));
                });
    }

    @Test
    void shouldReturnTheSameBytes_whenParsingCanonicalOutput() throws Exception {
        PatientLetterTemplateDto first = parser.parse(starterBytes());
        byte[] canonicalBytes = first.canonicalHtml().getBytes(StandardCharsets.UTF_8);
        PatientLetterTemplateDto second = parser.parse(canonicalBytes);
        assertThat(second.canonicalHtml().getBytes(StandardCharsets.UTF_8)).isEqualTo(canonicalBytes);
        assertThat(second.tokens()).isEqualTo(first.tokens());
    }

    @Test
    void shouldRefuseTemplate_whenHoistedElementSplitsDollarPlaceholder() {
        byte[] splitByStyle = "<!DOCTYPE html><html><body><p>Hello $<style>p { color: red; }</style>{not_a_token}</p></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        assertThat(parser.accepts(splitByStyle)).isFalse();
        assertThatThrownBy(() -> parser.parse(splitByStyle))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems()).containsExactly(new Problem(Reason.MALFORMED_PLACEHOLDER, "")));

        byte[] splitByComment = "<!DOCTYPE html><html><body><p>Hello $<!-- comment -->{not_a_token}</p></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        assertThat(parser.accepts(splitByComment)).isFalse();
        assertThatThrownBy(() -> parser.parse(splitByComment))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems()).containsExactly(new Problem(Reason.MALFORMED_PLACEHOLDER, "")));
    }
}
