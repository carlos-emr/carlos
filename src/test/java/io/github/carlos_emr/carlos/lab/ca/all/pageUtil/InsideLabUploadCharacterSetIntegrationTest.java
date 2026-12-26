/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.Factory;
import java.nio.charset.Charset;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Uploads lab files that a laboratory wrote in Latin-1 (Windows-1252) or in UTF-8.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("lab")
@Tag("upload")
class InsideLabUploadCharacterSetIntegrationTest extends LabUploadPageTestBase {
    private static final String LAST_NAME = "FAKEH\u00c9BERTINE";
    private static final String FIRST_NAME = "REN\u00c9E";

    @Autowired private DemographicDao demographicDao;
    private Integer patient;

    @AfterEach
    void removePatient() {
        if (patient != null) {
            // A linked report also stores its results as measurements.
            tx.executeWithoutResult(status -> List.of(
                    "delete from measurementsExt where measurement_id in (select id from measurements where demographicNo = :patient)",
                    "delete from measurements where demographicNo = :patient",
                    "delete from demographic where demographic_no = :patient")
                    .forEach(sql -> em.createNativeQuery(sql).setParameter("patient", patient).executeUpdate()));
        }
    }

    /** Names the patient in every field that one of the readers looks at, but no health number. */
    private String report() {
        return "MSH|^~\\&|SYNTHETIC|QALAB|CARLOS|TEST|20260310080000||ORU^R01|" + fileName + "|P|2.3||||||8859/1\r\n"
                + "PID|1||" + fileName + "||" + LAST_NAME + "^" + FIRST_NAME + "||19800102|F\r\n"
                + "OBR|1||FAKE1|CHEM^Cr\u00e9atinine^L^CHIMIE|||20260310080000\r\n"
                + "OBX|1|NM|CREA^CR\u00c9ATININE||80|\u00b5mol/L|50-90||||F\r\n"
                + "NTE|1||\u00c0 jeun, 37 \u00b0C\r\n";
    }

    @ParameterizedTest
    @CsvSource({"CML,windows-1252", "CML,UTF-8", "GDML,windows-1252", "BIOTEST,windows-1252", "BIOTEST,UTF-8",
            "IHA,windows-1252", "IHAPOI,windows-1252", "IHAPOI,UTF-8", "MEDITECH,windows-1252"})
    void shouldLinkAndShowTheReport_whenThePatientHasAnAccentedName(String type, String written) throws Exception {
        patient = tx.execute(status -> {
            Demographic demographic = new Demographic();
            demographic.setLastName(LAST_NAME);
            demographic.setFirstName(FIRST_NAME);
            demographic.setPatientStatus("AC");
            demographic.setProviderNo("999998");
            demographic.setYearOfBirth("1980");
            demographic.setMonthOfBirth("01");
            demographic.setDateOfBirth("02");
            demographic.setSex("F");
            demographicDao.save(demographic);
            return demographic.getDemographicNo();
        });

        assertThat(upload(type, report(), Charset.forName(written))).isEqualTo("COMPLETED");

        assertThat(storedMessages()).singleElement().satisfies(message -> {
            List<Integer> linked = tx.execute(status -> em.createQuery(
                            "select r.demographicNo from PatientLabRouting r where r.labNo = :lab", Integer.class)
                    .setParameter("lab", message.getId()).getResultList());
            assertThat(linked).containsExactly(patient);
            var report = Factory.getHandler(String.valueOf(message.getId()));
            assertThat(report.getLastName()).isEqualTo(LAST_NAME);
            assertThat(report.getOBXUnits(0, 0)).isEqualTo("\u00b5mol/L");
            assertThat(report.getOBXName(0, 0)).isEqualTo("CR\u00c9ATININE");
        });
    }

    @Test
    void shouldRefuseTheFile_whenItsCharacterSetIsNotSupported() throws Exception {
        assertThat(upload("CML", report().replace("8859/1", "BIG-5"), Charset.forName("windows-1252")))
                .isEqualTo("INVALID");
        assertNothingLeftBehind();
    }
}
