/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ca.uhn.hl7v2.HL7Exception;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import org.apache.logging.log4j.Logger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

@Tag("unit")
@Tag("fast")
@Tag("lab")
@DisplayName("CML patient details, notes and order status")
class CmlNoteFormattingUnitTest {
    private static final String ORDER = "OBR|1|PL1|ACC1|CHEM^Chemistry^L";
    private static final String RESULT = "OBX|1|NM|K^Potassium^L||4.1|mmol/L|3.5-5.0|N|||F";

    private static CMLHandler report(String... segments) throws HL7Exception {
        return reportWithIdentifiers("9999999999", "", segments);
    }

    private static CMLHandler reportWithIdentifiers(String externalId, String alternateId, String... segments)
            throws HL7Exception {
        CMLHandler handler = new CMLHandler();
        handler.init(String.join("\r",
                "MSH|^~\\&|CML|CARLOSTEST|OSCAR|OSCAR|20261001101500||ORU^R01|MSG1|P|2.3",
                "PID||" + externalId + "|ACC1|" + alternateId + "|FAKE^PATIENT||19800102|F",
                String.join("\r", segments)) + "\r");
        return handler;
    }

    @ParameterizedTest
    @CsvSource({
            "'', 1234567890^AB, 1234567890, AB",
            "MU9876543210, 0123456789^XY^ON, 0123456789, XY",
            "'', 1234567890, 1234567890, ''",
            "'', 1234567890^^ON, 1234567890, ''",
            "'', 1234567890^7^M10, 1234567890, ''",
            "'', 1234567890^AB^M11, 1234567890, ''",
            "'', 1234567890^A1, 1234567890, ''",
            "'', 1234567890^ABC, 1234567890, ''",
            "'', LOCAL^AB, LOCAL, ''",
            "MU9876543210^XY, '', 9876543210, ''",
            "MU9876543210, ^AB^ON, 9876543210, ''",
            "'', ^AB, '', ''"
    })
    void shouldKeepTheVersionSeparate_whenReadingCmlPatientIdentifiers(String externalId, String alternateId,
            String number, String version) throws HL7Exception {
        CMLHandler handler = reportWithIdentifiers(externalId, alternateId, ORDER, RESULT);

        assertThat(handler.getHealthNum()).isEqualTo(number);
        assertThat(handler.getHealthNumVersion()).isEqualTo(version);
    }

    @Test
    void shouldJoinPatientNotesInOrder_whenSomeRepetitionsAndSegmentsAreEmpty() throws HL7Exception {
        CMLHandler handler = report(
                "NTE|1|L|Fasting\\.br\\confirmed~~literal \\E\\.br\\E\\",
                "NTE|2|L|",
                "NTE|3|P|NULL~A\\R\\B",
                ORDER, RESULT);

        assertThat(handler.getNteForPID()).isEqualTo("Fasting<br />confirmed\nliteral \\.br\\\nNULL\nA~B");
        assertThat(handler.getOBRCommentCount(0)).isZero();
        assertThat(handler.getOBXCommentCount(0, 0)).isZero();
    }

    @Test
    void shouldKeepOrderDelimiters_whenFormattingAndLiteralBreaksShareOneRepetition() throws HL7Exception {
        CMLHandler handler = report(ORDER,
                "NTE|1|L|Keep \\E\\.br\\E\\ here\\.br\\A\\F\\B\\S\\C\\T\\D\\R\\E~~Final",
                "NTE|2|L|Send to clinic",
                RESULT);

        assertThat(handler.getNteForPID()).isEmpty();
        assertThat(handler.getOBRCommentCount(0)).isEqualTo(2);
        assertThat(handler.getOBRComment(0, 0)).isEqualTo("Keep \\.br\\ here<br />A|B^C&D~E\nFinal");
        assertThat(handler.getOBRComment(0, 1)).isEqualTo("Send to clinic");
        assertThat(handler.getOBXCommentCount(0, 0)).isZero();
    }

    @Test
    void shouldKeepEachResultNoteWithItsObservation_whenTheNextNoteHasNoText() throws HL7Exception {
        CMLHandler handler = report(ORDER, RESULT,
                "NTE|1|L|Sample\\.br\\kept cold\\.br\\overnight~~literal \\E\\.br\\E\\",
                "NTE|2|L|First~  ~Keep  both spaces~Last",
                "OBX|2|NM|NA^Sodium^L||140|mmol/L|135-145|N|||F",
                "NTE|1|L|");

        assertThat(handler.getOBXCommentCount(0, 0)).isEqualTo(2);
        assertThat(handler.getOBXComment(0, 0, 0)).isEqualTo("Sample<br />kept cold<br />overnight\nliteral \\.br\\");
        assertThat(handler.getOBXComment(0, 0, 1)).isEqualTo("First\nKeep  both spaces\nLast");
        assertThat(handler.getOBXCommentCount(0, 1)).isZero();
        assertThat(handler.getOBXComment(0, 1, 0)).isEmpty();
    }

    @Test
    void shouldKeepOnlyTheHeaderWithAComment_whenBothResultsAreOtherwiseEmpty() throws HL7Exception {
        CMLHandler handler = report(ORDER,
                "OBX|1|TX||EMPTY|||||||F",
                "OBX|2|TX||NOTE|||||||F",
                "NTE|1|L|Repeat sample requested");

        assertThat(handler.getHeaders()).containsExactly("NOTE");
    }

    @Test
    void shouldReturnNoNotesAndDeclineComparison_whenAnOrderIsMissing() throws HL7Exception {
        CMLHandler handler = report(ORDER, "NTE|1|L|Fasting", RESULT);
        // HAPI creates an empty group if asked for the next repetition, so skip one.
        int missingOrder = handler.getOBRCount() + 1;

        assertThat(handler.getOBRCommentCount(missingOrder)).isZero();
        assertThat(handler.canCompareOrderWithOlis(missingOrder)).isFalse();
        assertThat(handler.getOBRCount()).isOne();
        assertThat(handler.getOBRCommentCount(0)).isOne();
        assertThat(handler.canCompareOrderWithOlis(0)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({
            "NW, CM, F, F, true",
            "CA, CM, F, F, false",
            "RE, CA, F, F, false",
            "RE, F,  P, F, false",
            "RE, C,  F, F, false",
            "RE, F,  C, F, false",
            "RE, F,  C, C, true",
            "RE, C,  F, c, true"
    })
    void shouldCompareOnlyCompletedOrdersWithOlis_andRequireACorrectedObservationForCorrections(
            String control, String orderStatus, String resultStatus, String secondObservationStatus,
            boolean comparable) throws HL7Exception {
        CMLHandler handler = report(
                "ORC|" + control + "|PL1|ACC1||" + orderStatus,
                ORDER + "|".repeat(21) + resultStatus, // OBR-25
                RESULT,
                "OBX|2|NM|NA^Sodium^L||140|mmol/L|135-145|N|||" + secondObservationStatus);

        assertThat(handler.canCompareOrderWithOlis(0)).isEqualTo(comparable);
    }

    @Test
    void shouldLogTheFailureWithoutTheBirthDate_whenTheDateParserFails() throws Exception {
        CMLHandler handler = report(ORDER, RESULT);
        handler.logger = mock(Logger.class);
        String dob = handler.getDOB();
        assertThat(dob).isEqualTo("1980-01-02");
        try (var formatters = mockConstruction(SimpleDateFormat.class, (formatter, context) ->
                when(formatter.parse(dob)).thenThrow(new ParseException("Unparseable date " + dob, 0)))) {
            assertThat(handler.getAge()).isEqualTo("N/A");
        }

        var trace = ArgumentCaptor.forClass(String.class);
        verify(handler.logger).error(eq("Could not get age: {}"), trace.capture());
        assertThat(trace.getValue()).contains("ParseException").doesNotContain(dob);
    }
}
