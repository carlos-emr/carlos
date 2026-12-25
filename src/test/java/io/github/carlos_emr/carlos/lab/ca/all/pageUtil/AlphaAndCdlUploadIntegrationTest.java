/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Uploads Alpha and CDL reports, and compares what the inbox stores and the lab page reads with what was sent.
 *
 * @since 2026-12-25
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
class AlphaAndCdlUploadIntegrationTest extends LabUploadPageTestBase {

    private String report(String version, String... segments) {
        return "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|" + fileName + "|P|" + version + "\r\n"
                + "PID|1||9999999999||FAKE^UPLOAD||19800102|F\r\n"
                + String.join("\r\n", segments) + "\r\n";
    }

    private Hl7TextInfo stored() {
        int lab = storedMessages().get(0).getId();
        return tx.execute(status -> em.createQuery("select i from Hl7TextInfo i where i.labNumber = :lab", Hl7TextInfo.class)
                .setParameter("lab", lab).getSingleResult());
    }

    static Stream<Arguments> everyVersion() {
        return Stream.of("ALPHA", "CDL").flatMap(type -> Stream.of("2.1", "2.2", "2.3", "2.3.1", "2.4", "2.5", "2.5.1",
                "2.6", "2.7", "2.7.1", "2.8", "2.8.1").map(version -> Arguments.of(type, version)));
    }

    @ParameterizedTest(name = "{0}, HL7 {1}")
    @MethodSource("everyVersion")
    void shouldFileEveryResult_inEveryHl7Version(String type, String version) throws Exception {
        String report = report(version, "OBR|1||FAKE1|CHEM^Synthetic panel^^CHEMISTRY||20260309080000|20260309080000",
                "OBX|1|NM|K^Potassium||7.1|mmol/L|^3.5-5.0|HH|||F",
                "OBX|2|NM|NA^Sodium||138|mmol/L|^135-145||||F",
                "OBX|3|NM|CRE^Creatinine||412|umol/L|^60-110|H|||F");

        assertThat(upload(type, report)).isEqualTo("COMPLETED");

        assertThat(stored().getResultStatus()).as("marked abnormal in the inbox").isEqualTo("A");
        assertThat(stored().getFinalResultCount()).isPositive();
        MessageHandler shown = Factory.getHandler(type, report);
        assertThat(shown.getOBRCount()).isEqualTo(1);
        assertThat(shown.getOBXCount(0)).isEqualTo(3);
        assertThat(shown.getOBXName(0, 0)).isEqualTo("Potassium");
        assertThat(shown.getOBXResult(0, 0)).isEqualTo("7.1");
        assertThat(shown.getOBXAbnormalFlag(0, 0)).isEqualTo("HH");
        assertThat(shown.getOBXResult(0, 2)).isEqualTo("412");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALPHA", "CDL"})
    void shouldRefuseTheFile_whenItHoldsNoOrder(String type) throws Exception {
        for (String version : new String[]{"2.2", "2.3", "2.5.1"}) {
            assertThat(upload(type, report(version, "PV1|1|O" + "|".repeat(42) + "20260309080000"))).as(version)
                    .isEqualTo("INVALID");
            assertNothingLeftBehind();
        }
    }

    @ParameterizedTest(name = "{0}, collected {1}")
    @CsvSource({"ALPHA,2026,2026-01-01 00:00:00", "CDL,2026,2026-01-01 00:00:00",
            "ALPHA,202602,2026-02-01 00:00:00", "CDL,202602,2026-02-01 00:00:00",
            "ALPHA,2026020914-0500,2026-02-09 14:00:00", "CDL,2026020914-0500,2026-02-09 14:00:00"})
    void shouldFileTheReportUnderItsOwnDate_whenThatIsShort(String type, String collected, String expected) throws Exception {
        assertThat(upload(type, report("2.3", "OBR|1||FAKE1|CHEM^Synthetic panel^^CHEMISTRY|||" + collected,
                "OBX|1|NM|K^Potassium||4.1|mmol/L|^3.5-5.0||||F"))).isEqualTo("COMPLETED");

        assertThat(stored().getObrDate()).isEqualTo(expected);
    }

    @Test
    void shouldLinkTheCorrectedReportToTheFirstOne_whenAnAdmissionTimeIsSent() throws Exception {
        for (String potassium : List.of("6.5", "3.9")) {
            assertThat(upload("CDL", report("2.3", "PV1|1|O" + "|".repeat(17) + fileName + "|".repeat(25) + "20260301073000",
                    "OBR|1||FAKE1|CHEM^Synthetic panel^^CHEMISTRY|||20260309081500",
                    "OBX|1|NM|K^Potassium||" + potassium + "|mmol/L|3.5-5.0||||F"))).isEqualTo("COMPLETED");
        }

        List<Integer> versions = storedMessages().stream().map(message -> message.getId()).sorted().toList();
        assertThat(versions).hasSize(2);
        List<String> dates = tx.execute(status -> em.createQuery(
                        "select i.obrDate from Hl7TextInfo i where i.labNumber in :labs", String.class)
                .setParameter("labs", versions).getResultList());
        assertThat(dates).as("the collection time, not the admission").hasSize(2).containsOnly("2026-03-09 08:15:00");
        for (Integer version : versions) {
            String linked = tx.execute(status -> Hl7textResultsData.getMatchingLabs(version.toString()));
            assertThat(linked).isEqualTo(versions.get(0) + "," + versions.get(1));
        }
    }
}
