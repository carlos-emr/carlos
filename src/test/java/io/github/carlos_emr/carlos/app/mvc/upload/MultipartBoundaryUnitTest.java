/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * Cases come from MultiReadHttpServletRequestUnitTest.java.
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.time.Duration;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

@Tag("unit")
@DisplayName("Boundary of a multipart body")
class MultipartBoundaryUnitTest {

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "Chromium, WebKit, Playwright|multipart/form-data; boundary=----WebKitFormBoundaryyc6tHlw0Ven2K7oH|----WebKitFormBoundaryyc6tHlw0Ven2K7oH",
            "Firefox|multipart/form-data; boundary=----geckoformboundary4a7f0c1d2e3b5a69788796a5b4c3d2e1|----geckoformboundary4a7f0c1d2e3b5a69788796a5b4c3d2e1",
            "Firefox until 2024|multipart/form-data; boundary=---------------------------974767299852498929531610575|---------------------------974767299852498929531610575",
            "curl|multipart/form-data; boundary=------------------------S3WjotEH4ehm0LJLfNgh6T|------------------------S3WjotEH4ehm0LJLfNgh6T",
            "Python requests|multipart/form-data; boundary=807acd9da48f91098c5dca9966492f30|807acd9da48f91098c5dca9966492f30",
            "Python email|multipart/form-data; boundary=\"===============7330845974216740156==\"|===============7330845974216740156==",
            "Node fetch|multipart/form-data; boundary=----formdata-undici-097117241967|----formdata-undici-097117241967",
            "release/excelleris_pull.py|multipart/form-data; boundary=----carlos-excelleris-9f86d081884c7d659a2feaa0c55ad015|----carlos-excelleris-9f86d081884c7d659a2feaa0c55ad015",
            "Apache HttpClient|multipart/form-data; charset=ISO-8859-1; boundary=httpclient_boundary_14591b0e-bc15-47c3-88d3-792b9e2a4cd6|httpclient_boundary_14591b0e-bc15-47c3-88d3-792b9e2a4cd6",
            "Spring|multipart/form-data;boundary=WG1wx1RpXWsMqlWIOIe5Zvm8i5kxn4|WG1wx1RpXWsMqlWIOIe5Zvm8i5kxn4",
            ".NET|multipart/form-data; boundary=\"5b0f7c3e-0a8d-4a7e-9b1c-2d3e4f5a6b7c\"|5b0f7c3e-0a8d-4a7e-9b1c-2d3e4f5a6b7c",
            "Dart|multipart/form-data; boundary=dart-http-boundary-+q_Z.7Yx-e2ZtG4F9kPzQ0mWcVbN1sLdR3uJh5T8|dart-http-boundary-+q_Z.7Yx-e2ZtG4F9kPzQ0mWcVbN1sLdR3uJh5T8",
            "Jakarta Mail|multipart/mixed; boundary=\"----=_Part_0_1551446957.1798554533654\"|----=_Part_0_1551446957.1798554533654",
            "Apache CXF|multipart/related; type=\"application/xop+xml\"; boundary=\"uuid:7f1c0a52-3b6e-4bd5-9c2a-0d4e5f6a7b8c\"; start=\"<root.message@cxf.apache.org>\"; start-info=\"text/xml\"|uuid:7f1c0a52-3b6e-4bd5-9c2a-0d4e5f6a7b8c"})
    @DisplayName("should find the boundary that browsers and HTTP clients send")
    void shouldFindBoundary_ofRealClients(String client, String contentType, String boundary) {
        assertThat(MultipartBoundary.of(contentType)).contains(boundary);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "Multipart/Form-Data; BOUNDARY=abc|abc", "multipart/mixed; boundary=a|a",
            "multipart/form-data;charset=UTF-8 ;\tboundary=abc ; x=y|abc", "multipart/form-data; boundary=abc; x=\"\"|abc",
            "multipart/form-data; boundary=!#$|", "multipart/form-data; boundary=a'+_.-b|a'+_.-b",
            "multipart/form-data; boundary=\"a,b c\"|a,b c", "multipart/form-data; boundary=\"a=b\"|a=b"})
    @DisplayName("should follow the grammar in everything it allows")
    void shouldFollowGrammar_forEverythingAllowed(String contentType, String boundary) {
        assertThat(MultipartBoundary.of(contentType)).isEqualTo(Optional.ofNullable(boundary));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"multipart/form-data", "multipart/form-data; charset=UTF-8",
            "multipart/form-data; boundary", "multipart/form-data; boundary=", "multipart/form-data; boundary=\"\"",
            "multipart/form-data; boundary=abc\tdef", "multipart/form-data; boundary=abc\u00e9",
            "multipart/form-data; boundary=\"abc\u00e9\"", "multipart/form-data; boundary=\"abc \"",
            "multipart/form-data; boundary=\"a%b\"", "multipart/form-data; boundary=\"a\nb\""})
    @DisplayName("should find none that is missing or malformed")
    void shouldFindNone_whenMissingOrMalformed(String contentType) {
        assertThat(MultipartBoundary.of(contentType)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"multipart/form-data; boundary=a; boundary=b", "multipart/form-data; boundary=a; boundary=a",
            "multipart/form-data; Boundary=a; boundary=b", "multipart/form-data; boundary=a,b",
            "multipart/form-data; boundary=a, multipart/form-data; boundary=b",
            "multipart/form-data; boundary*=UTF-8''a; boundary=b", "multipart/form-data; boundary=b; boundary*=UTF-8''a",
            "multipart/form-data; boundary*0=a", "multipart/form-data; x=\"y; boundary=a\"; boundary=b",
            "multipart/form-data; x=\"foo; boundary=FAKE; bar=baz\"", "multipart/form-data; boundary=b; x=\"foo; bar=baz\"",
            "multipart/form-data; x=\"boundary=a\"; boundary=b", "multipart/form-data; boundary=b; x=\"Boundary=a\"",
            "multipart/form-data; xboundary=a; boundary=b", "multipart/form-data; boundary=\"a boundary=b\"",
            "multipart/form-data; boundary=\"a, Boundary =b\"", "multipart/form-data; boundary=\"boundary=\""})
    @DisplayName("should find none where two readers could find two different ones")
    void shouldFindNone_whenAmbiguous(String contentType) {
        assertThat(MultipartBoundary.of(contentType)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"boundary=abc", "; boundary=abc", "multipart; boundary=abc", "/form-data; boundary=abc",
            "multipart/; boundary=abc", "multipart/form-data boundary=abc", "multipart/form-data, text/plain; boundary=abc",
            "multipart/form-data; boundary =abc", "multipart/form-data; boundary= abc", "multipart/form-data; boundary= \"abc\"",
            "multipart/form-data; boundary = abc", "multipart/form-data; boundary=abc;", "multipart/form-data;; boundary=abc",
            "multipart/form-data; =x; boundary=abc", "multipart/form-data; x; boundary=abc", "multipart/form-data; x=; boundary=abc",
            "multipart/form-data; boundary=\"", "multipart/form-data; boundary=\"abc", "multipart/form-data; boundary=abc\"",
            "multipart/form-data; boundary=\"abc\"def", "multipart/form-data; boundary=\"ab\"c\"",
            "multipart/form-data; boundary=\"a\\bc\"", "multipart/form-data; x=\"a\\\"b\"; boundary=abc"})
    @DisplayName("should find none where anything is out of order")
    void shouldFindNone_whenOutOfOrder(String contentType) {
        assertThat(MultipartBoundary.of(contentType)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(chars = {' ', '(', ')', '<', '>', '@', ',', ';', ':', '\\', '"', '/', '[', ']', '?', '='})
    @DisplayName("should find none where a value needs quotes and has none")
    void shouldFindNone_whenQuotesAreMissing(char mark) {
        assertThat(MultipartBoundary.of("multipart/form-data; boundary=a" + mark + "b")).isEmpty();
    }

    @Test
    @DisplayName("should take no longer for a long header than its length asks for")
    void shouldStayFast_forLongHeader() {
        String endless = "multipart/form-data" + "; x=y".repeat(200_000) + "; boundary=a b";

        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> assertThat(MultipartBoundary.of(endless)).isEmpty());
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
