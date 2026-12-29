/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@DisplayName("Boundary of a multipart body")
class MultipartBoundaryUnitTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "multipart/form-data; boundary=----WebKitFormBoundary7MA4YWxkTrZu0gW|----WebKitFormBoundary7MA4YWxkTrZu0gW",
            "multipart/form-data; boundary=---------------------------974767299852498929531610575|---------------------------974767299852498929531610575",
            "multipart/form-data; boundary=\"5b0f7c3e-0a8d-4a7e-9b1c-2d3e4f5a6b7c\"|5b0f7c3e-0a8d-4a7e-9b1c-2d3e4f5a6b7c",
            "multipart/related; type=\"application/xop+xml\"; boundary=\"uuid:7f1c0a52-3b6e-4bd5-9c2a\"|uuid:7f1c0a52-3b6e-4bd5-9c2a",
            "Multipart/Form-Data; BOUNDARY=abc|abc", "multipart/mixed; boundary=a|a",
            "multipart/form-data;charset=UTF-8 ;  boundary=abc ; x=y|abc",
            "multipart/form-data; boundary=\"a,b c\"|a,b c", "multipart/form-data; boundary=a=b|a=b"})
    @DisplayName("should find the boundary that browsers and HTTP clients send")
    void shouldFindBoundary_ofRealClients(String contentType, String boundary) {
        assertThat(MultipartBoundary.of(contentType)).contains(boundary);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"multipart/form-data", "multipart/form-data; charset=UTF-8",
            "multipart/form-data; boundary=", "multipart/form-data; boundary=\"\"", "multipart/form-data; boundary=\"",
            "multipart/form-data; boundary=abc@def", "multipart/form-data; boundary=abc\tdef",
            "multipart/form-data; boundary=abc\u00e9", "multipart/form-data; boundary=\"abc \"",
            "multipart/form-data; boundary=\"ab\"c\""})
    @DisplayName("should find none that is missing or malformed")
    void shouldFindNone_whenMissingOrMalformed(String contentType) {
        assertThat(MultipartBoundary.of(contentType)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"multipart/form-data; boundary=a; boundary=b", "multipart/form-data; boundary=a; boundary=a",
            "multipart/form-data; Boundary=a; boundary=b", "multipart/form-data; boundary=a,b",
            "multipart/form-data; boundary=a, multipart/form-data; boundary=b",
            "multipart/form-data; boundary*=UTF-8''a; boundary=b", "multipart/form-data; boundary*0=a",
            "multipart/form-data; boundary =a", "multipart/form-data; x=\"y; boundary=a\"; boundary=b"})
    @DisplayName("should find none where two readers could find two different ones")
    void shouldFindNone_whenAmbiguous(String contentType) {
        assertThat(MultipartBoundary.of(contentType)).isEmpty();
    }

    @Test
    @DisplayName("should accept the 70 characters that RFC 2046 allows and no more")
    void shouldLimitLength_toSeventyCharacters() {
        // Every punctuation mark it allows, and a space inside.
        String longest = "'()+_,-./:=? " + "a".repeat(57);

        assertThat(longest).hasSize(MultipartBoundary.MAX_LENGTH);
        assertThat(MultipartBoundary.of("multipart/form-data; boundary=\"" + longest + "\"")).contains(longest);
        assertThat(MultipartBoundary.of("multipart/form-data; boundary=\"" + longest + "a\"")).isEmpty();
    }
}
