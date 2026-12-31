/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("unit")
@Tag("billing")
class RejectedClaimFileParserUnitTest {

    @Test
    void shouldShowTheReasonAndTheFile_ofARejection() {
        RejectedClaimFileParser report = parse("""
                HX1INVALID RECORD      00079VEH 0000001HEB V03D2026 1/2 + 50% & <FAKE>     \s
                HX2     HA123456.001     20261230     101500      20261231 \s
                HX9 and what follows is not shown
                """);

        assertThat(report.isComplete()).isTrue();
        assertThat(report.lines()).containsExactly(
                "M01 | Message Reason         Length     Msg Type   Filler  Record Image",
                "M02 | File:    File Name    Date:   Mail Date   Time: Mail Time     Process Date",
                "M01 | INVALID RECORD         00079   VEH   0000001   HEB V03D2026 1/2 + 50% & <FAKE>      ",
                "M02 | File:   HA123456.001    Date:   20261230   Time: 101500     PDate: 20261231");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "HX", "HX1 too short", "HX2 too short"})
    void shouldSayThatTheFileIsNotComplete_forALineThatIsTooShort(String line) {
        assertThat(parse("HX9\n" + line + "\nHX9").isComplete()).isFalse();
    }

    @Test
    void shouldSayThatTheFileIsNotComplete_whenItCannotBeRead() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("FAKE failure");
            }
        };

        assertThat(RejectedClaimFileParser.parse(broken).isComplete()).isFalse();
    }

    private static RejectedClaimFileParser parse(String file) {
        return RejectedClaimFileParser.parse(new ByteArrayInputStream(file.getBytes(StandardCharsets.UTF_8)));
    }
}
