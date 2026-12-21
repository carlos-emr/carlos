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
 * Style and embedded image validation tests for {@link PatientLetterTemplateParser}.
 *
 * @since 2026-12-04
 */
@DisplayName("PatientLetterTemplateParser style and images")
@Tag("unit")
@Tag("report")
class PatientLetterTemplateParserStyleUnitTest {

    private final PatientLetterTemplateParser parser = new PatientLetterTemplateParser(Set.of());

    private static byte[] fixture(String relativePath) throws IOException {
        try (var stream = PatientLetterTemplateParserStyleUnitTest.class
                .getResourceAsStream("/patient-letter-templates/" + relativePath)) {
            assertThat(stream).as("fixture %s", relativePath).isNotNull();
            return stream.readAllBytes();
        }
    }

    static Stream<Arguments> refusedStyleAndImageCases() {
        return Stream.of(
                Arguments.of("refused/style-import.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-font-face.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-url.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-background-image.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-expression.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-escape.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-fs-property.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-position-fixed.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-important.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-close-tag.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/style-pseudo.html", Reason.UNSUPPORTED_STYLE),
                Arguments.of("refused/img-http.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-file.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-relative.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-svg-data.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-webp-data.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-wrong-signature.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-too-large.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-unpadded-base64.html", Reason.UNSUPPORTED_IMAGE),
                Arguments.of("refused/img-nine.html", Reason.TOO_COMPLEX)
        );
    }

    @ParameterizedTest
    @MethodSource("refusedStyleAndImageCases")
    void shouldRefuseTemplate_whenStyleOrImageIsUnsupported(String file, Reason reason) throws Exception {
        byte[] bytes = fixture(file);
        assertThatThrownBy(() -> parser.parse(bytes))
                .isInstanceOfSatisfying(PatientLetterTemplateException.class,
                        ex -> assertThat(ex.problems().get(0).reason()).isEqualTo(reason));
    }

    @Test
    void shouldMoveStyleBlocksToTheHead_inDocumentOrder() throws Exception {
        String html = """
                <!DOCTYPE html><html><head><style>p.first { color: red; }</style></head>
                <body><div><style>div.second > p { margin: 4px; }</style><p class="first">Hi</p></div></body></html>
                """;
        PatientLetterTemplateDto dto = parser.parse(html.getBytes(StandardCharsets.UTF_8));
        assertThat(dto.canonicalHtml())
                .contains("<head><meta charset=\"utf-8\"><style>p.first{color:red}\ndiv.second>p{margin:4px}</style></head>")
                .doesNotContain("<body><style>");
    }

    @Test
    void shouldReturnTheSameBytes_whenParsingCanonicalOutput() throws Exception {
        PatientLetterTemplateDto first = parser.parse(fixture("accepted/styled-letter.html"));
        byte[] canonicalBytes = first.canonicalHtml().getBytes(StandardCharsets.UTF_8);
        PatientLetterTemplateDto second = parser.parse(canonicalBytes);
        assertThat(second.canonicalHtml().getBytes(StandardCharsets.UTF_8)).isEqualTo(canonicalBytes);
    }
}
