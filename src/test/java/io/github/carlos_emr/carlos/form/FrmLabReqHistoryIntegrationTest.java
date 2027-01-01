/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.form;

import io.github.carlos_emr.carlos.commn.dao.ClinicDAO;
import io.github.carlos_emr.carlos.commn.dao.DemographicExtDao;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.sql.DataSource;
import java.sql.Timestamp;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

@Tag("integration")
@Tag("form")
class FrmLabReqHistoryIntegrationTest {
    private static final String NOTE = "\n  Review Δ\r\n\t";
    private static final String OTHER = "  Additional test \n";
    private static final String ADDRESS = " \nClinic\r\nUnit 3  ";

    @ParameterizedTest
    @CsvSource({"M,on,", "F,,on", "male,on,", "Female,,on", "X,,", "unknown,,", "'',,", ",,"})
    void shouldCheckOnlyRecognizedSexMarker_whenOpeningNew2010Requisition(String sex, String male, String female) throws Exception {
        try (var spring = mockStatic(SpringUtils.class)) {
            var demographics = mock(DemographicManager.class);
            var clinics = mock(ClinicDAO.class);
            var patient = new Demographic(17, "FAKE", "Example");
            patient.setYearOfBirth("2000");
            patient.setMonthOfBirth("02");
            patient.setDateOfBirth("29");
            patient.setRosterStatus("");
            patient.setSex(sex);
            when(demographics.getDemographic(null, 17)).thenReturn(patient);
            when(clinics.getClinic()).thenReturn(new Clinic());
            spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographics);
            spring.when(() -> SpringUtils.getBean(ClinicDAO.class)).thenReturn(clinics);
            var formRecord = new FrmLabReq10Record().getFormRecord(null, 17, 0);
            assertThat(formRecord.getProperty("male")).isEqualTo(male);
            assertThat(formRecord.getProperty("female")).isEqualTo(female);
            assertThat(formRecord.getProperty("sex")).isEqualTo(sex == null ? "" : sex);
        }
    }

    /** A month that is not known is stored as 00 in some charts. The requisition showed 1979/12/21 for the second one. */
    @ParameterizedTest
    @CsvSource({"1980, 05, 21, 1980/05/21", "1980, 00, 21, ''", "1980, 05, 00, ''", "1980, --, 21, ''", "'', '', '', ''"})
    void shouldStartWithTheBirthDateOfTheChart_onlyWhenItIsComplete(String year, String month, String day, String shown) throws Exception {
        try (var spring = mockStatic(SpringUtils.class)) {
            var demographics = mock(DemographicManager.class);
            var clinics = mock(ClinicDAO.class);
            var patient = new Demographic(17, "FAKE", "Example");
            patient.setYearOfBirth(year);
            patient.setMonthOfBirth(month);
            patient.setDateOfBirth(day);
            patient.setRosterStatus("");
            when(demographics.getDemographic(null, 17)).thenReturn(patient);
            var clinic = new Clinic();
            Stream.<Consumer<String>>of(clinic::setClinicName, clinic::setClinicProvince, clinic::setClinicAddress, clinic::setClinicCity, clinic::setClinicPostal)
                    .forEach(field -> field.accept("FAKE"));
            when(clinics.getClinic()).thenReturn(clinic);
            spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographics);
            spring.when(() -> SpringUtils.getBean(ClinicDAO.class)).thenReturn(clinics);
            assertThat(new FrmLabReq07Record().getFormRecord(null, 17, 0).getProperty("birthDate")).isEqualTo(shown);
            assertThat(new FrmLabReq10Record().getFormRecord(null, 17, 0).getProperty("birthDate")).isEqualTo(shown);
        }
    }

    @Test
    void shouldPreserveOriginalNarrativeSpacing_whenReopeningAndPrintingRequestedPatient() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:lab-history-" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false");
        try (var spring = mockStatic(SpringUtils.class);
             var db = source.getConnection(); var sql = db.createStatement()) {
            var demographics = mock(DemographicManager.class);
            var extensions = mock(DemographicExtDao.class);
            var clinics = mock(ClinicDAO.class);
            spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
            spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(demographics);
            spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(extensions);
            spring.when(() -> SpringUtils.getBean(ClinicDAO.class)).thenReturn(clinics);

            sql.execute("CREATE TABLE formLabReq(ID INT PRIMARY KEY, demographic_no INT, aci TEXT, otherTest TEXT)");
            sql.execute("""
                    CREATE TABLE formLabReq07(ID INT PRIMARY KEY, demographic_no INT, aci TEXT,
                        patientChartNo VARCHAR(30), formEdited TIMESTAMP)
                    """);
            sql.execute("""
                    CREATE TABLE formLabReq10(ID INT PRIMARY KEY, demographic_no INT, aci TEXT,
                        patientChartNo VARCHAR(30), copyAddress VARCHAR(100))
                    """);
            try (var insert = db.prepareStatement("INSERT INTO formLabReq VALUES(2, 17, ?, ?)")) {
                insert.setString(1, NOTE);
                insert.setString(2, OTHER);
                insert.executeUpdate();
            }
            sql.execute("""
                    INSERT INTO formLabReq07 VALUES
                        (1, 17, 'older', 'A', '2020-03-10 10:00:00'),
                        (3, 23, 'other patient', 'B', '2020-03-10 12:00:00')
                    """);
            try (var insert = db.prepareStatement("""
                    INSERT INTO formLabReq07 VALUES(2, 17, ?, 'A', '2020-03-10 11:00:00')
                    """)) {
                insert.setString(1, NOTE);
                insert.executeUpdate();
            }
            try (var insert = db.prepareStatement("INSERT INTO formLabReq10 VALUES(2, 17, ?, 'A', ?)")) {
                insert.setString(1, NOTE);
                insert.setString(2, ADDRESS);
                insert.executeUpdate();
            }

            var original = new FrmLabReqRecord();
            assertThat(original.getFormRecord(null, 17, 2)).containsEntry("aci", NOTE).containsEntry("otherTest", OTHER);
            assertThat(original.getPrintRecord(17, 2)).containsEntry("aci", NOTE).containsEntry("otherTest", OTHER);
            assertThat(original.getPrintRecord(23, 2)).isEmpty();

            var first = new FrmLabReq07Record();
            assertThat(first.getFormRecord(null, 17, 2)).containsEntry("aci", NOTE);
            assertThat(first.getPrintRecord(17, 2)).containsEntry("aci", NOTE);
            assertThat(FrmLabReq07Record.getPrintRecords(17)).extracting(p -> p.getProperty("aci"))
                    .containsExactlyInAnyOrder("older", NOTE);
            var cutoff = Timestamp.valueOf("2020-03-10 10:00:00");
            assertThat(FrmLabReq07Record.getPrintRecordsSince(17, cutoff))
                    .extracting(p -> p.getProperty("aci")).containsExactly(NOTE);

            var second = new FrmLabReq10Record();
            assertThat(second.getFormRecord(null, 17, 2)).containsEntry("aci", NOTE).containsEntry("copyAddress", ADDRESS);
            assertThat(second.getPrintRecord(17, 2)).containsEntry("aci", NOTE).containsEntry("copyAddress", ADDRESS);
            assertThat(FrmLabReq10Record.getPrintRecords(17)).singleElement()
                    .satisfies(row -> assertThat(row).containsEntry("aci", NOTE).containsEntry("copyAddress", ADDRESS));
        }
    }

    @Test
    void shouldRejectConflictingCoverageAndPersistValidOrder_whenSavingLabReq07And10Directly() throws Exception {
        var source = new JdbcDataSource();
        source.setURL("jdbc:h2:mem:lab-save-" + UUID.randomUUID() + ";MODE=MySQL;DATABASE_TO_UPPER=false");
        try (var spring = mockStatic(SpringUtils.class);
             var db = source.getConnection(); var sql = db.createStatement()) {
            spring.when(() -> SpringUtils.getBean(DataSource.class)).thenReturn(source);
            var originalTables = OriginalFormFixture.writableTables();
            spring.when(() -> SpringUtils.getBean(OriginalFormTable.class)).thenReturn(originalTables);
            spring.when(() -> SpringUtils.getBean(DemographicManager.class)).thenReturn(mock(DemographicManager.class));
            spring.when(() -> SpringUtils.getBean(DemographicExtDao.class)).thenReturn(mock(DemographicExtDao.class));
            spring.when(() -> SpringUtils.getBean(ClinicDAO.class)).thenReturn(mock(ClinicDAO.class));

            sql.execute("""
                    CREATE TABLE formLabReq07(ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT,
                        psa_insured TINYINT(1), psa_uninsured TINYINT(1))
                    """);
            sql.execute("""
                    CREATE TABLE formLabReq10(ID INT AUTO_INCREMENT PRIMARY KEY, demographic_no INT,
                        psa_insured TINYINT(1), psa_uninsured TINYINT(1),
                        vitd_insured TINYINT(1), vitd_uninsured TINYINT(1))
                    """);

            var conflicting07 = new java.util.Properties();
            conflicting07.setProperty("demographic_no", "17");
            conflicting07.setProperty("psa_insured", "on");
            conflicting07.setProperty("psa_uninsured", "on");
            var rec07 = new FrmLabReq07Record();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> rec07.saveFormRecord(conflicting07))
                    .isInstanceOf(LabCoverage.ConflictException.class);
            try (var rows = sql.executeQuery("SELECT COUNT(*) FROM formLabReq07")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isZero();
            }

            var valid07 = new java.util.Properties();
            valid07.setProperty("demographic_no", "17");
            valid07.setProperty("psa_insured", "on");
            rec07.saveFormRecord(valid07);
            try (var rows = sql.executeQuery("SELECT demographic_no, psa_insured, psa_uninsured FROM formLabReq07")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt("demographic_no")).isEqualTo(17);
                assertThat(rows.getInt("psa_insured")).isEqualTo(1);
                assertThat(rows.getInt("psa_uninsured")).isZero();
                assertThat(rows.next()).isFalse();
            }

            var conflicting10 = new java.util.Properties();
            conflicting10.setProperty("demographic_no", "17");
            conflicting10.setProperty("vitd_insured", "on");
            conflicting10.setProperty("vitd_uninsured", "on");
            var rec10 = new FrmLabReq10Record();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> rec10.saveFormRecord(conflicting10))
                    .isInstanceOf(LabCoverage.ConflictException.class);
            try (var rows = sql.executeQuery("SELECT COUNT(*) FROM formLabReq10")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt(1)).isZero();
            }

            var valid10 = new java.util.Properties();
            valid10.setProperty("demographic_no", "17");
            valid10.setProperty("vitd_uninsured", "on");
            rec10.saveFormRecord(valid10);
            try (var rows = sql.executeQuery(
                    "SELECT demographic_no, psa_insured, psa_uninsured, vitd_insured, vitd_uninsured FROM formLabReq10")) {
                assertThat(rows.next()).isTrue();
                assertThat(rows.getInt("demographic_no")).isEqualTo(17);
                assertThat(rows.getInt("psa_insured")).isZero();
                assertThat(rows.getInt("psa_uninsured")).isZero();
                assertThat(rows.getInt("vitd_insured")).isZero();
                assertThat(rows.getInt("vitd_uninsured")).isEqualTo(1);
                assertThat(rows.next()).isFalse();
            }
        }
    }
}
