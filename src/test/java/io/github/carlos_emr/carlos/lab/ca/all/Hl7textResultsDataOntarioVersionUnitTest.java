/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 */
package io.github.carlos_emr.carlos.lab.ca.all;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.dao.MeasurementMapDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Which ExcellerisON delivery is current: the version history is refused rather than guessed when a report
 * is missing, is not an Ontario report, has no stored message or has a malformed number, and the report
 * identity ignores only the transmission fields, whatever shape the MSH segment has. Also which results of
 * a report are left out of filing before any mapping is read.
 */
@Tag("unit")
@Tag("lab")
@DisplayName("Hl7textResultsData Ontario version history")
class Hl7textResultsDataOntarioVersionUnitTest extends CarlosUnitTestBase {

    private Hl7TextMessageDao messages;
    private final List<Hl7TextMessage> stored = new ArrayList<>();

    @BeforeEach
    void setUp() throws Exception {
        // Register a mock for every static DAO field before the class loads, as its own test does.
        for (var field : Hl7textResultsData.class.getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(field.getModifiers()) && field.getName().endsWith("Dao")) {
                createAndRegisterMock(field.getType());
            }
        }
        messages = createAndRegisterMock(Hl7TextMessageDao.class);
        when(messages.findByIds(anyList())).thenAnswer(call -> {
            List<Integer> ids = call.getArgument(0);
            return stored.stream().filter(report -> ids.contains(report.getId())).toList();
        });
    }

    private void store(int id, String type, String body) {
        var report = new Hl7TextMessage();
        ReflectionTestUtils.setField(report, "id", id);
        report.setType(type);
        report.setBase64EncodedeMessage(body);
        stored.add(report);
    }

    private static String encoded(String message) {
        return Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.ISO_8859_1));
    }

    private static String identity(String message) {
        return Hl7textResultsData.ontarioReportIdentity(encoded(message));
    }

    @Test
    void shouldPickTheNewestDistinctReport_whenEveryVersionIsStored() {
        store(1, "ExcellerisON", encoded("ORIGINAL"));
        store(2, "ExcellerisON", encoded("CORRECTION"));
        store(3, "ExcellerisON", encoded("ORIGINAL"));

        assertThat(Hl7textResultsData.currentVersion(new String[]{"1", "2", "3"}, false, true)).isEqualTo("2");
        when(messages.find(1)).thenReturn(stored.getFirst());
        assertThat(Hl7textResultsData.currentMeasurementVersion(new String[]{"1", "2", "3"})).isEqualTo("2");
    }

    @Test
    void shouldKeepTheOnlyOntarioReport_withoutReadingAResendHistory() {
        assertThat(Hl7textResultsData.currentVersion(new String[]{"1"}, false, true)).isEqualTo("1");

        verify(messages, never()).findByIds(anyList());
    }

    @Test
    void shouldRefuseTheHistory_whenAVersionIsNoLongerStored() {
        store(1, "ExcellerisON", encoded("ORIGINAL"));

        assertThatThrownBy(() -> Hl7textResultsData.currentVersion(new String[]{"1", "2"}, false, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Missing Ontario report in version history");
    }

    @Test
    void shouldRefuseTheHistory_whenAVersionIsNotAnOntarioReport() {
        store(1, "ExcellerisON", encoded("ORIGINAL"));
        store(2, "CML", encoded("CORRECTION"));

        assertThatThrownBy(() -> Hl7textResultsData.currentVersion(new String[]{"1", "2"}, false, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Incomplete Ontario report in version history");
    }

    @Test
    void shouldRefuseTheHistory_whenAVersionHasNoStoredMessage() {
        store(1, "ExcellerisON", encoded("ORIGINAL"));
        store(2, "ExcellerisON", " ");

        assertThatThrownBy(() -> Hl7textResultsData.currentVersion(new String[]{"1", "2"}, false, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Incomplete Ontario report in version history");
    }

    @Test
    void shouldRefuseTheHistory_whenALabNumberIsNotNumeric() {
        store(1, "ExcellerisON", encoded("ORIGINAL"));

        assertThatThrownBy(() -> Hl7textResultsData.currentVersion(new String[]{"1", "2a"}, false, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Malformed lab number in Ontario version history")
                .hasCauseInstanceOf(NumberFormatException.class);
    }

    @Test
    void shouldIgnoreEmptySegments_whenComparingDeliveries() {
        String sent = "MSH|^~\\&|LAB|FAC|EMR||20260312130000||ORU^R01|CTRL-1|P|2.3.1\rOBX|1|NM|A1C||5.7\r";

        assertThat(identity(sent.replace("\rOBX", "\r\r\rOBX"))).isEqualTo(identity(sent));
    }

    @Test
    void shouldKeepAShortMshSegmentWhole_whenItHasNoTransmissionFields() {
        // "MSH" alone names no separator, and an MSH of six fields carries neither MSH-7 nor MSH-10:
        // nothing is cleared, so any difference in them is a different report.
        assertThat(identity("MSH\rOBX|1|NM|A1C||5.7\r")).isEqualTo("MSH\rOBX|1|NM|A1C||5.7\r");
        String shortHeader = "MSH|^~\\&|LAB|FAC|EMR\rOBX|1|NM|A1C||5.7\r";
        assertThat(identity(shortHeader)).isEqualTo(shortHeader);
        assertThat(identity(shortHeader.replace("EMR", "EMR2"))).isNotEqualTo(identity(shortHeader));
    }

    @Test
    void shouldClearTheMessageTime_whenTheMshSegmentEndsBeforeTheControlId() {
        // Eight fields: MSH-7 (the message time) is present and cleared; there is no MSH-10 to clear.
        String first = "MSH|^~\\&|LAB|FAC|EMR||20260312130000|\rOBX|1|NM|A1C||5.7\r";
        String resent = first.replace("20260312130000", "20260313090000");

        assertThat(identity(resent)).isEqualTo(identity(first));
        assertThat(identity(first.replace("FAC", "FAC2"))).isNotEqualTo(identity(first));
    }

    /**
     * Which results of a report are left out before any mapping or filter is read. An Ontario result with an
     * empty name still files when it carries a code, since the code is what finds its flowsheet; any other
     * result with an empty name is left out, as before.
     */
    @Nested
    @DisplayName("results left out of filing")
    class SkippedResults {

        @BeforeEach
        void mapNothing() {
            createAndRegisterMock(MeasurementMapDao.class);
        }

        private List<FiledMeasurementDto> filed(String type, String result, String identifier, String name,
                String status) {
            MessageHandler report = mock(MessageHandler.class);
            when(report.getMsgType()).thenReturn(type);
            when(report.getOBRCount()).thenReturn(1);
            when(report.getOBXCount(0)).thenReturn(1);
            when(report.getOBXResult(0, 0)).thenReturn(result);
            when(report.getOBXIdentifier(0, 0)).thenReturn(identifier);
            when(report.getOBXName(0, 0)).thenReturn(name);
            when(report.getOBXResultStatus(0, 0)).thenReturn(status);
            when(report.getOBXReferenceRange(0, 0)).thenReturn("");
            when(report.getTimeStamp(0, 0)).thenReturn("2026-03-10 07:00:00");
            CarlosProperties properties = mock(CarlosProperties.class);
            when(properties.getProperty("HL7_LAB_MEASUREMENT_FILTER", Hl7textResultsData.NO_FILTER)).thenReturn(".*");
            when(properties.getProperty("MAP_BY_IDENTIFIER_AND_NAME", "false")).thenReturn("false");
            try (MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
                configuration.when(CarlosProperties::getInstance).thenReturn(properties);
                return Hl7textResultsData.buildFiledMeasurements(report, "4616", 42);
            }
        }

        @ParameterizedTest(name = "{0} result, code \"{1}\": filed {2}")
        @CsvSource(delimiter = ';', value = {
                "CML;          1234-5; 0",
                "ExcellerisON; '';     0",
                "ExcellerisON; '  ';   0",
                "ExcellerisON; 1234-5; 1"})
        void shouldFileAnEmptyNamedResult_onlyWhenItIsAnOntarioResultWithACode(String type, String identifier,
                int expected) {
            assertThat(filed(type, "4.3", identifier, "", "F")).hasSize(expected);
        }

        @Test
        void shouldFileTheResult_whenTheReportGivesNoNameAtAll() {
            assertThat(filed("CML", "4.3", "1234-5", null, "F")).hasSize(1);
        }

        @ParameterizedTest(name = "result \"{0}\", status {1}")
        @CsvSource(delimiter = ';', value = {"'';  F", "DNR; F", "4.3; DNS"})
        void shouldLeaveTheResultOut_whenItIsEmptyOrNotReported(String result, String status) {
            assertThat(filed("ExcellerisON", result, "1234-5", "HbA1c", status)).isEmpty();
        }
    }
}
