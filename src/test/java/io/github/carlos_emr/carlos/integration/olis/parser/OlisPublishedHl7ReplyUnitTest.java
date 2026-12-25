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

import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.PatientSnapshot;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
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
    void shouldNotGiveTheVersionCodeOfOneNumber_toAnother() {
        // OSCAR 19 and CARLOS copies have the version behind the type, or behind the number itself.
        assertThat(patientOf("9999999941^^^ON^JHN^AB").hinVersion()).isEqualTo("AB");
        assertThat(patientOf("9999999941AB^^^ON^JHN").hinVersion()).isEqualTo("AB");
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
