/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.dao.utils.EntityDataGenerator;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.ReportAgeSex;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.transaction.AfterTransaction;
import org.springframework.test.context.transaction.BeforeTransaction;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Connection;
import java.sql.Statement;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration tests for {@link ReportAgeSexDao} with full method coverage matching legacy tests.
 *
 * <p>Migrated from legacy {@code ReportAgeSexDaoTest} (JUnit 4 / DaoTestFixtures).</p>
 *
 * @since 2026-03-07
 * @see ReportAgeSexDao
 */
@DisplayName("ReportAgeSex Dao Integration Tests")
@Tag("integration")
@Tag("dao")
@Transactional
public class ReportAgeSexDaoIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "994471";

    @Autowired
    private ReportAgeSexDao dao;
    @Autowired
    private DataSource dataSource;
    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final DateFormat dfm = new SimpleDateFormat("yyyyMMdd");

    /**
     * The report's INSERT uses a MariaDB function that H2 lacks. A real MariaDB server has its own.
     * H2 commits on such a statement, so it stays outside the test's transaction.
     */
    @BeforeTransaction
    void addDateFunction() throws Exception {
        onH2("CREATE ALIAS IF NOT EXISTS STR_TO_DATE FOR '" + ReportAgeSexDaoIntegrationTest.class.getName() + ".strToDate'");
    }

    @AfterTransaction
    void removeDateFunction() throws Exception {
        onH2("DROP ALIAS IF EXISTS STR_TO_DATE");
    }

    private void onH2(String ddl) throws Exception {
        try (Connection connection = dataSource.getConnection(); Statement statement = connection.createStatement()) {
            if ("H2".equals(connection.getMetaData().getDatabaseProductName())) {
                statement.execute(ddl);
            }
        }
    }

    @Test
    @Tag("read")
    @DisplayName("should return records matching the report date when finding before report date")
    void shouldReturnMatchingRecords_whenFindingBeforeReportDate() throws Exception {
        Date date1 = new Date(dfm.parse("20110101").getTime());
        Date date2 = new Date(dfm.parse("20100101").getTime());

        ReportAgeSex reportAgeSex1 = new ReportAgeSex();
        EntityDataGenerator.generateTestDataForModelClass(reportAgeSex1);
        reportAgeSex1.setReportDate(date1);
        dao.persist(reportAgeSex1);

        ReportAgeSex reportAgeSex2 = new ReportAgeSex();
        EntityDataGenerator.generateTestDataForModelClass(reportAgeSex2);
        reportAgeSex2.setReportDate(date2);
        dao.persist(reportAgeSex2);

        ReportAgeSex reportAgeSex3 = new ReportAgeSex();
        EntityDataGenerator.generateTestDataForModelClass(reportAgeSex3);
        reportAgeSex3.setReportDate(date1);
        dao.persist(reportAgeSex3);

        List<ReportAgeSex> expectedResult = Arrays.asList(reportAgeSex1, reportAgeSex3);
        List<ReportAgeSex> result = dao.findBeforeReportDate(date1);

        assertThat(result).hasSize(expectedResult.size());
        for (int i = 0; i < expectedResult.size(); i++) {
            assertThat(result.get(i)).isEqualTo(expectedResult.get(i));
        }
    }

    @Test
    @Tag("delete")
    @DisplayName("should remove all records for date when deleting all by date")
    void shouldRemoveAllRecords_whenDeletingAllByDate() throws Exception {
        Date date1 = new Date(dfm.parse("20110101").getTime());

        ReportAgeSex reportAgeSex1 = new ReportAgeSex();
        EntityDataGenerator.generateTestDataForModelClass(reportAgeSex1);
        reportAgeSex1.setReportDate(date1);
        dao.persist(reportAgeSex1);

        List<ReportAgeSex> expectedResult = Arrays.asList(reportAgeSex1);
        List<ReportAgeSex> result = dao.findBeforeReportDate(date1);

        assertThat(result).hasSize(expectedResult.size());
        for (int i = 0; i < expectedResult.size(); i++) {
            assertThat(result.get(i)).isEqualTo(expectedResult.get(i));
        }

        dao.deleteAllByDate(date1);

        List<ReportAgeSex> newResult = dao.findBeforeReportDate(date1);
        assertThat(newResult).isEmpty();
    }

    /**
     * The clinic's clock and the database's can show different days (a server on UTC in the
     * evening), so rows dated tomorrow can be left from an earlier run.
     */
    @Test
    @Tag("create")
    @DisplayName("should hold every patient once, at the clinic's date, however often the report is rebuilt")
    void shouldHoldEveryPatientOnce_whenRebuiltRepeatedly() throws Exception {
        int patient = patient("1990", "01", "01", "RO", "AC");
        LocalDate clinicDate = LocalDate.of(2024, 6, 30);
        ReportAgeSex leftOver = row(null, "AC", null);
        leftOver.setDemographicNo(patient);
        leftOver.setReportDate(java.sql.Date.valueOf(LocalDate.now().plusDays(1)));
        dao.persist(leftOver);

        dao.rebuild(clinicDate);
        dao.rebuild(clinicDate);

        entityManager.flush();
        entityManager.clear();
        List<ReportAgeSex> rows = entityManager.createQuery(
                "select x from ReportAgeSex x where x.demographicNo=:patient", ReportAgeSex.class)
                .setParameter("patient", patient).getResultList();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getReportDate()).hasToString("2024-06-30");
        assertThat(rows.get(0).getAge()).as("age on the clinic's date").isEqualTo(34);
    }

    @ParameterizedTest(name = "roster {0}, status {1}")
    @CsvSource(value = {"NULL, AC", "'', AC", "NR, AC", "NULL, NULL", "'', ''"}, nullValues = "NULL")
    @Tag("read")
    @DisplayName("should count a patient without roster status, patient status or date joined as not rostered")
    void shouldCountThePatient_whenOptionalFieldsAreEmpty(String roster, String status) {
        dao.persist(row(roster, status, null));

        assertThat(dao.count_reportagesex_noroster("RO", "%", PROVIDER, 0, 200, null, null)).isEqualTo(1);
        assertThat(dao.count_reportagesex("%", "%", PROVIDER, 0, 200, null, null)).isEqualTo(1);
        assertThat(dao.count_reportagesex("%", "M%", PROVIDER, 40, 44, null, null)).isEqualTo(1);
        assertThat(dao.count_reportagesex("RO", "%", PROVIDER, 0, 200, null, null)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"OP", "IN", "DE"})
    @Tag("read")
    @DisplayName("should leave out patients who are no longer active")
    void shouldLeaveOutThePatient_forAnInactiveStatus(String status) {
        dao.persist(row("RO", status, null));

        assertThat(dao.count_reportagesex("%", "%", PROVIDER, 0, 200, null, null)).isZero();
        assertThat(dao.count_reportagesex_noroster("NR", "%", PROVIDER, 0, 200, null, null)).isZero();
        assertThat(dao.countWithoutDateJoined("%", PROVIDER)).isZero();
    }

    @Test
    @Tag("read")
    @DisplayName("should apply only the date limits that were given, and count who has no date separately")
    void shouldApplyOnlyTheGivenLimits_forADateJoinedRange() {
        dao.persist(row("RO", "AC", "2020-05-01"));
        dao.persist(row("RO", "AC", "2024-05-01"));
        dao.persist(row("RO", "AC", null));
        dao.persist(row(null, "AC", null));
        dao.persist(row("NR", null, null));
        java.sql.Date limit = java.sql.Date.valueOf("2022-01-01");

        assertThat(dao.count_reportagesex("RO", "%", PROVIDER, 0, 200, limit, null)).isEqualTo(1);
        assertThat(dao.count_reportagesex("RO", "%", PROVIDER, 0, 200, null, limit)).isEqualTo(1);
        assertThat(dao.count_reportagesex("RO", "%", PROVIDER, 0, 200, null, null)).isEqualTo(3);
        assertThat(dao.countWithoutDateJoined("RO", PROVIDER)).isEqualTo(1);
        assertThat(dao.countNotRosteredWithoutDateJoined("RO", PROVIDER)).isEqualTo(2);
        assertThat(dao.countWithoutDateJoined("%", PROVIDER)).isEqualTo(3);
    }

    private static ReportAgeSex row(String roster, String status, String dateJoined) {
        ReportAgeSex row = new ReportAgeSex();
        row.setAge(42);
        row.setSex("M");
        row.setProviderNo(PROVIDER);
        row.setRoster(roster);
        row.setStatus(status);
        row.setDateJoined(dateJoined == null ? null : java.sql.Date.valueOf(dateJoined));
        return row;
    }

    private int patient(String year, String month, String day, String roster, String status) {
        Demographic patient = new Demographic();
        patient.setFirstName("FAKE-Age");
        patient.setLastName("FAKE-Report");
        patient.setSex("M");
        patient.setYearOfBirth(year);
        patient.setMonthOfBirth(month);
        patient.setDateOfBirth(day);
        patient.setProviderNo(PROVIDER);
        patient.setRosterStatus(roster);
        patient.setPatientStatus(status);
        entityManager.persist(patient);
        entityManager.flush();
        return patient.getDemographicNo();
    }

    /** Called by H2 for {@code STR_TO_DATE(text, '%Y-%m-%d')}. */
    public static java.sql.Date strToDate(String text, String format) {
        assertThat(format).isEqualTo("%Y-%m-%d");
        return text == null ? null : java.sql.Date.valueOf(text);
    }
}
