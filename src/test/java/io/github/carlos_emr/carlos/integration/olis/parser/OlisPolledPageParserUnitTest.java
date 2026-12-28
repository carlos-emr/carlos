/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (c) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.olis.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.olis.parser.OlisPolledPageParser.PolledPage;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisPolledPageParser.UnreadableOrder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Which reports of a polling answer survive a value that cannot be read. */
@Tag("unit")
@Tag("olis")
@DisplayName("OLIS polled page parser")
class OlisPolledPageParserUnitTest {

    private static final String HEADER = "MSH|^~\\&|^OLIS^X500||CARLOS|FAKE-CLINIC|20261120100000-0500||"
            + "ERP^Z99^ERP_R09|FAKE-MSG|P|2.3.1\rMSA|AA|FAKE-MSG\rERR|^^^320&FAKE warning&HL70357\rQAK|FAKE-Q|OK\r";
    private static final String GOOD = "ST";
    /** A value without a value type, which HL7 does not allow. */
    private static final String BAD = "";

    private final OlisPolledPageParser parser = new OlisPolledPageParser(new OlisHl7v251ResponseParser());

    @Test
    void shouldLeaveOutTheWholeOrder_whenOneOfItsResultsCannotBeRead() {
        PolledPage page = parser.parse(HEADER
                + patient("FAKE-ONE") + request("A", GOOD) + request("B", GOOD) + request("", BAD) + request("A", GOOD)
                + patient("FAKE-TWO") + request("C", BAD)
                + patient("FAKE-THREE") + request("D", GOOD)
                + "DSC|FAKE-NEXT\r");

        assertThat(page.unreadable()).extracting(UnreadableOrder::orderNumber).containsExactly("B", "C");
        assertThat(page.unreadable()).extracting(UnreadableOrder::lastUpdatedTimestamp)
                .allMatch(time -> time.startsWith("2026-11-20 ") && time.endsWith(":00:00"));
        assertThat(page.readable().reports()).extracting(OlisNormalizedReport::placerGroupNumber)
                .containsExactly("A", "D");
        assertThat(page.readable().reports()).extracting(report -> report.patient().lastName())
                .containsExactly("FAKE-ONE", "FAKE-THREE");
        assertThat(page.readable().reports().getFirst().testRequests()).hasSize(2);
        assertThat(page.readable().acknowledgementCode()).isEqualTo("AA");
        assertThat(page.readable().queryResponseStatus()).isEqualTo("OK");
        assertThat(page.readable().continuationPointer()).isEqualTo("FAKE-NEXT");
        assertThat(page.readable().consentWarnings()).hasSize(1);
    }

    @Test
    void shouldNotCallAPatientBlocked_whenTheMarkMayBelongToTheOneLeftOut() {
        String message = HEADER.replace("320", "920") + patient("FAKE-ONE") + request("A", BAD)
                + patient("FAKE-TWO") + request("B", GOOD);

        assertThat(parser.parse(message).readable().reports()).singleElement()
                .satisfies(report -> assertThat(report.consentWarnings()).isEmpty());
    }

    @Test
    void shouldKeepOtherPatientsOrders_whenACardHasConflictingIssuers() {
        String conflict = patient("FAKE-ONE").replace("9999999903^^^^JHN", "9999999903^^^BC^JHN~9999999903^^^^JHN");
        PolledPage page = parser.parse(HEADER + conflict + request("A", GOOD) + patient("FAKE-TWO") + request("B", GOOD));

        assertThat(page.unreadable()).extracting(UnreadableOrder::orderNumber).containsExactly("A");
        assertThat(page.readable().reports()).extracting(OlisNormalizedReport::placerGroupNumber).containsExactly("B");
    }

    @Test
    void shouldReadTheAnswerAsItIs_whenEveryReportIsReadable() {
        String message = HEADER + patient("FAKE-ONE") + request("A", GOOD);

        PolledPage page = parser.parse(message);

        assertThat(page.unreadable()).isEmpty();
        assertThat(page.readable().reports()).singleElement()
                .satisfies(report -> assertThat(report.rawHl7Message()).isEqualTo(message));
    }

    @Test
    void shouldStillReadTheAcknowledgement_whenNoReportCanBeRead() {
        PolledPage page = parser.parse(("\r" + HEADER + request("", BAD)).replace("\r", "\r\n"));

        assertThat(page.unreadable()).extracting(UnreadableOrder::orderNumber).containsExactly("FAKE-REQUEST");
        assertThat(page.readable().reports()).isEmpty();
        assertThat(page.readable().queryResponseStatus()).isEqualTo("OK");
    }

    @Test
    void shouldRefuseTheAnswer_whenItsHeaderCannotBeRead() {
        assertThatThrownBy(() -> parser.parse(HEADER.replace("^~\\&", "^") + patient("FAKE-ONE") + request("A", GOOD)))
                .isInstanceOfSatisfying(OlisParseException.class,
                        refused -> assertThat(refused.getErrorCode()).isEqualTo("OLIS_HL7_SYNTAX_ERROR"));
        assertThatThrownBy(() -> parser.parse(" ")).isInstanceOf(OlisParseException.class);
    }

    private static String patient(String name) {
        return "PID|1||9999999903^^^^JHN^^^^ON&Ontario&HL70347||" + name + "^FAKE||19800102|F\rPV1|1|Z\r";
    }

    private static String request(String placerGroup, String valueType) {
        return "ORC||||" + placerGroup + "\rOBR|1|FAKE-REQUEST||TR10481-0^FAKE Test^HL79901|||20261120090000-0500"
                + "|||||||||||||||20261120090000-0500|||F\rOBX|1|" + valueType
                + "|718-7^FAKE Result^HL79902|1|FAKE value||||||F\rNTE|1||FAKE note\r";
    }
}
