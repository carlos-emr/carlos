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
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.ObservationRecord;
import io.github.carlos_emr.carlos.integration.olis.parser.OlisNormalizedReport.TestRequestRecord;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.OlisHl7DisplayHandler;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Tests the copy that CARLOS writes of an OLIS report when it cannot store the message as it came: for an
 * answer with several reports, and for every report read over FHIR. The copy must say what OLIS sent, no
 * more and no less.
 *
 * @since 2026-12-25
 */
@Tag("unit")
@Tag("olis")
@DisplayName("Stored copy of a rebuilt OLIS report")
class OlisFhirToHl7ConverterUnitTest {

    private static final String SECOND_REPORT = String.join("\r",
            "ORC|RE||FAKE-FILL-2|FAKE-PGN-2||||||||FAKE-55555^FAKE-DOCTOR^FAKE",
            "OBR|1||FAKE-FILL-2|TR10101-1^FAKE Panel^HL79901|||20261219090000-0500|||||||||||||||||HM|F",
            "OBX|1|NM|718-7^FAKE Hemoglobin^HL79902||142|g/L|120-160||||F");

    @Test
    void shouldKeepSensitivitiesUnderTheirOrganism_whenAnUnnumberedResultComesFirst() throws Exception {
        TestRequestRecord culture = copyOfFirstReport(String.join("\r",
                "ORC|RE||FAKE-FILL-1|FAKE-PGN-1||||||||FAKE-55555^FAKE-DOCTOR^FAKE",
                "OBR|1||FAKE-FILL-1|TR10401-9^FAKE Culture^HL79901|||20261219090000-0500|||||||||||||||||MB|F",
                "OBX|1|ST|664-3^FAKE Gram stain^HL79902||FAKE-GRAM||||||F",
                "OBX|2|ST|630-4^FAKE Organism^HL79902|1|FAKE-ORGANISM-A||||||F",
                "OBX|3|ST|18906-8^FAKE Ciprofloxacin^HL79902|1.1|R||||||F",
                "OBX|4|ST|630-4^FAKE Organism^HL79902|2|FAKE-ORGANISM-B||||||F",
                "OBX|5|ST|18906-8^FAKE Ciprofloxacin^HL79902|2.1|S||||||F")).getNormalizedReport()
                .testRequests().getFirst();

        assertThat(culture.observations()).extracting(ObservationRecord::subId, ObservationRecord::value,
                        result -> result.childObservations().stream().map(ObservationRecord::value).toList())
                .containsExactly(
                        tuple("", "FAKE-GRAM", List.of()),
                        tuple("1", "FAKE-ORGANISM-A", List.of("R")),
                        tuple("2", "FAKE-ORGANISM-B", List.of("S")));
    }

    @Test
    void shouldStateNoTime_whenNoSpecimenHasBeenTaken() throws Exception {
        OlisHl7DisplayHandler page = copyOfFirstReport(String.join("\r",
                "ORC|RE||FAKE-FILL-1|FAKE-PGN-1||||||||FAKE-55555^FAKE-DOCTOR^FAKE",
                "OBR|1||FAKE-FILL-1|TR10101-1^FAKE Panel^HL79901|||||||||||||||||||||O"));

        assertThat(page.getSpecimenCollectedDate(0)).isEmpty();
        assertThat(page.getServiceDate()).isEmpty();
        assertThat(page.getRequestDate(0)).isEmpty();
        assertThat(page.getTimeStamp(0, 0)).isEmpty();
        assertThat(page.getNormalizedReport().testRequests().getFirst().resultStatus()).isEqualTo("O");
    }

    @Test
    void shouldStateNoTimeOrStatusOfAResult_whenOlisSentNone() throws Exception {
        OlisHl7DisplayHandler page = copyOfFirstReport(String.join("\r",
                "ORC|RE||FAKE-FILL-1|FAKE-PGN-1||||||||FAKE-55555^FAKE-DOCTOR^FAKE",
                "OBR|1||FAKE-FILL-1|TR10101-1^FAKE Panel^HL79901|||||||||||||||||||||P",
                "OBX|1|NM|718-7^FAKE Hemoglobin^HL79902||142|g/L|120-160"));

        assertThat(page.getOBXResult(0, 0)).isEqualTo("142");
        assertThat(page.getTimeStamp(0, 0)).isEmpty();
        assertThat(page.getOBXResultStatus(0, 0)).isEmpty();
    }

    @Test
    void shouldStateNoTimeOrStatus_whenAFhirReportHasNeither() throws Exception {
        OlisHl7DisplayHandler page = copyOfFhirReport("", "", "");

        assertThat(page.getMsgDate()).startsWith("2026-12-20");
        assertThat(page.getSpecimenCollectedDate(0)).isEmpty();
        assertThat(page.getServiceDate()).isEmpty();
        assertThat(page.getTimeStamp(0, 0)).isEmpty();
        assertThat(page.getOBXResultStatus(0, 0)).isEmpty();
    }

    /** {@code Observation.issued} is the release by the laboratory (ZBX-1); the published COVID example has nothing else. */
    @Test
    void shouldShowTheCollectionTime_whenTheResultStatesOnlyItsRelease() throws Exception {
        OlisHl7DisplayHandler page = copyOfFhirReport("\"status\": \"final\",",
                "\"issued\": \"2026-12-19T17:38:45\",", "\"collection\": {\"collectedDateTime\": \"2026-12-18T07:00:13\"},");

        assertThat(page.getTimeStamp(0, 0)).isEqualTo("2026-12-18 07:00:13");
        assertThat(page.getServiceDate()).isEqualTo("2026-12-18 07:00:13");
    }

    /** {@code Observation.effective} is the time that OBR-7 carries over HL7. */
    @Test
    void shouldTakeTheServiceDateFromTheResults_whenNoSpecimenStatesIt() throws Exception {
        OlisHl7DisplayHandler page = copyOfFhirReport("\"status\": \"final\",",
                "\"effectiveDateTime\": \"2026-12-18T07:00:13\",", "");

        assertThat(page.getSpecimenCollectedDate(0)).isEmpty();
        assertThat(page.getServiceDate()).isEqualTo("2026-12-18 07:00:13");
    }

    /** What the chart reads from the stored copy of a FHIR report with one result. */
    private static OlisHl7DisplayHandler copyOfFhirReport(String status, String resultTime, String collection)
            throws Exception {
        OlisNormalizedReport report = new OlisFhirBundleParser().parseJson("""
                {"resourceType": "Bundle", "type": "searchset", "entry": [{"resource": {
                  "resourceType": "DiagnosticReport", "id": "fake-report", "status": "final",
                  "issued": "2026-12-20T22:00:00Z", "identifier": [{"value": "FAKE-REPORT-1"}],
                  "contained": [
                    {"resourceType": "Specimen", %s "id": "specimen"},
                    {"resourceType": "Observation", %s %s "id": "result",
                     "code": {"coding": [{"code": "718-7", "display": "FAKE Hemoglobin"}]}, "valueString": "142"}],
                  "specimen": [{"reference": "#specimen"}], "result": [{"reference": "#result"}]}}]}
                """.formatted(collection, status, resultTime)).reports().getFirst();
        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        return page;
    }

    /** What the chart reads from the copy of the first of two reports in one answer, which CARLOS has to rebuild. */
    private static OlisHl7DisplayHandler copyOfFirstReport(String firstReport) throws Exception {
        OlisNormalizedReport report = new OlisHl7v251ResponseParser().parse(String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|20261222113000-0500||ERP^R09|FAKE-1|P|2.3.1",
                "PID|1||9999999991^^^^JHN^^^^^^HN||FAKE-PATIENT^FAKE-A||19850101|F",
                firstReport,
                SECOND_REPORT)).reports().getFirst();
        assertThat(report.rawHl7Message()).as("a report that has to be rebuilt").isEmpty();
        OlisHl7DisplayHandler page = new OlisHl7DisplayHandler();
        page.init(new OlisFhirToHl7Converter().toHl7v251OruR01(report));
        return page;
    }
}
