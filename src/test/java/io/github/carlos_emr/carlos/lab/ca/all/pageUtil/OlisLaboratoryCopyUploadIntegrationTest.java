/*
 * Copyright (C) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.commn.model.Hl7TextInfo;
import io.github.carlos_emr.carlos.commn.model.Hl7TextMessage;
import io.github.carlos_emr.carlos.commn.model.Measurement;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderLabRoutingModel;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Uploads a laboratory's file whose report OLIS has already delivered. */
@Tag("integration")
@Tag("lab")
@Tag("olis")
@Tag("upload")
class OlisLaboratoryCopyUploadIntegrationTest extends LabUploadPageTestBase {

    private static final String REPORT = String.join("\r",
            "MSH|^~\\&|Reports|CML|||202503051200-500||ORU^R01||1|2.3",
            "PID|1|||9999999997^^ON|FAKE-LAST^FAKE-FIRST||19800102|F",
            "ORC|NW|FK00771|||F|||||||077003^FAKE-ORDERER",
            "OBR|1|FK00771||111F^FAKE||20250304|20250304|||||||||077003^FAKE-ORDERER|||||||||F",
            "OBX|1|ST|7010^FAKE GLUCOSE FASTING|H^CHEM|5.40|mmol/L|3.6-6.0|N|||F");
    private static final String FROM_OLIS = "OBX|1|NM|4548-4^FAKE Glucose^LN|1|5.4|mmol/L|3.6 - 6.0|N|||F";

    private int olisCopy;
    private int chart;
    private int remainingChart;

    @BeforeEach
    void storeTheCopyFromOlis() {
        tx.executeWithoutResult(status -> {
            var orderer = new Provider("977003", "FAKE-ORDERER", "doctor", "F", "", "FAKE");
            orderer.setOhipNo("077003");
            orderer.setStatus("1");
            em.persist(orderer);
            chart = chart();
            remainingChart = 0;
        });
        olisCopy = fromOlis(FROM_OLIS);
    }

    private int fromOlis(String result) {
        return fromOlis(result, "20250305120000", "FK00771-00001", "FK00771-00001");
    }

    private int fromOlis(String result, String issued, String accession, String group) {
        String firstObservation = result.lines().findFirst().orElseThrow();
        return stored("OLIS_HL7", accession, chart, String.join("\r",
                "MSH|^~\\&|OLIS|FAKE-LAB|CARLOS|CARLOS|" + issued + "||ORU^R01|FAKE-1|P|2.5.1",
                "PID|1||9999999997^^^ON^JHN||FAKE-LAST^FAKE-FIRST||19800102|F",
                "ORC|RE||FAKE-FILL|" + group,
                "OBR|1||FAKE-FILL|TR10101-1^FAKE^LN|||20250304102000||||||||||||||||||" + firstObservation.split("\\|", -1)[11],
                result));
    }

    private int stored(String type, String accession, int inChart, String text) {
        return tx.execute(status -> {
            var message = new Hl7TextMessage();
            message.setType(type);
            message.setServiceName(type);
            message.setBase64EncodedeMessage(Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
            em.persist(message);
            var info = new Hl7TextInfo();
            info.setLabNumber(message.getId());
            info.setAccessionNumber(accession);
            info.setObrDate("2025-03-04 10:20:00");
            em.persist(info);
            em.persist(new PatientLabRouting(message.getId(), "HL7", inChart));
            em.persist(new ProviderLabRoutingModel("999998", message.getId(), "A", "", new Date(), "HL7"));
            return message.getId();
        });
    }

    private int chart() {
        var patient = new Demographic();
        patient.setFirstName("FAKE-FIRST");
        patient.setLastName("FAKE-LAST");
        patient.setPrefName("");
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("02");
        patient.setSex("F");
        patient.setHin("9999999997");
        patient.setPatientStatus("AC");
        patient.setProviderNo("999998");
        em.persist(patient);
        return patient.getDemographicNo();
    }

    private void remove(int report) {
        tx.executeWithoutResult(status -> {
            for (String owned : List.of("Hl7TextInfo x where x.labNumber", "PatientLabRouting x where x.labNo",
                    "ProviderLabRoutingModel x where x.labNo", "Hl7TextMessage x where x.id")) {
                em.createQuery("delete from " + owned + " = :lab").setParameter("lab", report).executeUpdate();
            }
            em.createNativeQuery("delete from providerLabRoutingLock where lab_no = :lab")
                    .setParameter("lab", report).executeUpdate();
        });
    }

    @AfterEach
    void removeTheCopyFromOlis() {
        remove(olisCopy);
        tx.executeWithoutResult(status -> {
            em.createQuery("delete from MeasurementsExt e where e.measurementId in (select m.id from Measurement m"
                    + " where m.demographicId = :chart)").setParameter("chart", chart).executeUpdate();
            em.createQuery("delete from Measurement m where m.demographicId = :chart").setParameter("chart", chart).executeUpdate();
            em.createQuery("delete from MeasurementsDeleted m where m.demographicNo = :chart").setParameter("chart", chart).executeUpdate();
            em.createQuery("delete from Provider p where p.providerNo='977003'").executeUpdate();
            em.createQuery("delete from OscarLog l where l.content = 'Skip'").executeUpdate();
            em.createQuery("delete from DemographicMerged m where m.demographicNo = :chart").setParameter("chart", chart).executeUpdate();
            em.createQuery("delete from Demographic d where d.demographicNo in :charts")
                    .setParameter("charts", List.of(chart, remainingChart)).executeUpdate();
        });
    }

    private List<String> inbox() {
        return inbox(olisCopy);
    }

    private List<String> inbox(int report) {
        return tx.execute(status -> em.createQuery("select concat(p.providerNo, ':', p.status) from ProviderLabRoutingModel p"
                + " where p.labNo = :lab order by p.providerNo", String.class).setParameter("lab", report).getResultList());
    }

    private List<String> readings() {
        return tx.execute(status -> em.createQuery("select m from Measurement m where m.demographicId = :chart", Measurement.class)
                .setParameter("chart", chart).getResultList().stream().map(Measurement::getDataField).sorted().toList());
    }

    private List<String> skipped() {
        return tx.execute(status -> em.createQuery("select l.data from OscarLog l where l.content = 'Skip'"
                + " and l.data like 'reason=%'", String.class).getResultList());
    }

    @ParameterizedTest
    @CsvSource({"5, 9, 0", "9, 5, 1"})
    void shouldMatchEachGlucoseReadingToItsTime_whenBothFeedsReportASeries(String first, String second, int newReports)
            throws Exception {
        remove(olisCopy);
        String olis = "OBX|1|NM|7010^Glucose^LN|1|5|mmol/L||N|||F|||20250304080000\r"
                + "OBX|2|NM|7010^Glucose^LN|2|9|mmol/L||N|||F|||20250304100000";
        olisCopy = fromOlis(olis);
        String lab = REPORT.substring(0, REPORT.indexOf("OBR|"))
                + "OBR|1|FK00771||111F^FAKE|||20250304080000|||||||||077003^FAKE-ORDERER|||||||||F\r"
                + "OBX|1|NM|7010^Glucose|1|" + first + "|mmol/L||N|||F\r"
                + "OBR|2|FK00771||111F^FAKE|||20250304100000|||||||||077003^FAKE-ORDERER|||||||||F\r"
                + "OBX|1|NM|7010^Glucose|2|" + second + "|mmol/L||N|||F";

        assertThat(upload("CML", lab)).isEqualTo("COMPLETED");
        assertThat(storedMessages()).hasSize(newReports);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "OBX|1|NM|2118-8^FAKE hCG|1|5.4|mIU/mL||N|||F",
            "OBX|1|ST|2118-8^FAKE hCG|1|5.4 mIU/mL|||N|||F",
            "OBX|1|ST|2118-8^FAKE hCG|1|5.4||0-6 mIU/mL|N|||F"})
    void shouldKeepTheDirectReport_whenOnlyTheUnitPrefixDiffersInCase(String result) throws Exception {
        remove(olisCopy);
        olisCopy = fromOlis(result);
        String lab = REPORT.substring(0, REPORT.indexOf("OBX|")) + result.replace("mIU/mL", "MIU/mL");

        assertThat(upload("CML", lab)).isEqualTo("COMPLETED");
        assertThat(skipped()).isEmpty();
        assertThat(storedMessages()).hasSize(1);
        assertThat(inbox()).containsExactly("999998:A");
    }

    @Test
    void shouldKeepReportWhenValuesSwitchAnalytes() throws Exception {
        remove(olisCopy);
        String panel = "OBX|1|NM|7011^ALT|1|31|U/L||N|||F\r"
                + "OBX|2|NM|7012^AST|1|19|U/L||N|||F\r"
                + "OBX|3|NM|7013^GGT|1|25|U/L||N|||F";
        olisCopy = fromOlis(panel);
        String different = panel.replace("ALT|1|31", "ALT|1|19").replace("AST|1|19", "AST|1|31");
        assertThat(upload("CML", REPORT.substring(0, REPORT.indexOf("OBX|")) + different)).isEqualTo("COMPLETED");
        assertThat(skipped()).isEmpty();
        assertThat(storedMessages()).hasSize(1);
    }

    @Test
    void shouldKeepReportWhenCommentReversesMeaning() throws Exception {
        remove(olisCopy);
        String alt = "OBX|1|NM|7011^ALT|1|19|U/L||N|||F\rNTE|1||";
        olisCopy = fromOlis(alt + "No hemolysis");
        String different = REPORT.substring(0, REPORT.indexOf("OBX|")) + alt + "Hemolysis";
        assertThat(upload("CML", different)).isEqualTo("COMPLETED");
        assertThat(skipped()).isEmpty();
        assertThat(storedMessages()).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ORC", "OBX"})
    void shouldKeepTheDirectReport_whenOnlyItHasAPatientOrOrderWarning(String followingSegment) throws Exception {
        String warning = "NTE|1|L|Specimen compromised. Repeat test required.\r";
        String lab = REPORT.replace(followingSegment + "|", warning + followingSegment + "|");
        assertThat(upload("CML", lab)).isEqualTo("COMPLETED");
        assertThat(skipped()).isEmpty();
        assertThat(storedMessages()).hasSize(1);
    }

    @Test
    void shouldKeepTheDirectReport_whenTheOrderIsFinalButTheReadingHasNoStatus() throws Exception {
        String lab = REPORT.substring(0, REPORT.length() - 1); // Empty OBX-11, leaving ORC-5 and OBR-25 final.
        assertThat(upload("CML", lab)).isEqualTo("COMPLETED");
        assertThat(skipped()).isEmpty();
        assertThat(storedMessages()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"true, 1", "false, 0"})
    void shouldCompareEveryPartOfTheResultNote_whenTheFirstPartMatches(boolean warning, int newReports) throws Exception {
        remove(olisCopy);
        String note = "\rNTE|1|L|Fasting sample";
        olisCopy = fromOlis(FROM_OLIS + note);
        String lab = REPORT + note + (warning ? "~Repeat test required." : "");
        assertThat(upload("CML", lab)).isEqualTo("COMPLETED");
        assertThat(storedMessages()).hasSize(newReports);
    }

    @ParameterizedTest
    @CsvSource({"ORC-1, CA", "ORC-5, CA", "OBR-25, X", "ORC-5, C", "OBR-25, C"})
    void shouldKeepAnOrderChange_whenTheObservationStillSaysFinal(String field, String status) throws Exception {
        String changed = switch (field) {
            case "ORC-1" -> REPORT.replace("ORC|NW|", "ORC|" + status + "|");
            case "ORC-5" -> REPORT.replace("FK00771|||F|", "FK00771|||" + status + "|");
            default -> REPORT.replace("|F\rOBX", "|" + status + "\rOBX");
        };
        assertThat(upload("CML", changed)).isEqualTo("COMPLETED");
        assertThat(skipped()).isEmpty();
        assertThat(storedMessages()).hasSize(1);
    }

    @ParameterizedTest
    @CsvSource({"true, 0", "false, 1"})
    void shouldCompareEachCommentWithItsOwnResult_whenTheOrderChanges(boolean staysWithAlt, int newReports) throws Exception {
        remove(olisCopy);
        String alt = "OBX|1|NM|7011^ALT|1|19|U/L||N|||F";
        String ast = "OBX|2|NM|7012^AST|1|31|U/L||N|||F";
        String note = "\rNTE|1||Hemolysis";
        olisCopy = fromOlis(alt + note + "\r" + ast);
        String panel = ast + (staysWithAlt ? "" : note) + "\r" + alt + (staysWithAlt ? note : "");

        assertThat(upload("CML", REPORT.substring(0, REPORT.indexOf("OBX|")) + panel)).isEqualTo("COMPLETED");
        assertThat(storedMessages()).hasSize(newReports);
    }

    @Test
    void shouldShowTheReportOnce_whenOlisHasAlreadyDeliveredIt() throws Exception {
        assertThat(upload("CML", REPORT)).isEqualTo("COMPLETED");

        assertThat(storedMessages()).isEmpty();
        // The clinician whom only the laboratory's copy names finds the stored one in the inbox.
        assertThat(inbox()).containsExactly("977003:N", "999998:A");
        assertThat(skipped()).containsExactly("reason=received from OLIS as lab " + olisCopy
                + "; removal=system; downloaded from=CML; accession=FK00771; collected=2025-03-04 00:00:00");
    }

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {"|5.40|;|4.50|", "|||F;|||C", "9999999997;9999999996", "FK00771;FK00772",
            "20250304;20250303", "GLUCOSE;POTASSIUM", "|3.6-6.0|;|3.6-6.0 FASTING|"})
    void shouldStoreTheReport_whenItIsNotWhatOlisHasDelivered(String was, String is) throws Exception {
        assertThat(upload("CML", REPORT.replace(was, is))).isEqualTo("COMPLETED");

        assertThat(storedMessages()).hasSize(1);
        assertThat(inbox()).containsExactly("999998:A");
        assertThat(skipped()).isEmpty();
    }

    /** The laboratory names somebody whom the clinic does not know. */
    @ParameterizedTest
    @CsvSource({"999998, A", "0, N"})
    void shouldLeaveTheInboxAsItIs_whenNobodyNamedIsKnown(String providerNo, String status) throws Exception {
        tx.executeWithoutResult(work -> em.createQuery("update ProviderLabRoutingModel p set p.providerNo = :provider,"
                        + " p.status = :status where p.labNo = :lab").setParameter("provider", providerNo)
                .setParameter("status", status).setParameter("lab", olisCopy).executeUpdate());

        assertThat(upload("CML", REPORT.replace("077003", "077999"))).isEqualTo("COMPLETED");

        assertThat(storedMessages()).isEmpty();
        assertThat(inbox()).containsExactly(providerNo + ":" + status);
        assertThat(skipped()).hasSize(1);
    }

    @Test
    void shouldLeaveTheUnclaimedList_whenOnlyTheLaboratoryNamesAKnownClinician() throws Exception {
        tx.executeWithoutResult(work -> em.createQuery("update ProviderLabRoutingModel p set p.providerNo = '0',"
                + " p.status = 'N' where p.labNo = :lab").setParameter("lab", olisCopy).executeUpdate());

        assertThat(upload("CML", REPORT)).isEqualTo("COMPLETED");

        assertThat(inbox()).containsExactly("977003:N");
    }

    @Test
    void shouldShowTheReportOnce_whenTheCopyFromOlisIsInTheMergedChart() throws Exception {
        tx.executeWithoutResult(work -> {
            remainingChart = chart();
            var link = new DemographicMerged();
            link.setDemographicNo(chart);
            link.setMergedTo(remainingChart);
            link.setLastUpdateUser("999998");
            link.setLastUpdateDate(new Date());
            em.persist(link);
        });

        assertThat(upload("CML", REPORT)).isEqualTo("COMPLETED");

        assertThat(storedMessages()).isEmpty();
        assertThat(inbox()).containsExactly("977003:N", "999998:A");
    }

    @Test
    void shouldStoreTheDirectReport_whenItsNumberMatchesTwoDifferentOrders() throws Exception {
        int other = fromOlis(FROM_OLIS, "20250306120000", "FK00771-00002", "FK00771-00002");
        try {
            assertThat(upload("CML", REPORT)).isEqualTo("COMPLETED");
            assertThat(storedMessages()).hasSize(1);
            assertThat(inbox()).containsExactly("999998:A");
            assertThat(inbox(other)).containsExactly("999998:A");
        } finally {
            remove(other);
        }
    }

    @ParameterizedTest
    @CsvSource({"true, FK00771-00001", "false, FK00771-00001", "true, ACC-X", "false, ACC-X"})
    void shouldCompareWithTheCorrection_whenTheOriginalFromOlisWasStoredLast(boolean matchesCorrection, String accession)
            throws Exception {
        remove(olisCopy);
        String corrected = "|7.70|mmol/L|3.6-6.0|H|||C";
        olisCopy = fromOlis(FROM_OLIS.replace("|5.4|mmol/L|3.6 - 6.0|N|||F", corrected),
                "20250306120000", accession, "FK00771-00001");
        int original = fromOlis(FROM_OLIS);
        try {
            String lab = matchesCorrection ? REPORT.replace("|5.40|mmol/L|3.6-6.0|N|||F", corrected)
                    .replace("|F\rOBX", "|C\rOBX") : REPORT;
            assertThat(upload("CML", lab)).isEqualTo("COMPLETED");

            assertThat(storedMessages()).hasSize(matchesCorrection ? 0 : 1);
            assertThat(inbox(original)).containsExactly("999998:A");
            if (matchesCorrection) {
                assertThat(inbox()).containsExactly("977003:N", "999998:A");
            } else {
                assertThat(inbox()).containsExactly("999998:A");
            }
        } finally {
            remove(original);
        }
    }

    /** Only the laboratory's next version replaces its earlier one, so it is stored even when OLIS had it before. */
    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "true; |8.80|mmol/L|3.6-6.0|H|||P; |5.40|mmol/L|3.6-6.0|N|||F",
            "false; |8.80|mmol/L|3.6-6.0|H|||P; |5.40|mmol/L|3.6-6.0|N|||F",
            "true; |5.40|mmol/L|3.6-6.0|N|||F; |7.70|mmol/L|3.6-6.0|H|||C",
            "false; |5.40|mmol/L|3.6-6.0|N|||F; |7.70|mmol/L|3.6-6.0|H|||C"})
    void shouldReplaceItsOwnEarlierReport_whenOlisHasDeliveredTheSameBefore(boolean olisFirst, String was, String is)
            throws Exception {
        String result = "|5.40|mmol/L|3.6-6.0|N|||F";
        remove(olisCopy);
        String fromOlis = FROM_OLIS.replace("|5.4|mmol/L|3.6 - 6.0|N|||F", is);
        if (olisFirst) {
            olisCopy = fromOlis(fromOlis);
        }
        upload("CML", REPORT.replace(result, was));
        assertThat(storedMessages()).hasSize(1);
        assertThat(readings()).containsExactly(was.split("\\|")[1]);
        if (!olisFirst) {
            olisCopy = fromOlis(fromOlis);
        }

        assertThat(upload("CML", REPORT.replace(result, is).replace("202503051200", "202503061200"))).isEqualTo("COMPLETED");

        assertThat(storedMessages()).hasSize(2);
        assertThat(readings()).containsExactly(is.split("\\|")[1]);
        assertThat(skipped()).isEmpty();
    }

    /** The number alone does not tell whose earlier report it is. One that waits for its chart can be this patient's. */
    @ParameterizedTest
    @CsvSource({"0, 1", "987654, 0"})
    void shouldStoreTheReport_whenAnEarlierOneWithItsNumberMayBeThisPatients(int inChart, int stored) throws Exception {
        int earlier = stored("CML", "FK00771", inChart, REPORT.replace("|5.40|", "|8.80|"));
        try {
            assertThat(upload("CML", REPORT)).isEqualTo("COMPLETED");

            assertThat(storedMessages()).hasSize(stored);
        } finally {
            remove(earlier);
        }
    }
}
