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
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextMessageDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * Which ExcellerisON delivery is current (#6971 rules): the version history is refused rather than guessed
 * when a report is missing, is not an Ontario report, has no stored message or has a malformed number, and
 * the report identity ignores only the transmission fields, whatever shape the MSH segment has.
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
}
