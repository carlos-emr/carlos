/*
 * SPDX-License-Identifier: GPL-2.0-or-later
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

import io.github.carlos_emr.carlos.commn.dao.Hl7TextInfoDao;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessageInfo2;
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

    private static Hl7TextMessageInfo2 stored(int labNo, String message) {
        Hl7TextMessageInfo2 info = new Hl7TextMessageInfo2();
        info.setId(labNo);
        info.setLab_no_A(labNo);
        info.setLabDate_A("2026-10-01 10:00:00");
        info.setMessage(Base64.getEncoder().encodeToString(message.getBytes(StandardCharsets.US_ASCII)));
        return info;
    }

    @BeforeEach
    void openTheSecondDelivery() throws Exception {
        labLookup = createAndRegisterMock(Hl7TextInfoDao.class);
        when(labLookup.getMatchingLabsByAccessionNo(ACCESSION)).thenReturn(List.of(stored(1, FIRST), stored(2, SECOND)));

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

    /** A handler on an accession whose only stored message is the one given. */
    private GDMLHandler opened(String onlyMessage) throws Exception {
        when(labLookup.getMatchingLabsByAccessionNo(ACCESSION)).thenReturn(List.of(stored(3, onlyMessage)));
        GDMLHandler single = new GDMLHandler();
        single.init(onlyMessage);
        return single;
    }
}
