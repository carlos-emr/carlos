/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.parser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.carlos_emr.carlos.integration.olis.parser.OlisHl7v251ResponseParser.OlisHl7ParseResult;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ConsentWarning;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ReportStatus;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Reads replies that have the segments and field positions of the OLIS interface specification,
 * the form in which a clinic that comes from OSCAR 19 has its earlier OLIS reports stored. All
 * patients, numbers and laboratories are FAKE.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("lab")
@Tag("olis")
@DisplayName("OLIS HL7 replies in the published layout")
class OlisPublishedHl7ReplyUnitTest {

    private static final String ONTARIO_NUMBER = "9999999941^^^^JHN^^^^ON&Ontario&HL70347^^PQ";

    private final OlisHl7v251ResponseParser parser = new OlisHl7v251ResponseParser();

    @Test
    void shouldReadTheVersionCode_fromThePublishedPosition() {
        String reply = reply(patient(ONTARIO_NUMBER), result("F"));

        PatientSnapshot patient = parser.parseSingleReport(reply).patient();
        MessageHandler page = Factory.getHandler("OLIS_HL7", reply);

        assertThat(patient.hin()).isEqualTo("9999999941");
        assertThat(patient.hinVersion()).isEqualTo("PQ");
        assertThat(page.getHealthNum()).isEqualTo("9999999941");
        assertThat(page.getHealthNumVersion()).isEqualTo("PQ");
    }

    @Test
    void shouldKeepOntarioIssuerAndVersion_whenOnlyOneIdentifierHasASingleLetterSuffix() {
        String versioned = "9999-999-941 a^^^ON^JHN";
        String bare = "9999999941^^^^JHN";
        for (String ids : List.of(versioned + "~" + bare, bare + "~" + versioned)) {
            var card = patientOf(ids);
            assertThat(card.hin()).isEqualTo("9999999941");
            assertThat(card.hinVersion()).isEqualTo("A");
            assertThat(card.hinProvince()).isEqualTo("ON");
        }
    }

    @Test
    void shouldAcceptCompatibleRepeats_whenTheIssuerHasAnAliasOrTheVersionIsRepeated() {
        var nl = patientOf("999999994112^^^NF^JHN~999999994112^^^NL^JHN");
        assertThat(nl.hin()).isEqualTo("999999994112");
        assertThat(nl.hinProvince()).isEqualTo("NL");
        assertThat(nl.hinVersion()).isEmpty();
        assertThat(patientOf("999999994112^^^OT^JHN~999999994112^^^NF^JHN").hinProvince()).isEqualTo("NL");

        var on = patientOf("9999999941AB^^^ON^JHN^AB~---^^^BC^JHN");
        assertThat(on.hin()).isEqualTo("9999999941");
        assertThat(on.hinProvince()).isEqualTo("ON");
        assertThat(on.hinVersion()).isEqualTo("AB");
    }

    @Test
    void shouldNeverAttachOneProvincesVersionToAnotherProvincesCard() {
        String on = "9999999941AB^^^ON^JHN";
        String bc = "9999999941^^^BC^JHN";
        for (String ids : List.of(on + "~" + bc, bc + "~" + on)) {
            assertThatThrownBy(() -> patientOf(ids))
                    .isInstanceOfSatisfying(OlisParseException.class,
                            error -> assertThat(error.getErrorCode()).isEqualTo("OLIS_CARD_ISSUER_CONFLICT"));
            var selected = patientOf(ids + "~9999999942^^^ON^JHN");
            assertThat(selected.hin()).isEqualTo("9999999942");
            assertThat(selected.hinVersion()).isEmpty();
        }
        assertThat(patientOf(on + "~9999999941^^^CA-ON^JHN").hinVersion()).isEqualTo("AB");
    }

    @Test
    void shouldNotGiveTheVersionCodeOfOneNumber_toAnother() {
        // OSCAR 19 and CARLOS copies have the version behind the type, or behind the number itself.
        assertThat(patientOf("9999999941^^^ON^JHN^AB").hinVersion()).isEqualTo("AB");
        assertThat(patientOf("9999999941AB^^^ON^JHN").hinVersion()).isEqualTo("AB");
        assertThat(patientOf("9999999941AB^^^ON^JHN~9999999942^^^BC^JHN~9999999941^^^^JHN").hinVersion())
                .isEqualTo("AB");
        assertThat(patientOf("9999999941AB^^^ON^JHN~9999999942^^^^JHN").hinProvince()).isEmpty();
        assertThat(patientOf("9999999941AB^^^ON^JHN~9999999942^^^^JHN").hinVersion()).isEmpty();
        assertThat(patientOf("9999999941^^^^JHN^^^^ON&Ontario&HL70347").hinVersion()).isEmpty();
        assertThat(patientOf("654789^^^FAKE-SITE^MR^^^^^^ZZ~9999999941^^^^JHN^^^^ON&Ontario&HL70347").hinVersion())
                .isEmpty();
    }

    /** Both forms of the specification: a record number alone, and one in front of the health number. */
    @ParameterizedTest
    @ValueSource(strings = {"1234567890", "1234567890123"})
    void shouldKeepAHospitalRecordNumber_whenItLooksLikeAHealthNumber(String number) {
        String recordNumber = number + "^^^&2.16.840.1.113883.3.59.1:4004&ISO^MR";

        PatientSnapshot alone = patientOf(recordNumber);
        PatientSnapshot inFront = patientOf(recordNumber + "~" + ONTARIO_NUMBER);
        MessageHandler page = Factory.getHandler("OLIS_HL7", reply(patient(recordNumber), result("F")));

        assertThat(alone.hin()).isEmpty();
        assertThat(alone.mrn()).isEqualTo(number);
        assertThat(inFront.hin()).isEqualTo("9999999941");
        assertThat(inFront.mrn()).isEqualTo(number);
        assertThat(page.getHealthNum()).isEmpty();
    }

    @Test
    void shouldTakeTenDigitsForAHealthNumber_onlyWithoutAType() {
        assertThat(patientOf("9999999942^^^&2.16.840.1.113883.3.59.1:4004&ISO^ANON").hin()).isEmpty();
        assertThat(patientOf("9999999942").hin()).isEqualTo("9999999942");
    }

    /** {@code expected} is empty where the reply does not say which province issued the number. */
    @ParameterizedTest
    @CsvSource({
        "9999999943^^^^JHN^^^^BC&British Columbia&HL70347, BC",
        "9999999943^^^^JHN^^^^ON&Ontario&HL70347^^PQ, ON",
        "9999999943^^^^JHN^^^^CA-ON&Ontario&ISO3166_2, ON",
        "999999994312^^^NF^JHN, NL",
        "9999999943^^^QC^JHN, QC",
        "9999999943^^^FAKE-SITE^JHN, ''",
        "999999994312^^^^JHN^^^^NL&Newfoundland and Labrador&HL70347, NL"
    })
    void shouldKeepTheProvinceOfAHealthNumber_inTheStoredCopy(String identifier, String expected) {
        OlisNormalizedReport report = parser.parseSingleReport(reply(patient(identifier), result("F")));

        String copy = new OlisFhirToHl7Converter().toHl7v251OruR01(report);
        PatientSnapshot stored = parser.parseSingleReport(copy).patient();

        String number = identifier.substring(0, identifier.indexOf('^'));
        assertThat(copy).contains("PID|1||" + number + "^^^" + expected + "^JHN");
        assertThat(stored.hin()).isEqualTo(number);
        assertThat(stored.hinProvince()).isEqualTo(report.patient().hinProvince()).isEqualTo(expected);
        assertThat(stored.hinVersion()).isEqualTo(report.patient().hinVersion());
    }

    @Test
    void shouldReadTheCodeOfEveryError_fromThePublishedPosition() {
        String rejected = "ERR|ORC^1^1^103&The identifier or code 'FAKE' is not a valid value&HL70357~" + consent("320");
        String fallback = "ERR|||920^FAKE text^HL70357|W";

        assertThat(parser.parse(reply(rejected)).errorCodes()).containsExactly("103", "320");
        assertThat(parser.parse(reply(rejected)).consentWarnings()).extracting(ConsentWarning::code)
                .containsExactly("320");
        assertThat(parser.parse(reply("ERR|" + consent("920"))).consentWarnings()).extracting(ConsentWarning::code)
                .containsExactly("920");
        assertThat(parser.parse(reply(fallback)).consentWarnings()).extracting(ConsentWarning::code)
                .containsExactly("920");
    }

    /** The specification's own case: OLIS leaves out what is blocked and returns the rest beside the warning. */
    @ParameterizedTest
    @ValueSource(strings = {"320", "920"})
    void shouldShowReturnedResultsAndTheNotice_whenOlisLeftOutOthers(String code) {
        String reply = reply("ERR|" + consent(code), patient(ONTARIO_NUMBER), result("F"));

        OlisHl7DisplayHandler page = (OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7", reply);

        assertThat(page.getNteForPID()).contains("[OLIS " + code + "]");
        assertThat(page.getOBXResult(0, 0)).isEqualTo("141");
        assertThat(page.isTestResultBlocked(0, 0)).isFalse();
        assertThat(page.getNormalizedReport().containsBlockedData()).isFalse();
    }

    @Test
    void shouldNotTellOnePatientAboutTheBlock_ofAnother() {
        String reply = reply(
                "ERR|" + consent("920"),
                patient(ONTARIO_NUMBER) + "\rZPD|||Y|", result("F"),
                patient("9999999945^^^^JHN^^^^ON&Ontario&HL70347"), result("F"));

        OlisHl7ParseResult answer = parser.parse(reply);

        assertThat(answer.consentWarnings()).extracting(ConsentWarning::code).containsExactly("920");
        assertThat(answer.reports()).extracting(report -> report.consentWarnings().size()).containsExactly(1, 0);
        assertThat(answer.reports()).extracting(OlisNormalizedReport::containsBlockedData).containsExactly(false, false);
    }

    /** {@code ZPD-2} is where a message in the earlier CARLOS layout marks a patient whose results are withheld. */
    @Test
    void shouldWithholdOnlyTheResultsOfTheMarkedPatient_inTheEarlierLayout() {
        String message = reply(patient(ONTARIO_NUMBER) + "\rZPD|1|Y|N", result("F"),
                        patient("9999999945^^^^JHN^^^^ON&Ontario&HL70347"), result("F"))
                .replace("|ERP^Z99^ERP_R09|", "|RSP^K11^RSP_K11|").replace("|P|2.3.1|", "|P|2.5.1|");

        OlisHl7ParseResult answer = parser.parse(message);

        assertThat(answer.reports()).extracting(report -> report.testRequests().getFirst().observations().getFirst().value())
                .containsExactly(OlisNormalizedReport.BLOCKED_RESULT_PLACEHOLDER, "141");
        assertThat(answer.reports()).extracting(OlisNormalizedReport::containsBlockedData).containsExactly(true, false);
        assertThat(answer.reports()).extracting(report -> report.consentWarnings().size()).containsExactly(1, 0);
    }

    /** A Central Time laboratory, a time of the next day in UTC, both sides of midnight, and a time without seconds. */
    @ParameterizedTest
    @CsvSource({
        "20260113233000-0600, 2026-01-14T05:30:00Z",
        "20260714031000+0000, 2026-07-14T03:10:00Z",
        "20260714231500-0400, 2026-07-15T03:15:00Z",
        "20260714231500.1234-0400, 2026-07-15T03:15:00Z",
        "202607142315-0400, 2026-07-15T03:15:00Z"
    })
    void shouldShowATimeWithAnOffset_inTheTimeZoneOfTheClinic(String sent, String instant) {
        String expected = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss")
                .withZone(ZoneId.systemDefault()).format(Instant.parse(instant));
        String reply = reply(patient(ONTARIO_NUMBER), result("F").replace("20261218080000-0500", sent));

        MessageHandler page = Factory.getHandler("OLIS_HL7", reply);

        assertThat(parser.parseSingleReport(reply).testRequests().getFirst().specimenCollectedAt()).isEqualTo(expected);
        assertThat(page.getServiceDate()).isEqualTo(expected);
    }

    /** The clock and the date of these stay as sent: they name no zone, no time of day, or no real time. */
    @ParameterizedTest
    @CsvSource({
        "20260714031000, 2026-07-14 03:10:00",
        "20260714, 2026-07-14",
        "20260714+0000, 2026-07-14",
        "20260714-1000, 2026-07-14",
        "20260230031000+0000, 2026-02-30 03:10:00"
    })
    void shouldKeepATime_withoutAnOffsetToConvert(String sent, String expected) {
        assertThat(OlisHl7v251ResponseParser.normalizeHl7Timestamp(sent)).isEqualTo(expected);
    }

    @Test
    void shouldShowPartialResults_asPartialAndNotAsCorrected() throws Exception {
        String reply = reply(patient(ONTARIO_NUMBER), result("A"));

        OlisNormalizedReport report = parser.parseSingleReport(reply);
        OlisHl7DisplayHandler page = (OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7", reply);

        assertThat(report.reportStatus()).isEqualTo(ReportStatus.PARTIAL);
        assertThat(report.testRequests().getFirst().resultStatus()).isEqualTo("A");
        assertThat(page.getOrderStatus()).isEqualTo("P");
        assertThat(printed(page)).contains("Status: PARTIAL").doesNotContain("CORRECTED");
        assertThat(ReportStatus.fromHl7Status("A")).isEqualTo(ReportStatus.PARTIAL);
    }

    /** {@code statuses} are those of the requests of one order: OBR-25, with a final result under each. */
    @ParameterizedTest
    @CsvSource({"A F, PARTIAL", "F A, PARTIAL", "A C, PARTIAL", "A X, PARTIAL", "C F, CORRECTED", "F F, FINAL"})
    void shouldNameThePartialRequest_whenOthersAreComplete(String statuses, ReportStatus expected) {
        String[] status = statuses.split(" ");

        OlisNormalizedReport report = parser.parseSingleReport(
                reply(patient(ONTARIO_NUMBER), result(status[0]), result(status[1])));

        assertThat(report.testRequests()).hasSize(2);
        assertThat(report.reportStatus()).isEqualTo(expected);
    }

    @Test
    void shouldNotSprayEnvelope320WarningOntoUnrelatedPatients_onMultiPatientResponse() {
        String reply = reply(
                "ERR|" + consent("320"),
                patient(ONTARIO_NUMBER), result("F"),
                patient("9999999945^^^^JHN^^^^ON&Ontario&HL70347"), result("F"));

        OlisHl7ParseResult answer = parser.parse(reply);

        assertThat(answer.consentWarnings()).extracting(ConsentWarning::code).containsExactly("320");
        assertThat(answer.reports()).hasSize(2)
                .allSatisfy(report -> assertThat(report.consentWarnings()).isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
        "F, F, I, I, PARTIAL",
        "F, F, O, O, PARTIAL",
        "C, C, I, I, PARTIAL",
        "C, C, O, O, PARTIAL",
        "X, X, I, I, PARTIAL",
        "X, X, O, O, PARTIAL",
        "P, P, I, I, PARTIAL",
        "I, I, I, I, REGISTERED",
        "O, O, O, O, REGISTERED",
        "X, X, X, X, CANCELLED"
    })
    void shouldReturnPartialStatus_whenPendingOrderedRequestsCoexistWithOtherStatuses(
            String obr1, String obx1, String obr2, String obx2, ReportStatus expected) {
        OlisNormalizedReport report = parser.parseSingleReport(
                reply(patient(ONTARIO_NUMBER),
                        requestWithStatus(obr1, obx1),
                        requestWithStatus(obr2, obx2)));

        assertThat(report.testRequests()).hasSize(2);
        assertThat(report.reportStatus()).isEqualTo(expected);
    }

    private static String requestWithStatus(String requestStatus, String observationStatus) {
        String base = String.join("\r",
                "ORC||||FAKE-ORDER-7^^2.16.840.1.113883.3.59.1:9001^ISO|||||20261218084100-0500",
                "OBR|1|FAKE-PLAC-7^^2.16.840.1.113883.3.59.1:9001^ISO|FAKE-FILL-7^^2.16.840.1.113883.3.59.1:9001^ISO"
                        + "|TR10481-0^Hemoglobin^HL79901|||20261218080000-0500|||||||||||||||20261218140000-0500|||"
                        + requestStatus,
                "ZBR|||FAKE Lab^^^^^&2.16.840.1.113883.3.59.1:9003&ISO|FAKE Lab^^^^^&2.16.840.1.113883.3.59.1:9003&ISO");
        if ("O".equals(observationStatus)) {
            return base;
        }
        return base + "\rOBX|1|NM|718-7^HEMOGLOBIN:MCNC:PT:BLD:QN^HL79902||141|g/L|120-160|N|||"
                + observationStatus + "\rZBX|20261218140000-0500";
    }

    @Test
    void shouldPrintAnAttachedDocument_atTheEndOfTheReport() throws Exception {
        ByteArrayOutputStream document = new ByteArrayOutputStream();
        try (PDDocument attached = new PDDocument()) {
            PDPage sheet = new PDPage();
            attached.addPage(sheet);
            try (PDPageContentStream text = new PDPageContentStream(attached, sheet)) {
                text.beginText();
                text.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                text.newLineAtOffset(72, 700);
                text.showText("FAKE FINDINGS INSIDE");
                text.endText();
            }
            attached.save(document);
        }
        String reply = reply(patient(ONTARIO_NUMBER), result("F").replace(
                "|NM|718-7^HEMOGLOBIN:MCNC:PT:BLD:QN^HL79902||141|g/L|120-160|N|",
                "|ED|60567-5^FAKE PATHOLOGY^HL79902||^TEXT^PDF^Base64^"
                        + Base64.getEncoder().encodeToString(document.toByteArray()) + "||||"));

        String printed = printed((OlisHl7DisplayHandler) Factory.getHandler("OLIS_HL7", reply));

        assertThat(printed).contains("PDF document (appended to the end of this report)", "FAKE FINDINGS INSIDE");
    }

    private static String printed(OlisHl7DisplayHandler page) throws IOException {
        try (PDDocument document = Loader.loadPDF(new OlisLabPdfComposer().composeFromHandler(page, Instant.now()))) {
            return new PDFTextStripper().getText(document).replaceAll("\\s+", " ");
        }
    }

    private static String consent(String code) {
        return "^^^" + code + "& Some or all of the requested laboratory information was not returned due to a patient "
                + "consent directive. If appropriate, the query may be resubmitted with an override.&HL70357~";
    }

    private PatientSnapshot patientOf(String identifiers) {
        return parser.parseSingleReport(reply(patient(identifiers), result("F"))).patient();
    }

    private static String patient(String identifiers) {
        return "PID|1||" + identifiers + "||FAKE-REPLY^FAKE-PATIENT^^^^^U||19700510|F\rPV1|1|Z";
    }

    private static String result(String requestStatus) {
        return String.join("\r",
                "ORC||||FAKE-ORDER-7^^2.16.840.1.113883.3.59.1:9001^ISO|||||20261218084100-0500",
                "OBR|1|FAKE-PLAC-7^^2.16.840.1.113883.3.59.1:9001^ISO|FAKE-FILL-7^^2.16.840.1.113883.3.59.1:9001^ISO"
                        + "|TR10481-0^Hemoglobin^HL79901|||20261218080000-0500|||||||||||||||20261218140000-0500|||"
                        + requestStatus,
                "ZBR|||FAKE Lab^^^^^&2.16.840.1.113883.3.59.1:9003&ISO|FAKE Lab^^^^^&2.16.840.1.113883.3.59.1:9003&ISO",
                "OBX|1|NM|718-7^HEMOGLOBIN:MCNC:PT:BLD:QN^HL79902||141|g/L|120-160|N|||F",
                "ZBX|20261218140000-0500");
    }

    private static String reply(String... segments) {
        return "MSH|^~\\&|^OLIS^X500|OLIS|^2.16.840.1.113883.3.59.1:9001^ISO|FAKE-CONF-ID|20261218141000-0500||"
                + "ERP^Z99^ERP_R09|FAKE-REPLY-7|P|2.3.1||||||8859/1\r"
                + "MSA|AA|FAKE-QRY-7\r"
                + "QAK|FAKE-QRY-7|OK|Z01^Retrieve Laboratory Information for Patient^HL70471\r"
                + String.join("\r", segments) + "\r";
    }
}
