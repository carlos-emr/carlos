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
package io.github.carlos_emr.carlos.form.engine.spec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("Strict JSON reader")
class StrictJsonUnitTest {
    private static SpecException refusal(byte[] bytes) {
        return catchThrowableOfType(SpecException.class, () -> StrictJson.read(bytes, "a.json"));
    }

    private static SpecException refusal(String text) {
        return refusal(text.getBytes(StandardCharsets.UTF_8));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {"a": 1, "a": 1}          | SCHEMA
            {"a": {"b": 1, "\\u0062": 2}} | SCHEMA
            {"a": 1} x                | SCHEMA
            {"a": 1} {}               | SCHEMA
            // note                   | SCHEMA
            {"a": 1,}                 | SCHEMA
            {'a': 1}                  | SCHEMA
            NaN                       | SCHEMA
            -Infinity                 | SCHEMA
            1e999999999               | SCHEMA
            1e-999999999              | SCHEMA
            [1, 01]                   | SCHEMA
            {"a": "b                  | SCHEMA
            """)
    @DisplayName("should refuse anything that is not strict JSON")
    void shouldRefuse_forInvalidText(String text, Code code) {
        assertThat(refusal(text)).as(text).isNotNull().extracting(SpecException::code).isEqualTo(code);
    }

    @Test
    @DisplayName("should name the place of a repeated key")
    void shouldNamePointer_forDuplicateKey() {
        assertThat(refusal("{\"pages\": [{\"id\": \"a\", \"id\": \"b\"}]}").pointer()).isEqualTo("/pages/0/id");
    }

    @Test
    @DisplayName("should refuse empty input, a byte order mark, another encoding and malformed UTF-8")
    void shouldRefuse_forOtherEncodings() {
        assertThat(refusal("")).isNotNull();
        assertThat(refusal("\uFEFF{}")).isNotNull();
        assertThat(refusal("{}".getBytes(StandardCharsets.UTF_16LE))).isNotNull();
        assertThat(refusal(new byte[] {'"', (byte) 0xc3, '"'})).hasMessage("is not UTF-8 text");
        assertThat(refusal(new byte[] {'"', (byte) 0xc0, (byte) 0xaf, '"'})).hasMessage("is not UTF-8 text");
    }

    @Test
    @DisplayName("should accept sixty levels and refuse sixty-one")
    void shouldRefuse_whenNestedTooDeep() throws Exception {
        assertThat(StrictJson.read(("[".repeat(60) + "]".repeat(60)).getBytes(StandardCharsets.UTF_8), "a.json").size()).isEqualTo(1);
        assertThat(refusal("[".repeat(61) + "]".repeat(61)).code()).isEqualTo(Code.LIMIT);
        assertThat(refusal("[".repeat(1_000_000)).code()).isEqualTo(Code.LIMIT);
    }

    @Test
    @DisplayName("should accept a file of 16 MiB and refuse one byte more")
    void shouldRefuse_whenTooLarge() throws Exception {
        byte[] largest = " ".repeat(16 * 1024 * 1024).getBytes(StandardCharsets.UTF_8);
        largest[0] = '1';
        assertThat(StrictJson.read(largest, "a.json").intValue()).isEqualTo(1);
        byte[] larger = java.util.Arrays.copyOf(largest, largest.length + 1);
        larger[largest.length] = ' ';
        assertThat(refusal(larger).code()).isEqualTo(Code.LIMIT);
    }

    @Test
    @DisplayName("should keep the exact decimal value of a number")
    void shouldKeepDecimals_withExactValue() throws Exception {
        assertThat(StrictJson.read("0.1000000000000000055511151231257827".getBytes(StandardCharsets.UTF_8), "a.json").decimalValue())
                .isEqualTo(new BigDecimal("0.1000000000000000055511151231257827"));
    }
}
