/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.lab.ca.all.Hl7textResultsData;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import org.junit.jupiter.api.Tag;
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
            "ALPHA,2026020914,2026-02-09 14:00:00", "CDL,2026020914,2026-02-09 14:00:00"})
    void shouldFileTheReportUnderItsOwnDate_whenThatIsShort(String type, String collected, String expected) throws Exception {
        assertStoredCollection(type, collected, expected);
    }

    private void assertStoredCollection(String type, String collected, String expected) throws Exception {
        assertThat(upload(type, report("2.3", "OBR|1||FAKE1|CHEM^Synthetic panel^^CHEMISTRY|||" + collected,
                "OBX|1|NM|K^Potassium||4.1|mmol/L|^3.5-5.0||||F"))).isEqualTo("COMPLETED");

        assertThat(stored().getObrDate()).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({"ALPHA,2026020914-0500,2026-02-09T19:00:00Z", "CDL,2026020914-0500,2026-02-09T19:00:00Z",
            "ALPHA,202602090105+0530,2026-02-08T19:35:00Z", "CDL,202602090105+0000,2026-02-09T01:05:00Z"})
    void shouldFileTheCollectionInServerTime_whenAnOffsetIsSent(String type, String collected, Instant instant)
            throws Exception {
        var local = instant.atZone(ZoneId.systemDefault());
        // An hour-only observation retains hour precision even in a half-hour zone.
        if (collected.length() == 15) {
            local = local.withMinute(0);
        }
        assertStoredCollection(type, collected, local.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldLinkTheUnmatchedCorrectionOnlyWithAHealthNumber_whenAnAdmissionTimeIsSent(boolean hasHin) throws Exception {
        for (String potassium : List.of("6.5", "3.9")) {
            String body = report("2.3", "PV1|1|O" + "|".repeat(17) + fileName + "|".repeat(25) + "20260301073000",
                    "OBR|1||FAKE1|CHEM^Synthetic panel^^CHEMISTRY|||20260309081500",
                    "OBX|1|NM|K^Potassium||" + potassium + "|mmol/L|3.5-5.0||||F");
            // CDL reads the health number from PID-19. The local identifier in PID-3 alone is insufficient.
            if (hasHin) body = body.replace("|19800102|F", "|19800102|F" + "|".repeat(11) + "9999999999");
            assertThat(upload("CDL", body)).isEqualTo("COMPLETED");
        }

        List<Integer> versions = storedMessages().stream().map(message -> message.getId()).sorted().toList();
        assertThat(versions).hasSize(2);
        List<String> dates = tx.execute(status -> em.createQuery(
                        "select i.obrDate from Hl7TextInfo i where i.labNumber in :labs", String.class)
                .setParameter("labs", versions).getResultList());
        assertThat(dates).as("the collection time, not the admission").hasSize(2).containsOnly("2026-03-09 08:15:00");
        for (Integer version : versions) {
            String linked = tx.execute(status -> Hl7textResultsData.getMatchingLabs(version.toString()));
            assertThat(linked).isEqualTo(hasHin ? versions.get(0) + "," + versions.get(1) : version.toString());
        }
    }

    /** The health number and the sex agree with the chart, so only the birth date can show that it is another patient's. */
    @ParameterizedTest(name = "born {0}: shown as {1}, linked {2}")
    @CsvSource({"1980,1980,true", "198002,1980-02,true", "19800203,1980-02-03,true", "1980020310,1980-02-03,true",
            "19800203000000-0500,1980-02-03,true", "1999,1999,false", "199904,1999-04,false", "198003,1980-03,false",
            "19990203000000,1999-02-03,false", "1980-02-03,1980-02-03,true", "1999-02-03,1999-02-03,false",
            "1999-02,1999-02,false", "03/02/1999,03/02/1999,false", "03/02/1980,03/02/1980,false", "19990,19990,false"})
    void shouldLinkACdlReport_onlyWhenTheBirthDateSentAgreesWithTheChart(String born, String shown, boolean linked)
            throws Exception {
        assertLinkedToTheChart("CDL", "2.3", born, shown, linked);
    }

    /** A CDL file in another HL7 version than 2.3 is read by the general reader, as are types without one of their own. */
    static Stream<Arguments> birthDatesOfTheOtherReaders() {
        return Stream.of("CDL 2.2", "CDL 2.4", "CDL 2.5.1", "CDL 2.8", "ALPHA 2.2", "ALPHA 2.3", "ALPHA 2.4", "EPSILON 2.3",
                        "BIOTEST 2.3", "CLS 2.3", "CML 2.3", "GDML 2.3", "IHA 2.3", "MDS 2.3", "MEDITECH 2.3", "Spire 2.3",
                        "TRUENORTH 2.3")
                .flatMap(feed -> Stream.of("19800203,1980-02-03,true", "1980,1980,true", "198002,1980-02,true",
                                "1980-02-03,1980-02-03,true", ",,true", "1999,1999,false", "199904,1999-04,false",
                                "1999-02-03,1999-02-03,false", "03/02/1999,03/02/1999,false")
                        .map(born -> Arguments.of((Object[]) (feed.replace(' ', ',') + "," + born).split(","))));
    }

    @ParameterizedTest(name = "{0}, HL7 {1}, born {2}: shown as {3}, linked {4}")
    @MethodSource("birthDatesOfTheOtherReaders")
    void shouldLinkTheReportOfAnotherReader_onlyWhenTheBirthDateSentAgreesWithTheChart(String type, String version,
            String born, String shown, boolean linked) throws Exception {
        assertLinkedToTheChart(type, version, born, shown, linked);
    }

    @ParameterizedTest(name = "born {0}: shown as {1}, linked {2}")
    @CsvSource({"19800203,1980-02-03,true", "19800203000000-0500,1980-02-03,true", "1980,1980,true", "198002,1980-02,true",
            "1980-02-03,1980-02-03,true", "'',UNKNOWN,true", "\"\",UNKNOWN,true", "1999,1999,false", "199904,1999-04,false",
            "19990203,1999-02-03,false", "1999-02-03,1999-02-03,false", "03/02/1999,03/02/1999,false"})
    void shouldLinkAnExcellerisOntarioReport_onlyWhenTheBirthDateSentAgreesWithTheChart(String born, String shown,
            boolean linked) throws Exception {
        assertLinkedToTheChart("ExcellerisON", "2.3.1", born, shown, linked);
    }

    /** This feed writes the month, the day and the year. A birth date in the form of HL7 is compared as well. */
    @ParameterizedTest(name = "born {0}: shown as {1}, linked {2}")
    @CsvSource({"02/03/1980,1980-02-03,true", "02/03/1999,1999-02-03,false", "19800203,1980-02-03,true", "1980,1980,true",
            "198002,1980-02,true", "'','',true", "1999,1999,false", "199904,1999-04,false", "19990203,1999-02-03,false",
            "1999-02-03,1999-02-03,false"})
    void shouldLinkAnHhsemrReport_onlyWhenTheBirthDateSentAgreesWithTheChart(String born, String shown, boolean linked)
            throws Exception {
        assertLinkedToTheChart("HHSEMR", "2.3", born, shown, linked);
    }

    /** Uploads a report with the health number and the sex of a chart that was born on 3 February 1980. */
    private void assertLinkedToTheChart(String type, String version, String born, String shown, boolean linked)
            throws Exception {
        String healthNumber = String.valueOf(1_000_000_000L + System.nanoTime() % 9_000_000_000L);
        Demographic patient = storedPatient(healthNumber);
        try {
            // Each reader takes the health number from a field of its own; MDS puts a letter in front of it.
            String report = report(version, "OBR|1|FAKE1|FAKE1|CHEM^Synthetic panel^^CHEMISTRY|||20260309081500",
                    "OBX|1|NM|K^Potassium||6.8|mmol/L|3.5-5.0|H|||F")
                    .replace("PID|1||9999999999||", "PID|1" + ("|" + healthNumber).repeat(3) + "|")
                    .replace("|19800102|F", "|" + born + "|F" + "|".repeat(11) + ("MDS".equals(type) ? "X" : "") + healthNumber);

            // Excelleris Ontario sends its reports in an XML envelope.
            String file = "ExcellerisON".equals(type)
                    ? "<HL7Messages><Message><![CDATA[" + report + "]]></Message></HL7Messages>" : report;
            assertThat(upload(type, file)).isEqualTo("COMPLETED");

            int lab = storedMessages().get(0).getId();
            List<Integer> charts = tx.execute(status -> em.createQuery(
                            "select r.demographicNo from PatientLabRouting r where r.labNo = :lab and r.labType = 'HL7'", Integer.class)
                    .setParameter("lab", lab).getResultList());
            assertThat(charts).isEqualTo(linked ? List.of(patient.getDemographicNo()) : List.of());
            assertThat(Factory.getHandler(type, report).getDOB()).isEqualTo(shown);
        } finally {
            tx.executeWithoutResult(status -> em.createQuery("delete from Demographic d where d.demographicNo = :patient")
                    .setParameter("patient", patient.getDemographicNo()).executeUpdate());
        }
    }

    private Demographic storedPatient(String healthNumber) {
        return tx.execute(status -> {
            Demographic patient = new Demographic();
            patient.setLastName("FAKE-CHART");
            patient.setFirstName("FAKE-Other");
            patient.setYearOfBirth("1980");
            patient.setMonthOfBirth("02");
            patient.setDateOfBirth("03");
            patient.setSex("F");
            patient.setHin(healthNumber);
            patient.setPatientStatus("AC");
            em.persist(patient);
            return patient;
        });
    }
}
