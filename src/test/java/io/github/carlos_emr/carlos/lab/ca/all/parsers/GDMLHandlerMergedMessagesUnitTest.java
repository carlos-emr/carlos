/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.lab.ca.all.parsers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao.GdmlDelivery;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * A Dynacare (GDML) report often arrives in more than one message under one accession number, and
 * the handler shows every stored message of the accession as one report. Result comments, long
 * test names and the priority were read from the last message alone, by the merged report's
 * request index: a comment appeared under another request's result, or not at all (issue #6925,
 * BUG-D09-01).
 */
@Tag("unit")
@Tag("fast")
@Tag("lab")
@DisplayName("GDMLHandler on a report delivered in two messages")
class GDMLHandlerMergedMessagesUnitTest extends CarlosUnitTestBase {

    private static final String ACCESSION = "ACC6925";

    /** First delivery: the haematology request, marked stat, its result carrying a comment. */
    private static final String FIRST = message("MSG1",
            "OBR|1|PL6925|" + ACCESSION + "|CBC^Complete Blood Count^L^HAEM|S|20261001100000|20261001100000"
                    + "|||||||20261001100000||99999^FAKE-ORDERING^DOC||||||20261001100000||HAEM|F",
            "OBX|1|NM|HGB^Hemoglobin^Hemoglobin whole blood||140|g/L|120-160|N|||F|||20261001100000",
            "NTE|1||Sample slightly hemolyzed");

    /** Second delivery: the chemistry request, routine; only its first result carries a comment. */
    private static final String SECOND = message("MSG2",
            "OBR|1|PL6925|" + ACCESSION + "|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000"
                    + "|||||||20261001100000||99999^FAKE-ORDERING^DOC||||||20261001110000||CHEM|F",
            "OBX|1|NM|GLU^Glucose^Glucose fasting||5.2|mmol/L|3.3-7.7|N|||F|||20261001110000",
            "NTE|1||Fasting sample",
            "OBX|2|NM|K^Potassium^Potassium serum||4.1|mmol/L|3.5-5.0|N|||F|||20261001110000");

    /** A delivery whose only result carries a note segment with no text. */
    private static final String BLANK_NOTE = message("MSG3",
            "OBR|1|PL6925|" + ACCESSION + "|CHEM^Chemistry^L^CHEM|R|20261001100000|20261001100000"
                    + "|||||||20261001100000||99999^FAKE-ORDERING^DOC||||||20261001110000||CHEM|F",
            "OBX|1|NM|NA^Sodium^Sodium serum||140|mmol/L|135-145|N|||F|||20261001110000",
            "NTE|1||");

    private Hl7TextInfoDao labLookup;
    private GDMLHandler handler;

    private static String message(String controlId, String... orderSegments) {
        return String.join("\r",
                "MSH|^~\\&|GDML|CARLOSTEST|HTTPCLIENT|carlos|20261001101500||ORU^R01|" + controlId + "|P|2.3|||ER|AL",
                "PID||9999999999|" + ACCESSION + "||FAKE^PATIENT||19800102|F",
                String.join("\r", orderSegments)) + "\r";
    }

    private static GdmlDelivery stored(String message) {
        return new GdmlDelivery(Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.UTF_8)), "2026-10-01 10:00:00");
    }

    @BeforeEach
    void openTheSecondDelivery() throws Exception {
        labLookup = createAndRegisterMock(Hl7TextInfoDao.class);
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null)).thenReturn(List.of(stored(FIRST), stored(SECOND)));

        handler = new GDMLHandler();
        handler.init(SECOND);
    }

    @Test
    void shouldShowBothRequests_whenTheAccessionHasTwoStoredMessages() {
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getOBXCount(0)).isEqualTo(1);
        assertThat(handler.getOBXCount(1)).isEqualTo(2);
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Hemoglobin");
        assertThat(handler.getOBXName(1, 0)).isEqualTo("Glucose");
    }

    @Test
    void shouldUseMessageTimeOnlyForHistory_whenTheIncomingOrderHasNoObservationDate() throws Exception {
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null)).thenReturn(List.of(stored(FIRST)));
        String incoming = SECOND.replace("|R|20261001100000|20261001100000|", "|R|20261001100000||");

        handler.init(incoming);

        assertThat(handler.getServiceDate()).isEmpty();
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Hemoglobin");
        assertThat(handler.getTimeStamp(1, 0)).isEqualTo("2026-10-01 11:00:00");

        handler.init(incoming.replace("20261001101500", "20270301101500"));
        assertThat(handler.getOBRCount()).isOne();
        handler.init(incoming.replace("20261001101500", ""));
        assertThat(handler.getOBRCount()).isOne();
    }

    @Test
    void shouldKeepEachCommentUnderItsOwnResult_whenTheReportSpansTwoMessages() {
        assertThat(handler.getOBXCommentCount(0, 0)).isEqualTo(1);
        assertThat(handler.getOBXComment(0, 0, 0)).isEqualTo("Sample slightly hemolyzed");

        assertThat(handler.getOBXCommentCount(1, 0)).isEqualTo(1);
        assertThat(handler.getOBXComment(1, 0, 0)).isEqualTo("Fasting sample");

        assertThat(handler.getOBXCommentCount(1, 1)).isZero();
        assertThat(handler.getOBXComment(1, 1, 0)).isEmpty();
    }

    /** The long name is the third component of OBX-3. */
    @Test
    void shouldReadEachLongNameFromItsOwnResult_whenTheReportSpansTwoMessages() {
        assertThat(handler.getOBXNameLong(0, 0)).isEqualTo("Hemoglobin whole blood");
        assertThat(handler.getOBXNameLong(1, 0)).isEqualTo("Glucose fasting");
        assertThat(handler.getOBXNameLong(1, 1)).isEqualTo("Potassium serum");
    }

    @Test
    void shouldReportStatPriority_whenOnlyTheEarlierMessageIsStat() {
        assertThat(handler.getMsgPriority()).isEqualTo("S");
    }

    @Test
    void shouldReportRoutinePriority_whenNoStoredMessageIsStat() throws Exception {
        GDMLHandler routine = opened(SECOND);

        assertThat(routine.getMsgPriority()).isEqualTo("R");
    }

    @Test
    void shouldCountNoComments_whenTheOnlyNoteOfAResultIsBlank() throws Exception {
        GDMLHandler blankNote = opened(BLANK_NOTE);

        assertThat(blankNote.getOBXCommentCount(0, 0)).isZero();
    }

    @Test
    void shouldReadTheTextOfEveryPatientNote_whenNotesFollowThePatientSegment() throws Exception {
        String notes = "NTE|1|L|FAKE remark: fasting unknown.\rNTE|2|P|FAKE remark: sample haemolysed~kept cold\\.br\\overnight\r"
                + "NTE|3|L|\rNTE|4||FAKE remark without a source\r";
        GDMLHandler noted = opened(FIRST.replace("\rOBR|", "\r" + notes + "OBR|"));

        assertThat(noted.getNteForPID()).isEqualTo("1-FAKE remark: fasting unknown.<br />"
                + "2-FAKE remark: sample haemolysed\nkept cold<br />overnight<br />3-FAKE remark without a source");
        assertThat(noted.getOBXComment(0, 0, 0)).isEqualTo("Sample slightly hemolyzed");
        assertThat(opened(FIRST).getNteForPID()).isEmpty();
        assertThat(opened(FIRST.replace("\rOBR|", "\rNTE|1|L|\rOBR|")).getNteForPID()).isEmpty();
    }

    @Test
    void shouldIncludeTheIncomingCorrectionBeforeStorage_andFileOnlyItsReplacementObservation() throws Exception {
        String correction = FIRST.replace("MSG1", "MSG4").replace("|140|g/L|120-160|N|||F", "|80|g/L|120-160|LL|||C")
                + "OBX|2|NM|WBC^White cells^L||13|10e9/L|4-11|H|||F|||20261001100000\r";
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null)).thenReturn(List.of(stored(FIRST)));

        handler.init(correction);
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("140");
        assertThat(handler.isCurrentMeasurement(0, 0)).isFalse();
        assertThat(handler.getOBXResult(1, 0)).isEqualTo("80");
        assertThat(handler.getOBXAbnormalFlag(1, 0)).isEqualTo("LL");
        assertThat(handler.isCurrentMeasurement(1, 0)).isTrue();
        assertThat(handler.getOBXName(1, 1)).isEqualTo("White cells");
        assertThat(handler.isCurrentMeasurement(1, 1)).isTrue();

        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null))
                .thenReturn(List.of(stored(FIRST), stored(correction)));
        handler.init(correction);
        assertThat(handler.getOBRCount()).isEqualTo(2);
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", 1)).thenReturn(List.of(stored(FIRST)));
        handler.init(FIRST, 1);
        assertThat(handler.getOBRCount()).isOne();
        assertThat(handler.isCurrentMeasurement(0, 0)).isTrue();
    }

    @Test
    void shouldKeepCodingSystemsDistinct_whenTheTestNameIsMissing() throws Exception {
        String first = FIRST.replace("HGB^Hemoglobin^Hemoglobin whole blood", "HGB^^L");
        String next = first.replace("MSG1", "MSG4").replace("HGB^^L", "HGB^^LN").replace("|140|", "|135|");
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null)).thenReturn(List.of(stored(first)));
        handler.init(next);
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("140");
        assertThat(handler.getOBXResult(1, 0)).isEqualTo("135");
        assertThat(handler.isCurrentMeasurement(0, 0)).isTrue();
        assertThat(handler.isCurrentMeasurement(1, 0)).isTrue();
    }

    @ParameterizedTest
    @CsvSource({"N~AA,A", "C~N,A", "N~LL,L", "N~N,N", "N~H~L,A", "LL~HH,A"})
    void shouldReadEveryFlag_whenTheSourceRepeatsObx8(String flags, String interpretation) throws Exception {
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null)).thenReturn(List.of());
        for (MessageHandler parser : List.of(handler, new CMLHandler(), new CLSHandler(), new PATHL7Handler())) {
            parser.init(FIRST.replace("|N|||F", "|" + flags + "|||F"));
            String source = parser.getOBXAbnormalFlag(0, 0);
            assertThat(source).as(parser.getClass().getSimpleName()).isEqualTo(flags);
            assertThat(MessageHandler.measurementFlag(parser, 0, 0, source)).isEqualTo(interpretation);
            assertThat(MessageHandler.hasCurrentAbnormalResult(parser)).isEqualTo(!"N".equals(interpretation));
        }
    }

    @Test
    void shouldClearTheInboxFlag_whenACorrectionReplacesTheOnlyAbnormalObservation() throws Exception {
        String abnormal = FIRST.replace("|140|g/L|120-160|N", "|80|g/L|120-160|LL");
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null)).thenReturn(List.of(stored(abnormal)));
        handler.init(abnormal);
        assertThat(MessageHandler.hasCurrentAbnormalResult(handler)).isTrue();
        handler.init(FIRST.replace("|N|||F", "|N|||C")
                .replace("|||20261001100000\r", "|||20261001100000.000\r"));
        assertThat(handler.isOBXAbnormal(0, 0)).isTrue(); // Original still appears in report history.
        assertThat(MessageHandler.hasCurrentAbnormalResult(handler)).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "FAKE^İpek, FAKE^ipek",
            "FaKe^Patient, FAKE^Patient",
            "'', ''",
            "^^^^^^L, ^^^^^^L",
            "'\"\"', '\"\"'"
    })
    void shouldKeepOnlyTheIncomingCorrection_whenTheUnroutedPatientNameIsDifferentOrMissing(
            String earlierName, String incomingName) throws Exception {
        String earlier = FIRST.replace("FAKE^PATIENT", earlierName);
        String correction = FIRST.replace("FAKE^PATIENT", incomingName).replace("MSG1", "CORRECTION")
                .replace("|140|g/L|120-160|N|||F", "|80|g/L|120-160|LL|||C");
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null))
                .thenReturn(List.of(stored(earlier)));

        handler.init(correction);

        assertThat(handler.getOBRCount()).isOne();
        assertThat(handler.getOBXResult(0, 0)).isEqualTo("80");
        assertThat(handler.isCurrentMeasurement(0, 0)).isTrue();
    }

    @Test
    void shouldUseMatchingUnicodeNamesBeforeRouting_andAcceptACorrectedNameAfterChartConfirmation() throws Exception {
        String earlier = FIRST.replace("FAKE^PATIENT", "FAKE^İpek");
        String matching = SECOND.replace("FAKE^PATIENT", "FAKE^İpek");
        String renamed = matching.replace("FAKE^İpek", "NEWNAME^İpek");
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null))
                .thenReturn(List.of(stored(earlier)));
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", 2))
                .thenReturn(List.of(stored(earlier), stored(renamed)));

        handler.init(matching);
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Hemoglobin");
        handler.init(renamed, 2);
        assertThat(handler.getOBRCount()).isEqualTo(2);
        assertThat(handler.getOBXName(0, 0)).isEqualTo("Hemoglobin");
        assertThat(handler.getOBXName(1, 0)).isEqualTo("Glucose");
    }

    /** A handler on an accession whose only stored message is the one given. */
    private GDMLHandler opened(String onlyMessage) throws Exception {
        when(labLookup.findGdmlHistory(ACCESSION, "CARLOSTEST", "9999999999", null)).thenReturn(List.of(stored(onlyMessage)));
        GDMLHandler single = new GDMLHandler();
        single.init(onlyMessage);
        return single;
    }
}
