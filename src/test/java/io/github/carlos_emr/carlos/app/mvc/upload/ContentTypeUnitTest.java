/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("Stated type of a form or a file")
class ContentTypeUnitTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", ignoreLeadingAndTrailingWhitespace = false, value = {
            "image/jpeg|true", "Image/JPEG|true", "image/jpeg; charset=binary|true", " image/gif ;x=y|true",
            "image/png|false", "image/jpegx|false", "image/|false", "x; image/jpeg|false", "|false", "NULL|false"})
    @DisplayName("should be compared without its case and its parameters")
    void shouldCompareType_withoutCaseAndParameters(String stated, boolean accepted) {
        assertThat(ContentType.isOneOf(stated, Set.of("image/jpeg", "image/gif"))).isEqualTo(accepted);
    }
}
