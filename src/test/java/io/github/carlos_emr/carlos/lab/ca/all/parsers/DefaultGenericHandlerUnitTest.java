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
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;

import ca.uhn.hl7v2.HL7Exception;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class DefaultGenericHandlerUnitTest {
    @Test
    void shouldKeepPayloadSpaces_whenSegmentsAndContinuationsAreIndented() {
        String input = "  MSH|AB\r\n  OBX|one\r\n  two\r\n\tend  \r\n  NTE|last";
        assertThat(DefaultGenericHandler.normalizeSegments(input)).isEqualTo("MSH|AB\rOBX|one  two\tend  \rNTE|last");
        assertThat(DefaultGenericHandler.normalizeSegments("MSH*AB\nOBX*one\n abc*two\nZ12*three"))
                .isEqualTo("MSH*AB\rOBX*one abc*two\rZ12*three");
    }

    @Test
    void shouldKeepTheDefaultSeparator_whenTheFirstSegmentIsNotAHeader() {
        assertThat(DefaultGenericHandler.normalizeSegments("OBX|text\n  wrapped\nNTE|note"))
                .isEqualTo("OBX|text  wrapped\rNTE|note");
    }

    @Test
    void shouldPreserveTheLastCharacters_whenJoiningWrappedLines() {
        String expected = "MSH|AB\rOBX|oneTwoXY\rNTE|last99";
        for (String separator : new String[]{"\n", "\r\n"}) {
            String input = String.join(separator, "MSH|AB", "   ", "OBX|one", "TwoXY", "NTE|last99", "");
            assertThat(DefaultGenericHandler.normalizeSegments(input)).isEqualTo(expected);
        }
        assertThat(DefaultGenericHandler.normalizeSegments(expected)).isEqualTo(expected);
        assertThat(DefaultGenericHandler.normalizeSegments("MSH*AB\nPID*CD")).isEqualTo("MSH*AB\rPID*CD");
        assertThat(DefaultGenericHandler.normalizeSegments("MSH\n")).isEqualTo("MSH");
        assertThat(DefaultGenericHandler.normalizeSegments("MSH|AB\nOBX|XY\nZ")).endsWith("OBX|XYZ");
        assertThat(DefaultGenericHandler.normalizeSegments("\n\n")).isEmpty();
    }

    @ParameterizedTest(name = "HL7 {0}")
    @ValueSource(strings = {"2.1", "2.2", "2.3", "2.3.1", "2.4", "2.5", "2.5.1", "2.6", "2.7"})
    void shouldShowEveryOrderAndResult_forEveryHl7Version(String version) throws HL7Exception {
        var handler = new DefaultGenericHandler();
        handler.init(report(version));

        assertThat(handler.getPatientName()).isEqualTo("Patient FAKE");
        assertThat(handler.getTimeStamp(1, 0)).isEqualTo("2026-03-10 08:00:00");
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getOBRName(0)).isEqualTo("Chemistry");
        assertThat(handler.getOBRName(1)).isEqualTo("Haematology");
        assertThat(handler.getOBXCount(0)).isEqualTo(2);
        assertThat(handler.getOBXCount(1)).isEqualTo(1);
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Creatinine");
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("611");
        assertThat(handler.getOBXUnits(0, 0)).isEqualTo("umol/L");
        assertThat(handler.getOBXAbnormalFlag(0, 1)).isEqualTo("HH");
        assertThat(handler.isOBXAbnormal(1, 0)).isTrue();
        assertThat(handler.getOBXResult(1, 0)).isEqualTo("61");
        assertThat(handler.getOBXCommentCount(1, 0)).isEqualTo(1);
        assertThat(handler.getOBXComment(1, 0, 0)).isEqualTo("Called to the ward & confirmed");
        assertThat(handler.getOBXFinalResultCount()).isEqualTo(3);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource({"CML,2.3.1", "CML,2.5", "CML,2.5.1", "TRUENORTH,2.5", "Spire,2.3.1", "EPSILON,2.5", "OTHER,2.2"})
    void shouldShowTheResults_whenTheReaderOfTheLaboratoryCannotReadTheVersion(String type, String version) {
        MessageHandler handler = Factory.getHandler(type, report(version));

        assertThat(handler).isExactlyInstanceOf(DefaultGenericHandler.class);
        assertThat(handler.getOBXResult(0, 1)).isEqualTo("6.9");
        assertThat(MessageHandler.hasCurrentAbnormalResult(handler)).isTrue();
    }

    @Test
    void shouldRejectInvalidMonthsImpossibleDatesAndTrailingGarbage_inSafeFormatDateTimeAndBirthDateAsSent() {
        // Invalid months 13-99 must never truncate to a year alone.
        assertThat(DefaultGenericHandler.safeFormatDateTime("198013")).isEmpty();
        assertThat(DefaultGenericHandler.safeFormatDateTime("198099")).isEmpty();
        assertThat(DefaultGenericHandler.safeFormatDateTime("202613-0400")).isEmpty();
        assertThat(DefaultGenericHandler.birthDateAsSent("198013")).isEqualTo("198013");
        assertThat(DefaultGenericHandler.birthDateAsSent("198099")).isEqualTo("198099");

        // Unknown month 00 remains supported as year-only precision.
        assertThat(DefaultGenericHandler.safeFormatDateTime("198000")).isEqualTo("1980");
        assertThat(DefaultGenericHandler.birthDateAsSent("198000")).isEqualTo("1980");

        // Non-timestamp trailing garbage must never be stripped into a valid date.
        assertThat(DefaultGenericHandler.safeFormatDateTime("19800615XYZ")).isEmpty();
        assertThat(DefaultGenericHandler.birthDateAsSent("19800615XYZ")).isEqualTo("19800615XYZ");
        assertThat(DefaultGenericHandler.birthDateAsSent("19800615 12:00")).isEqualTo("19800615 12:00");

        // Impossible calendar dates must fail strictly instead of rolling over.
        assertThat(DefaultGenericHandler.safeFormatDateTime("20260230")).isEmpty();
        assertThat(DefaultGenericHandler.safeFormatDateTime("20260600")).isEmpty();
        assertThat(DefaultGenericHandler.safeFormatDateTime("20230229")).isEmpty();
        assertThat(DefaultGenericHandler.safeFormatDateTime("20240229")).isEqualTo("2024-02-29");
        assertThat(DefaultGenericHandler.birthDateAsSent("20260230")).isEqualTo("20260230");
        assertThat(DefaultGenericHandler.birthDateAsSent("20260600")).isEqualTo("20260600");

        // Valid HL7 TS tails and ISO forms stay supported.
        assertThat(DefaultGenericHandler.birthDateAsSent("19800615000000.123+1400")).isEqualTo("1980-06-15");
        assertThat(DefaultGenericHandler.birthDateAsSent("19800615240000")).isEqualTo("1980-06-15");
        assertThat(DefaultGenericHandler.birthDateAsSent("1980-06-15")).isEqualTo("1980-06-15");
        assertThat(DefaultGenericHandler.birthDateAsSent("1980-06")).isEqualTo("1980-06");
        assertThat(DefaultGenericHandler.birthDateAsSent("1980")).isEqualTo("1980");
    }

    private static String report(String version) {
        return "MSH|^~\\&|FAKELAB|TEST|CARLOS|TEST|20260310120000||ORU^R01|FAKE-1|P|" + version + "\r"
                + "PID|1||9999999998||FAKE^Patient||19800102|F\r"
                + "ORC|RE||FAKEACC\r"
                + "OBR|1||FAKEACC|CHEM^Chemistry|||20260310080000||||||||||||||||||F\r"
                + "OBX|1|NM|CRE^Creatinine||611|umol/L|60-110|HH|||F\r"
                + "OBX|2|NM|K^Potassium||6.9|mmol/L|3.5-5.0|HH|||F\r"
                + "ORC|RE||FAKEACC\r"
                + "OBR|2||FAKEACC|HAEM^Haematology|||20260310080000||||||||||||||||||F\r"
                + "OBX|1|NM|HGB^Haemoglobin||61|g/L|120-160|LL|||F\r"
                + "NTE|1||Called to the ward \\T\\ confirmed\r";
    }
}
