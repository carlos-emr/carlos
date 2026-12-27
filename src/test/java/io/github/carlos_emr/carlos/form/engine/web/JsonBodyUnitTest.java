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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.type;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.DelegatingServletInputStream;
import org.springframework.mock.web.MockHttpServletRequest;

@Tag("unit")
class JsonBodyUnitTest {
    private static final Set<String> KNOWN = Set.of("a", "b");

    private static JsonBody parse(String text) throws RequestRefused {
        return JsonBody.parse(text.getBytes(StandardCharsets.UTF_8), KNOWN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "{", "[]", "1", "null", "\"a\"", "{\"a\":1,\"a\":2}", "{\"b\":{\"x\":1,\"x\":1}}", "{\"a\":1} {}", "{\"a\":1}x", "{'a':1}", "{a:1}",
            "{\"a\":1,}", "{\"a\":NaN}", "{\"a\":01}", "{/**/\"a\":1}", "{\"c\":\"secret\"}", "\ufeff{\"a\":1}"})
    void shouldRefuseABody_thatIsNotOneStrictObject(String body) {
        assertThatThrownBy(() -> parse(body)).isInstanceOf(RequestRefused.class).asInstanceOf(type(RequestRefused.class))
                .satisfies(refusal -> assertThat(refusal.status()).isEqualTo(400), refusal -> assertThat(refusal.getMessage()).doesNotContain("secret"),
                        refusal -> assertThat(refusal.getCause()).isNull());
    }

    @Test
    void shouldRefuseDeepNesting_beforeItCostsAnything() {
        assertThatThrownBy(() -> parse("{\"a\":" + "[".repeat(100_000) + "]".repeat(100_000) + "}")).isInstanceOf(RequestRefused.class);
    }

    @Test
    void shouldRefuseBytes_thatAreNotUtf8() {
        byte[] latin = "{\"a\":\"\u00e9\"}".getBytes(StandardCharsets.ISO_8859_1);
        byte[] wide = "{\"a\":\"x\"}".getBytes(StandardCharsets.UTF_16LE);

        assertThatThrownBy(() -> JsonBody.parse(latin, KNOWN)).isInstanceOf(RequestRefused.class);
        assertThatThrownBy(() -> JsonBody.parse(wide, KNOWN)).isInstanceOf(RequestRefused.class);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "text/plain", "application/x-www-form-urlencoded", "multipart/form-data; boundary=x", "application/json;charset=ISO-8859-1", "nonsense",
            "application/json5", "text/json"})
    void shouldRefuseAnotherContentType_withoutReadingTheBody(String contentType) {
        var request = new MockHttpServletRequest() {
            @Override
            public DelegatingServletInputStream getInputStream() {
                throw new AssertionError("The body was read");
            }
        };
        if (contentType != null) request.setContentType(contentType);

        assertThatThrownBy(() -> JsonBody.read(request, KNOWN)).asInstanceOf(type(RequestRefused.class)).extracting(RequestRefused::status).isEqualTo(415);
    }

    @ParameterizedTest
    @ValueSource(strings = {"application/json", "application/json;charset=UTF-8", "application/json; charset=utf-8"})
    void shouldAcceptJson_withOrWithoutItsOnlyCharset(String contentType) throws Exception {
        var request = new MockHttpServletRequest();
        request.setContentType(contentType);
        request.setContent("{\"a\":\"\u00e9\"}".getBytes(StandardCharsets.UTF_8));

        assertThat(JsonBody.read(request, KNOWN).text("a", 5)).isEqualTo("\u00e9");
    }

    @ParameterizedTest
    @CsvSource({"4194305", "-1"})
    void shouldRefuseALargeBody_whetherOrNotTheLengthIsDeclared(long declared) {
        long[] read = {0};
        var endless = new InputStream() {
            @Override
            public int read() {
                read[0]++;
                return ' ';
            }
        };
        var request = new MockHttpServletRequest() {
            @Override
            public long getContentLengthLong() {
                return declared;
            }

            @Override
            public DelegatingServletInputStream getInputStream() {
                return new DelegatingServletInputStream(endless);
            }
        };
        request.setContentType("application/json");

        assertThatThrownBy(() -> JsonBody.read(request, KNOWN)).asInstanceOf(type(RequestRefused.class)).extracting(RequestRefused::status).isEqualTo(413);
        assertThat(read[0]).isLessThanOrEqualTo(4 * 1024 * 1024 + 1);
    }

    @Test
    void shouldReadTheTypedFields_andRefuseAnyOtherType() throws RequestRefused {
        JsonBody body = parse("{\"a\":true,\"b\":[\"x\",\"calculation:y\"]}");

        assertThat(body.flag("a")).isTrue();
        assertThat(body.names("b", 2)).containsExactly("x", "calculation:y");
        assertThat(body.flag("missing")).isFalse();
        assertThat(body.text("missing", 1)).isNull();
        assertThat(body.object("missing").isEmpty()).isTrue();
        assertThatThrownBy(() -> body.text("a", 10)).isInstanceOf(RequestRefused.class);
        assertThatThrownBy(() -> body.names("b", 1)).isInstanceOf(RequestRefused.class);
        assertThatThrownBy(() -> body.object("b")).isInstanceOf(RequestRefused.class);
        assertThatThrownBy(() -> body.requiredText("missing", 1)).isInstanceOf(RequestRefused.class);
        JsonBody repeated = parse("{\"b\":[\"x\",\"x\"]}");
        assertThatThrownBy(() -> repeated.names("b", 9)).isInstanceOf(RequestRefused.class);
        JsonBody written = parse("{\"a\":\"true\"}");
        assertThatThrownBy(() -> written.flag("a")).isInstanceOf(RequestRefused.class);
        assertThatThrownBy(() -> written.text("a", 3)).isInstanceOf(RequestRefused.class);
        assertThat(written.text("a", 4)).isEqualTo("true");
    }
}
