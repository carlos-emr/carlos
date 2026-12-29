/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("fast")
@Tag("security")
@DisplayName("Address of this application with parameters")
class LocalAddressUnitTest {

    @Test
    @DisplayName("should add parameters in the order they are given")
    void shouldAddParameters_inOrder() {
        assertThat(LocalAddress.of("/tickler/list").with("b", 2).with("a", "x")).hasToString("/tickler/list?b=2&a=x");
    }

    @Test
    @DisplayName("should continue a query that is there already")
    void shouldContinueQuery_whenPathHasOne() {
        assertThat(LocalAddress.of("/tickler/list?view=all").with("a", 1)).hasToString("/tickler/list?view=all&a=1");
    }

    @Test
    @DisplayName("should stay as it is without parameters")
    void shouldKeepPath_withoutParameters() {
        assertThat(LocalAddress.of("/tickler/list")).hasToString("/tickler/list");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '\'', textBlock = """
            a&b=c#d?e        | a%26b%3Dc%23d%3Fe
            two words        | two+words
            r\u00e9sum\u00e9 | r%C3%A9sum%C3%A9
            //evil.example/  | %2F%2Fevil.example%2F
            1+1%             | 1%2B1%25
            """)
    @DisplayName("should encode a value so that it stays one value")
    void shouldEncodeValue_withSpecialCharacters(String value, String encoded) {
        assertThat(LocalAddress.of("/a").with("name", value)).hasToString("/a?name=" + encoded);
    }

    @Test
    @DisplayName("should keep a line break out of the header")
    void shouldEncodeValue_withLineBreak() {
        assertThat(LocalAddress.of("/a").with("name", "x\r\nSet-Cookie: a=b"))
                .hasToString("/a?name=x%0D%0ASet-Cookie%3A+a%3Db");
    }

    @Test
    @DisplayName("should send a missing value as an empty one unless it is optional")
    void shouldDistinguish_missingAndOptionalValues() {
        assertThat(LocalAddress.of("/a").with("b", null).withOptional("c", null).withOptional("d", "")
                .withOptional("e", " ").with("f", "")).hasToString("/a?b=&e=+&f=");
    }
}
