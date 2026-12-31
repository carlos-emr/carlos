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

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.appointment.dto.PatientAppointmentExportRow;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.BillingONCHeader1;
import io.github.carlos_emr.carlos.commn.model.BillingONItem;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link OscarAppointmentDao} search and complex query methods.
 *
 * <p>These tests cover methods that perform multi-entity joins (Appointment+Provider,
 * Appointment+Demographic), return {@code Object[]} arrays, or use complex time-range
 * overlap logic. Establishes a pre-Jakarta migration baseline for query behavior.</p>
 *
 * <p>Note: Native SQL methods ({@code listAppointmentsByPeriodProvider},
 * {@code listProviderAppointmentCounts}) require demographicExt tables not available in H2 test infrastructure and
 * are covered in the Write test file or skipped with documentation.</p>
 *
 * @since 2026-03-05
 * @see OscarAppointmentDao
 * @see OscarAppointmentDaoImpl
 * @see OscarAppointmentDaoFindIntegrationTest
 */
@DisplayName("OscarAppointmentDao Query Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("appointment")
@Transactional
public class OscarAppointmentDaoQueryIntegrationTest extends CarlosTestBase {

    @Autowired
    private OscarAppointmentDao oscarAppointmentDao;

    @Autowired
    private ScheduleDateDao scheduleDateDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private static final String PROVIDER_NO = "999001";
    private static final String PROVIDER_NO_2 = "999002";
    private static final int PROGRAM_ID = 10001;

    private Date today;
    private Date yesterday;
    private Date tomorrow;
    private Date lastWeek;
    private Date nextWeek;
    private Date time0900;
    private Date time1000;
    private Date time1100;
    private Date time1200;
    private Date time1300;
    private Date time1400;

    @BeforeEach
    void setUp() throws ParseException {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.MARCH, 4, 0, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        today = cal.getTime();

        cal.add(Calendar.DAY_OF_MONTH, -1);
        yesterday = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 1);
        tomorrow = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, -7);
        lastWeek = cal.getTime();

        cal.setTime(today);
        cal.add(Calendar.DAY_OF_MONTH, 7);
        nextWeek = cal.getTime();

        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss");
        time0900 = timeFmt.parse("09:00:00");
        time1000 = timeFmt.parse("10:00:00");
        time1100 = timeFmt.parse("11:00:00");
        time1200 = timeFmt.parse("12:00:00");
        time1300 = timeFmt.parse("13:00:00");
        time1400 = timeFmt.parse("14:00:00");
    }

    /**
     * Creates a test appointment with default fields populated.
     */
    private Appointment createTestAppointment(Date date, String providerNo, int demoNo, String status) {
        Appointment appt = new Appointment();
        appt.setAppointmentDate(date);
        appt.setProviderNo(providerNo);
        appt.setDemographicNo(demoNo);
        appt.setStatus(status);
        appt.setStartTime(time0900);
        appt.setEndTime(time1000);
        appt.setName("Test Patient");
        appt.setNotes("");
        appt.setReason("Follow-up");
        appt.setCreator("testuser");
        appt.setCreateDateTime(new Date());
        appt.setUpdateDateTime(new Date());
        appt.setProgramId(PROGRAM_ID);
        return appt;
    }

    @Test
    void shouldRespectLegacyDoNotBookBlocks_forSingleAndRecurringVisits() {
        Appointment block = createAndPersistWithTimes(today, PROVIDER_NO, 1, "A", time0900, time1000);
        block.setName("Do_Not_Book");
        block.setProgramId(57);
        entityManager.flush();
        Appointment visit = createTestAppointment(today, PROVIDER_NO, 2, "A");
        visit.setStartTime(time0900);
        visit.setEndTime(time1000);
        visit.setProgramId(0);
        assertThat(oscarAppointmentDao.search_appt(today, PROVIDER_NO, time0900, time1000, time0900, time1000,
                time0900, time1000, 0)).extracting(Appointment::getId).containsExactly(block.getId());
        assertThat(oscarAppointmentDao.findDoNotBookDates(visit, List.of(today))).hasSize(1);
    }

    @Test
    @Tag("read")
    @Tag("query")
    void shouldHonorCaseExactAndNullStatuses_whenFindingDoNotBookDates() {
        SimpleDateFormat dateFmt = new SimpleDateFormat("yyyy-MM-dd");
        Appointment nullBlock = createAndPersistWithTimes(today, PROVIDER_NO, 0, null, time0900, time1000);
        nullBlock.setName("Do_Not_Book");
        Appointment lowerCBlock = createAndPersistWithTimes(tomorrow, PROVIDER_NO, 0, "c", time0900, time1000);
        lowerCBlock.setName("Do_Not_Book");
        Appointment lowerDBlock = createAndPersistWithTimes(nextWeek, PROVIDER_NO, 0, "d", time0900, time1000);
        lowerDBlock.setName("Do_Not_Book");
        Appointment cancelledBlock = createAndPersistWithTimes(yesterday, PROVIDER_NO, 0, "CS", time0900, time1000);
        cancelledBlock.setName("Do_Not_Book");
        Appointment deletedBlock = createAndPersistWithTimes(lastWeek, PROVIDER_NO, 0, "D", time0900, time1000);
        deletedBlock.setName("Do_Not_Book");
        entityManager.flush();
        entityManager.clear();

        Appointment visit = createTestAppointment(today, PROVIDER_NO, 2, "A");
        visit.setStartTime(time0900);
        visit.setEndTime(time1000);
        visit.setProgramId(PROGRAM_ID);

        List<Date> blocked = oscarAppointmentDao.findDoNotBookDates(
                visit, List.of(today, tomorrow, nextWeek, yesterday, lastWeek));

        assertThat(blocked).extracting(dateFmt::format)
                .containsExactlyInAnyOrder(dateFmt.format(today), dateFmt.format(tomorrow), dateFmt.format(nextWeek));
    }

    @Test
    @Tag("read")
    @Tag("query")
    void shouldIncludeLowercaseDAndNullStatusAppointments_whileExcludingDeletedInDayView() {
        Appointment nullStatus = createAndPersistWithTimes(today, PROVIDER_NO, 110, null, time0900, time1000);
        Appointment lowerD = createAndPersistWithTimes(today, PROVIDER_NO, 111, "d", time1000, time1100);
        Appointment upperD = createAndPersistWithTimes(today, PROVIDER_NO, 112, "D", time1100, time1200);
        Appointment active = createAndPersistWithTimes(today, PROVIDER_NO, 113, "t", time1300, time1400);
        entityManager.flush();
        entityManager.clear();

        List<Appointment> dayView = oscarAppointmentDao.searchAppointmentDaySite(PROVIDER_NO, today, PROGRAM_ID, null);

        assertThat(dayView).extracting(Appointment::getId)
                .containsExactlyInAnyOrder(nullStatus.getId(), lowerD.getId(), active.getId())
                .doesNotContain(upperD.getId());
    }

    @Test
    @Tag("read")
    @Tag("query")
    void shouldMatchNullProgramIdAppointments_whenProgramsIsEnabled() {
        Appointment nullProgBlock = createAndPersistWithTimes(today, PROVIDER_NO, 120, "A", time0900, time1000);
        nullProgBlock.setName("Do_Not_Book");
        Appointment otherProg = createAndPersistWithTimes(today, PROVIDER_NO, 121, "A", time0900, time1000);
        otherProg.setName("Do_Not_Book");
        otherProg.setProgramId(99);
        entityManager.flush();
        entityManager.createQuery("UPDATE Appointment a SET a.programId = NULL WHERE a.id = :id")
                .setParameter("id", nullProgBlock.getId())
                .executeUpdate();
        entityManager.clear();

        Appointment template = createTestAppointment(today, PROVIDER_NO, 122, "A");
        template.setStartTime(time0900);
        template.setEndTime(time1000);
        template.setProgramId(0);

        io.github.carlos_emr.CarlosProperties props = org.mockito.Mockito.mock(io.github.carlos_emr.CarlosProperties.class);
        org.mockito.Mockito.when(props.isProgramsEnabled()).thenReturn(true);
        try (var mockedProps = org.mockito.Mockito.mockStatic(io.github.carlos_emr.CarlosProperties.class)) {
            mockedProps.when(io.github.carlos_emr.CarlosProperties::getInstance).thenReturn(props);

            assertThat(oscarAppointmentDao.findDoNotBookDates(template, List.of(today))).hasSize(1);
            assertThat(oscarAppointmentDao.search_appt(
                    today, PROVIDER_NO, time0900, time1000, time0900, time1000, time0900, time1000, null))
                    .extracting(Appointment::getId)
                    .containsExactly(nullProgBlock.getId());
            assertThat(oscarAppointmentDao.search_appt(
                    today, PROVIDER_NO, time0900, time1000, time0900, time1000, time0900, time1000, 99))
                    .extracting(Appointment::getId)
                    .containsExactly(otherProg.getId());
            assertThat(oscarAppointmentDao.searchAppointmentDaySite(PROVIDER_NO, today, null, null))
                    .extracting(Appointment::getId)
                    .containsExactly(nullProgBlock.getId());
            assertThat(oscarAppointmentDao.searchAppointmentDaySite(PROVIDER_NO, today, 99, null))
                    .extracting(Appointment::getId)
                    .containsExactly(otherProg.getId());
        }
    }

    @Test
    void shouldIgnoreDeletedBookings_butRetainCustomStatuses() {
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "D", time0900, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "d", time1100, time1200);
        entityManager.clear();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time0900, time1000)).isFalse();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1100, time1200)).isTrue();
    }

    @Test
    void shouldLockTheSameProviderForBothWriters_whenInsertingUnderTheScheduleLock() {
        createAndPersistProvider(PROVIDER_NO, "FAKE", "Provider");
        assertThat(scheduleDateDao.lockProviderForScheduleChange(PROVIDER_NO_2)).isFalse();
        assertThat(scheduleDateDao.lockProviderForScheduleChange(PROVIDER_NO)).isTrue();
        Appointment row = createTestAppointment(today, PROVIDER_NO, 1, "t");
        oscarAppointmentDao.persist(row);
        entityManager.flush();
        entityManager.clear();
        assertThat(oscarAppointmentDao.findDayForBooking(PROVIDER_NO, today))
                .extracting(Appointment::getId).containsExactly(row.getId());
    }

    @Test
    @Tag("read")
    @Tag("query")
    void shouldCountOverlappingBookingsOnly_whenCheckingAvailability() {
        Date lastMinute = java.sql.Time.valueOf("09:29:00");
        Date nextMinute = java.sql.Time.valueOf("09:30:00");
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "t", time0900, lastMinute);
        createAndPersistWithTimes(today, PROVIDER_NO_2, 1, "t", time0900, time1000);
        createAndPersistWithTimes(tomorrow, PROVIDER_NO, 1, "t", time0900, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "C", nextMinute, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "t", time1000, time1100);
        entityManager.clear();
        assertThat(oscarAppointmentDao.findDayForBooking(PROVIDER_NO, today))
                .hasSize(3).allMatch(row -> PROVIDER_NO.equals(row.getProviderNo()));
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, lastMinute, time1000)).isTrue();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time0900, time1100)).isTrue();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, nextMinute, time1000)).isFalse();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, nextMinute, time1100)).isTrue();
    }

    @Test
    @Tag("read")
    @Tag("query")
    void shouldCheckOnlyTheOccupiedPortionsOfEachDay_whenAVisitCrossesMidnight() {
        var overnight = createAndPersistWithTimes(today, PROVIDER_NO, 1, "t",
                java.sql.Time.valueOf("23:30:00"), java.sql.Time.valueOf("00:29:00"));
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "t", time0900, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO_2, 1, "t",
                java.sql.Time.valueOf("23:30:00"), java.sql.Time.valueOf("01:29:00"));
        entityManager.clear();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1100, time1200)).isFalse();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1300, java.sql.Time.valueOf("23:30:00"))).isFalse();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1300, java.sql.Time.valueOf("23:31:00"))).isTrue();
        var after = java.sql.Time.valueOf("00:30:00");
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, tomorrow, java.sql.Time.valueOf("00:29:00"), after)).isTrue();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, tomorrow, after, time1100)).isFalse();
        assertThat(oscarAppointmentDao.findDayForAvailability(PROVIDER_NO, tomorrow)).extracting(Appointment::getId)
                .containsExactly(overnight.getId());
        assertThat(oscarAppointmentDao.findDayForBooking(PROVIDER_NO, tomorrow)).extracting(Appointment::getId)
                .containsExactly(overnight.getId());
    }

    @Test
    @Tag("read")
    @Tag("query")
    void shouldIgnoreUppercaseCancelledAndNoShowStatuses_whenCheckingAvailability() {
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "CS", time0900, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "CV", time1100, time1200);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "c", time1300, time1400);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "N", time0900, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "NS", time0900, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "NV", time1100, time1200);
        entityManager.clear();

        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time0900, time1000)).isFalse();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1100, time1200)).isFalse();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1300, time1400)).isTrue();
    }

    @Test
    @Tag("read")
    @Tag("query")
    void shouldKeepUnclassifiedAndCustomBookings_whenCheckingAvailability() {
        createAndPersistWithTimes(today, PROVIDER_NO, 1, null, time0900, time1000);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "", time1100, time1200);
        createAndPersistWithTimes(today, PROVIDER_NO, 1, "cS", time1300, time1400);
        entityManager.clear();

        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time0900, time1000)).isTrue();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1100, time1200)).isTrue();
        assertThat(oscarAppointmentDao.hasBooking(PROVIDER_NO, today, time1300, time1400)).isTrue();
    }

    private Appointment createAndPersist(Date date, String providerNo, int demoNo, String status) {
        Appointment appt = createTestAppointment(date, providerNo, demoNo, status);
        entityManager.persist(appt);
        entityManager.flush();
        return appt;
    }

    private static Date time(String clock) {
        return java.sql.Time.valueOf(clock + ":00");
    }

    private Appointment createAndPersistWithTimes(Date date, String providerNo, int demoNo,
                                                   String status, Date startTime, Date endTime) {
        Appointment appt = createTestAppointment(date, providerNo, demoNo, status);
        appt.setStartTime(startTime);
        appt.setEndTime(endTime);
        entityManager.persist(appt);
        entityManager.flush();
        return appt;
    }

    /**
     * Creates and persists a Provider via HibernateTemplate (HBM-mapped entity).
     */
    private Provider createAndPersistProvider(String providerNo, String firstName, String lastName) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setFirstName(firstName);
        provider.setLastName(lastName);
        provider.setProviderType("doctor");
        provider.setSex("M");
        provider.setSpecialty("");
        provider.setStatus("1");
        hibernateTemplate.save(provider);
        hibernateTemplate.flush();
        return provider;
    }

    /**
     * Creates and persists a Demographic via HibernateTemplate (HBM-mapped entity).
     *
     * <p>Uses {@code hibernateTemplate.save()} instead of {@code demographicDao.save()}
     * because the DAO's save method uses {@code session.merge()}, which in Hibernate 7
     * does not populate the ID on the original entity instance for identity-generated
     * columns. Using hibernateTemplate.save() ensures the ID is assigned and available
     * on the returned entity.</p>
     */
    private Demographic createAndPersistDemographic(String firstName, String lastName,
                                                     String hcType, String hin) {
        Demographic demo = new Demographic();
        demo.setFirstName(firstName);
        demo.setLastName(lastName);
        demo.setPrefName("");
        demo.setHcType(hcType);
        demo.setHin(hin);
        demo.setPatientStatus("AC");
        demo.setProviderNo(PROVIDER_NO);
        demo.setYearOfBirth("1980");
        demo.setMonthOfBirth("01");
        demo.setDateOfBirth("15");
        demo.setSex("M");
        hibernateTemplate.save(demo);
        hibernateTemplate.flush();
        return demo;
    }

    // ========================================================================
    // search_appt (3-param: date range + provider)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#search_appt(Date, Date, String)}.
     */
    @Nested
    @DisplayName("search_appt (3-param)")
    @Tag("read")
    class SearchAppt3Param {

        @Test
        @DisplayName("should return appointments in date range for provider")
        void shouldReturnAppointments_whenInDateRangeForProvider() {
            // Given
            Appointment appt = createAndPersist(today, PROVIDER_NO, 100, "A");
            createAndPersist(today, PROVIDER_NO_2, 101, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.search_appt(yesterday, tomorrow, PROVIDER_NO);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(appt.getId());
            assertThat(result).allSatisfy(a -> assertThat(a.getProviderNo()).isEqualTo(PROVIDER_NO));
        }

        @Test
        @DisplayName("should return empty list when no appointments in range")
        void shouldReturnEmptyList_whenNoAppointmentsInRange() {
            // Given
            createAndPersist(today, PROVIDER_NO, 100, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.search_appt(lastWeek, yesterday, PROVIDER_NO);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should order results by date, startTime, endTime")
        void shouldOrderResults_byDateStartTimeEndTime() {
            // Given
            Appointment later = createAndPersistWithTimes(today, PROVIDER_NO, 100, "A", time1100, time1200);
            Appointment earlier = createAndPersistWithTimes(today, PROVIDER_NO, 101, "A", time0900, time1000);

            // When
            List<Appointment> result = oscarAppointmentDao.search_appt(yesterday, tomorrow, PROVIDER_NO);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
            int idxEarlier = -1;
            int idxLater = -1;
            for (int i = 0; i < result.size(); i++) {
                if (result.get(i).getId().equals(earlier.getId())) idxEarlier = i;
                if (result.get(i).getId().equals(later.getId())) idxLater = i;
            }
            assertThat(idxEarlier).isLessThan(idxLater);
        }
    }

    // ========================================================================
    // search_appt (9-param: overlap detection)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#search_appt(Date, String, Date, Date, Date, Date, Date, Date, Integer)}.
     * This method detects time-range overlaps for a provider on a given date.
     */
    @Nested
    @DisplayName("search_appt (9-param overlap)")
    @Tag("read")
    class SearchAppt9Param {

        @Test
        @DisplayName("should find overlapping appointment when start time is in range")
        void shouldFindOverlap_whenStartTimeIsInRange() {
            // Given - appointment from 09:00-10:00
            createAndPersistWithTimes(today, PROVIDER_NO, 100, "A", time0900, time1000);

            // When - search for overlap with 09:30-10:30 (startTime1=09:00, startTime2=10:00 covers it)
            List<Appointment> result = oscarAppointmentDao.search_appt(
                    today, PROVIDER_NO,
                    time0900, time1000,   // startTime range
                    time0900, time1000,   // endTime range
                    time0900, time1000,   // containing range
                    PROGRAM_ID);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            assertThat(result).allSatisfy(a -> {
                assertThat(a.getProviderNo()).isEqualTo(PROVIDER_NO);
                assertThat(a.getAppointmentDate()).isEqualTo(today);
            });
        }

        @Test
        @DisplayName("should exclude cancelled and deleted appointments")
        void shouldExcludeCancelledAndDeleted_whenSearchingOverlaps() {
            // Given
            Appointment cancelled = createAndPersistWithTimes(today, PROVIDER_NO, 100, "C", time0900, time1000);
            Appointment deleted = createAndPersistWithTimes(today, PROVIDER_NO, 101, "D", time0900, time1000);

            // When
            List<Appointment> result = oscarAppointmentDao.search_appt(
                    today, PROVIDER_NO,
                    time0900, time1000,
                    time0900, time1000,
                    time0900, time1000,
                    PROGRAM_ID);

            // Then
            assertThat(result).extracting(Appointment::getId)
                    .doesNotContain(cancelled.getId(), deleted.getId());
        }

        @Test
        @DisplayName("should return empty list when no overlaps exist")
        void shouldReturnEmptyList_whenNoOverlapsExist() {
            // Given - appointment at 09:00-10:00
            createAndPersistWithTimes(today, PROVIDER_NO, 100, "A", time0900, time1000);

            // When - search for 13:00-14:00 range (no overlap)
            List<Appointment> result = oscarAppointmentDao.search_appt(
                    today, PROVIDER_NO,
                    time1300, time1400,
                    time1300, time1400,
                    time1300, time1400,
                    PROGRAM_ID);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should find a visit that runs past midnight only in the hours it takes of each day")
        void shouldFindAVisitPastMidnight_inTheHoursItTakes() {
            Appointment overnight = createAndPersistWithTimes(today, PROVIDER_NO, 110, "A", time("16:30"), time("01:00"));
            createAndPersistWithTimes(today, PROVIDER_NO_2, 111, "A", time("16:30"), time("01:00"));
            createAndPersistWithTimes(today, PROVIDER_NO, 112, "C", time("16:30"), time("01:00"));
            entityManager.clear();

            assertThat(overlapping(today, "18:30", "18:44")).as("in its evening").containsExactly(overnight.getId());
            assertThat(overlapping(today, "16:15", "16:30")).as("at its start").containsExactly(overnight.getId());
            assertThat(overlapping(today, "23:50", "00:19")).as("both past midnight").containsExactly(overnight.getId());
            assertThat(overlapping(tomorrow, "00:30", "00:44")).as("in its morning").containsExactly(overnight.getId());
            assertThat(overlapping(tomorrow, "00:45", "01:14")).as("at its end").containsExactly(overnight.getId());
            assertThat(overlapping(today, "16:00", "16:29")).as("before it").isEmpty();
            assertThat(overlapping(today, "00:45", "01:14")).as("the morning of its own day").isEmpty();
            assertThat(overlapping(tomorrow, "01:01", "01:15")).as("after it").isEmpty();
            assertThat(overlapping(tomorrow, "18:30", "18:44")).as("the next evening").isEmpty();
            assertThat(overlapping(yesterday, "18:30", "18:44")).as("the evening before").isEmpty();
        }

        @Test
        @Tag("query")
        @DisplayName("should not find a visit of the day before that ended that day")
        void shouldIgnoreTheDayBefore_whenItsVisitsEndedThatDay() {
            createAndPersistWithTimes(yesterday, PROVIDER_NO, 113, "A", time0900, time1000);
            entityManager.clear();

            assertThat(overlapping(today, "09:00", "09:59")).isEmpty();
        }

        /** The visits that the booking form warns about for a new one from start through end. */
        private List<Integer> overlapping(Date date, String start, String end) {
            return oscarAppointmentDao.search_appt(date, PROVIDER_NO, time(start), time(end), time(start), time(end),
                    time(start), time(end), PROGRAM_ID).stream().map(Appointment::getId).toList();
        }

        @Test
        @Tag("query")
        @DisplayName("should preserve null and lowercase custom statuses while excluding C/CS/CV and uppercase D")
        void shouldPreserveNullAndLowercaseStatuses_whenSearchingOverlaps() {
            // Given
            Appointment nullStatus = createAndPersistWithTimes(today, PROVIDER_NO, 102, null, time0900, time1000);
            Appointment emptyStatus = createAndPersistWithTimes(today, PROVIDER_NO, 103, "", time0900, time1000);
            Appointment lowerD = createAndPersistWithTimes(today, PROVIDER_NO, 104, "d", time0900, time1000);
            Appointment lowerC = createAndPersistWithTimes(today, PROVIDER_NO, 105, "c", time0900, time1000);
            Appointment upperD = createAndPersistWithTimes(today, PROVIDER_NO, 106, "D", time0900, time1000);
            Appointment upperC = createAndPersistWithTimes(today, PROVIDER_NO, 107, "C", time0900, time1000);
            Appointment cancelledCS = createAndPersistWithTimes(today, PROVIDER_NO, 108, "CS", time0900, time1000);
            Appointment cancelledCV = createAndPersistWithTimes(today, PROVIDER_NO, 109, "CV", time0900, time1000);
            entityManager.clear();

            // When
            List<Appointment> result = oscarAppointmentDao.search_appt(
                    today, PROVIDER_NO,
                    time0900, time1000,
                    time0900, time1000,
                    time0900, time1000,
                    PROGRAM_ID);

            // Then
            assertThat(result).extracting(Appointment::getId)
                    .containsExactlyInAnyOrder(nullStatus.getId(), emptyStatus.getId(), lowerD.getId(), lowerC.getId())
                    .doesNotContain(upperD.getId(), upperC.getId(), cancelledCS.getId(), cancelledCV.getId());
        }
    }

    // ========================================================================
    // search_appt_future / search_appt_past (Object[] with Provider join)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#search_appt_future(Integer, Date, Date)}.
     * Returns {@code List<Object[]>} where each element is [Appointment, Provider].
     */
    @Nested
    @DisplayName("search_appt_future")
    @Tag("read")
    class SearchApptFuture {

        @Test
        @DisplayName("should return appointment-provider pairs for future date range")
        void shouldReturnPairs_whenFutureAppointmentsExist() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            createAndPersist(tomorrow, PROVIDER_NO, 100, "A");

            // When
            List<Object[]> result = oscarAppointmentDao.search_appt_future(100, today, nextWeek);

            // Then
            assertThat(result).isNotEmpty();
            Object[] row = result.get(0);
            assertThat(row).hasSize(2);
            assertThat(row[0]).isInstanceOf(Appointment.class);
            assertThat(row[1]).isInstanceOf(Provider.class);
        }

        @Test
        @DisplayName("should return empty list when no future appointments")
        void shouldReturnEmptyList_whenNoFutureAppointments() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            createAndPersist(yesterday, PROVIDER_NO, 100, "A");

            // When
            List<Object[]> result = oscarAppointmentDao.search_appt_future(100, today, nextWeek);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should order results by date descending then startTime descending")
        void shouldOrderByDateDesc_thenStartTimeDesc() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            createAndPersistWithTimes(tomorrow, PROVIDER_NO, 100, "A", time0900, time1000);
            createAndPersistWithTimes(tomorrow, PROVIDER_NO, 100, "A", time1100, time1200);

            // When
            List<Object[]> result = oscarAppointmentDao.search_appt_future(100, today, nextWeek);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
            Appointment first = (Appointment) result.get(0)[0];
            Appointment second = (Appointment) result.get(1)[0];
            assertThat(first.getStartTime()).isAfterOrEqualTo(second.getStartTime());
        }
    }

    /**
     * Tests for {@link OscarAppointmentDao#search_appt_past(Integer, Date, Date)}.
     * Returns {@code List<Object[]>} where each element is [Appointment, Provider].
     */
    @Nested
    @DisplayName("search_appt_past")
    @Tag("read")
    class SearchApptPast {

        @Test
        @DisplayName("should return appointment-provider pairs for past date range")
        void shouldReturnPairs_whenPastAppointmentsExist() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            Appointment appt = createAndPersist(yesterday, PROVIDER_NO, 200, "A");

            // When - past appointments: date < 'from' and date > 'to'
            List<Object[]> result = oscarAppointmentDao.search_appt_past(200, today, lastWeek);

            // Then
            assertThat(result).isNotEmpty();
            Object[] row = result.get(0);
            assertThat(row).hasSize(2);
            assertThat(row[0]).isInstanceOf(Appointment.class);
            assertThat(row[1]).isInstanceOf(Provider.class);
        }

        @Test
        @DisplayName("should return empty list when no past appointments in range")
        void shouldReturnEmptyList_whenNoPastAppointments() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");

            // When
            List<Object[]> result = oscarAppointmentDao.search_appt_past(200, today, lastWeek);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // search_appt_no
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#search_appt_no(String, Date, Date, Date, Date, String, Integer)}.
     * Returns a single Appointment matching exact criteria, or null.
     */
    @Nested
    @DisplayName("search_appt_no")
    @Tag("read")
    class SearchApptNo {

        @Test
        @DisplayName("should return appointment matching exact criteria")
        void shouldReturnAppointment_whenExactMatchExists() {
            // Given
            Date createDt = today; // MariaDB stores createdatetime to whole seconds.
            Appointment appt = createTestAppointment(today, PROVIDER_NO, 100, "A");
            appt.setStartTime(time0900);
            appt.setEndTime(time1000);
            appt.setCreateDateTime(createDt);
            appt.setCreator("testuser");
            entityManager.persist(appt);
            entityManager.flush();

            // When
            Appointment result = oscarAppointmentDao.search_appt_no(
                    PROVIDER_NO, today, time0900, time1000, createDt, "testuser", 100);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(appt.getId());
        }

        @Test
        @DisplayName("should return null when no exact match exists")
        void shouldReturnNull_whenNoMatchExists() {
            // When
            Appointment result = oscarAppointmentDao.search_appt_no(
                    PROVIDER_NO, today, time0900, time1000, new Date(), "nobody", 99999);

            // Then
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("should return most recent appointment when multiple match")
        void shouldReturnMostRecent_whenMultipleMatch() {
            // Given - two appointments with same criteria but different IDs
            Date createDt = today; // MariaDB stores createdatetime to whole seconds.
            Appointment first = createTestAppointment(today, PROVIDER_NO, 100, "A");
            first.setCreateDateTime(createDt);
            first.setCreator("testuser");
            entityManager.persist(first);
            entityManager.flush();

            Appointment second = createTestAppointment(today, PROVIDER_NO, 100, "A");
            second.setCreateDateTime(createDt);
            second.setCreator("testuser");
            entityManager.persist(second);
            entityManager.flush();

            // When
            Appointment result = oscarAppointmentDao.search_appt_no(
                    PROVIDER_NO, today, time0900, time1000, createDt, "testuser", 100);

            // Then - should return the one with the highest ID (order by id desc, maxResults 1)
            assertThat(result).isNotNull();
            assertThat(result.getId()).isEqualTo(second.getId());
        }
    }

    // ========================================================================
    // search_appt_data1 (Object[] with Provider join)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#search_appt_data1(String, Date, Date, Date, Date, String, Integer)}.
     * Returns {@code List<Object[]>} where each element is [Provider, Appointment].
     */
    @Nested
    @DisplayName("search_appt_data1")
    @Tag("read")
    class SearchApptData1 {

        @Test
        @DisplayName("should return provider-appointment pair for matching criteria")
        void shouldReturnPair_whenMatchingCriteriaExist() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            Date createDt = today; // MariaDB stores createdatetime to whole seconds.
            Appointment appt = createTestAppointment(today, PROVIDER_NO, 100, "A");
            appt.setCreateDateTime(createDt);
            appt.setCreator("testuser");
            entityManager.persist(appt);
            entityManager.flush();

            // When
            List<Object[]> result = oscarAppointmentDao.search_appt_data1(
                    PROVIDER_NO, today, time0900, time1000, createDt, "testuser", 100);

            // Then
            assertThat(result).isNotEmpty();
            Object[] row = result.get(0);
            assertThat(row).hasSize(2);
            assertThat(row[0]).isInstanceOf(Appointment.class);
            assertThat(row[1]).isInstanceOf(Provider.class);
        }

        @Test
        @DisplayName("should return empty list when no match")
        void shouldReturnEmptyList_whenNoMatch() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");

            // When
            List<Object[]> result = oscarAppointmentDao.search_appt_data1(
                    PROVIDER_NO, today, time0900, time1000, new Date(), "nobody", 99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // export_appt (Object[] with Provider join)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#export_appt(Integer)}.
     * Returns {@code List<Object[]>} where each element is [Appointment, Provider].
     */
    @Nested
    @DisplayName("export_appt")
    @Tag("read")
    class ExportAppt {

        @Test
        @DisplayName("should return appointment-provider pairs for demographic")
        void shouldReturnPairs_whenAppointmentsExistForDemographic() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            Appointment appt = createAndPersist(today, PROVIDER_NO, 300, "A");

            // When
            List<Object[]> result = oscarAppointmentDao.export_appt(300);

            // Then
            assertThat(result).isNotEmpty();
            Object[] row = result.get(0);
            assertThat(row).hasSize(2);
            assertThat(row[0]).isInstanceOf(Appointment.class);
            assertThat(row[1]).isInstanceOf(Provider.class);
        }

        @Test
        @DisplayName("should return empty list when no appointments for demographic")
        void shouldReturnEmptyList_whenNoAppointmentsForDemographic() {
            // When
            List<Object[]> result = oscarAppointmentDao.export_appt(99999);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should return multiple pairs when demographic has multiple appointments")
        void shouldReturnMultiplePairs_whenMultipleAppointmentsExist() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            createAndPersist(today, PROVIDER_NO, 300, "A");
            createAndPersist(yesterday, PROVIDER_NO, 300, "A");

            // When
            List<Object[]> result = oscarAppointmentDao.export_appt(300);

            // Then
            assertThat(result).hasSize(2);
        }
    }

    // ========================================================================
    // findOverlapping (group appointment page)
    // ========================================================================

    @Nested
    @DisplayName("findOverlapping")
    @Tag("read")
    class FindOverlapping {

        @Test
        @DisplayName("should list every booking sharing a minute with the group slot, by provider and start")
        void shouldListAllOverlaps_whenBookingsPartlyOrFullyCoverTheSlot() {
            Appointment later = createAndPersistWithTimes(today, PROVIDER_NO_2, 101, "A", time("09:05"), time("09:19"));
            Appointment inside = createAndPersistWithTimes(today, PROVIDER_NO_2, 102, "A", time("09:02"), time("09:09"));
            Appointment earlier = createAndPersistWithTimes(today, PROVIDER_NO_2, 103, "A", time("08:50"), time("09:05"));
            Appointment exact = createAndPersistWithTimes(today, PROVIDER_NO, 104, "A", time0900, time("09:14"));
            Appointment around = createAndPersistWithTimes(today, PROVIDER_NO, 105, "A", time("08:30"), time("09:59"));
            createAndPersistWithTimes(today, PROVIDER_NO, 106, "A", time("08:45"), time("08:59"));
            createAndPersistWithTimes(today, PROVIDER_NO, 107, "A", time("09:15"), time("09:29"));
            createAndPersistWithTimes(tomorrow, PROVIDER_NO, 108, "A", time0900, time("09:14"));

            assertThat(oscarAppointmentDao.findOverlapping(today, time0900, time("09:14")))
                    .extracting(Appointment::getId)
                    .containsExactly(around.getId(), exact.getId(), earlier.getId(), inside.getId(), later.getId());
        }

        @Test
        @DisplayName("should include both boundary minutes and keep cancelled bookings visible")
        void shouldIncludeCancelledBookings_whenOnlyOneMinuteOverlaps() {
            Appointment first = createAndPersistWithTimes(today, PROVIDER_NO, 100, "C", time("08:45"), time0900);
            Appointment last = createAndPersistWithTimes(today, PROVIDER_NO, 101, "A", time("09:14"), time("09:29"));

            assertThat(oscarAppointmentDao.findOverlapping(today, time0900, time("09:14")))
                    .extracting(Appointment::getId).containsExactly(first.getId(), last.getId());
        }

        @Test
        @DisplayName("should show an overnight booking for the remaining minutes of its start day")
        void shouldShowOvernightBooking_whenSlotFallsAfterItsStart() {
            Appointment overnight = createAndPersistWithTimes(today, PROVIDER_NO, 100, "A", time("16:30"), time("01:00"));

            assertThat(oscarAppointmentDao.findOverlapping(today, time("18:30"), time("18:44")))
                    .extracting(Appointment::getId).containsExactly(overnight.getId());
            assertThat(oscarAppointmentDao.findOverlapping(today, time0900, time1000)).isEmpty();
        }
    }

    // ========================================================================
    // search_group_day_appt (MyGroup join)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#search_group_day_appt(String, Integer, Date)}.
     * Joins Appointment with MyGroup on providerNo.
     */
    @Nested
    @DisplayName("search_group_day_appt")
    @Tag("read")
    class SearchGroupDayAppt {

        @Test
        @DisplayName("should return appointments for provider in group on date")
        void shouldReturnAppointments_whenProviderInGroupHasAppointments() {
            // Given - create MyGroup linking provider to group
            MyGroupPrimaryKey pk = new MyGroupPrimaryKey("GRP1", PROVIDER_NO);
            MyGroup group = new MyGroup();
            group.setId(pk);
            group.setLastName("Smith");
            group.setFirstName("John");
            entityManager.persist(group);

            Appointment appt = createAndPersist(today, PROVIDER_NO, 100, "A");
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.search_group_day_appt("GRP1", 100, today);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(appt.getId());
        }

        @Test
        @DisplayName("should exclude cancelled appointments")
        void shouldExcludeCancelled_whenSearchingGroupAppts() {
            // Given
            MyGroupPrimaryKey pk = new MyGroupPrimaryKey("GRP1", PROVIDER_NO);
            MyGroup group = new MyGroup();
            group.setId(pk);
            group.setLastName("Smith");
            group.setFirstName("John");
            entityManager.persist(group);

            Appointment cancelled = createAndPersist(today, PROVIDER_NO, 100, "C");
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.search_group_day_appt("GRP1", 100, today);

            // Then
            assertThat(result).extracting(Appointment::getId).doesNotContain(cancelled.getId());
        }

        @Test
        @DisplayName("should return empty list when provider not in group")
        void shouldReturnEmptyList_whenProviderNotInGroup() {
            // Given - appointment exists but provider not in group "GRP2"
            createAndPersist(today, PROVIDER_NO, 100, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.search_group_day_appt("GRP2", 100, today);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // search_unbill_history_daterange
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#search_unbill_history_daterange(String, Date, Date)}
     * and its include-flag overload. Finds appointments that still need billing (status not
     * starting with 'B', and by default not 'C' Cancelled or 'N' No-Show) for a provider in a
     * date range (issue #3960).
     *
     * <p>Case sensitivity of the status prefixes (lowercase {@code c} "Customized 3" must stay
     * listed) depends on the production {@code utf8mb4_bin} collation of {@code appointment.status},
     * which H2's MySQL mode does not model; it is asserted against MariaDB by
     * {@code scripts/billing-unbilled-report-playwright-checks.js}.</p>
     */
    @Nested
    @DisplayName("search_unbill_history_daterange")
    @Tag("read")
    class SearchUnbillHistoryDateRange {

        @Test
        @DisplayName("should keep provider and inclusive date boundaries with every include combination")
        void shouldKeepProviderAndDateScope_whenIncludeFlagsChange() {
            // Given
            Appointment first = createAndPersist(yesterday, PROVIDER_NO, 100, "t");
            Appointment last = createAndPersist(tomorrow, PROVIDER_NO, 101, "t");
            Appointment outside = createAndPersist(lastWeek, PROVIDER_NO, 102, "t");
            Appointment other = createAndPersist(today, "other-provider", 103, "t");
            // When / Then
            for (boolean noShow : new boolean[]{false, true}) {
                for (boolean cancelled : new boolean[]{false, true}) {
                    assertThat(oscarAppointmentDao.findUnbilledAppointments(
                            PROVIDER_NO, yesterday, tomorrow, noShow, cancelled))
                            .extracting(Appointment::getId).contains(first.getId(), last.getId())
                            .doesNotContain(outside.getId(), other.getId());
                }
            }
        }

        @Test
        @DisplayName("should return unbilled appointments in date range")
        void shouldReturnUnbilled_whenInDateRange() {
            // Given
            Appointment unbilled = createAndPersist(today, PROVIDER_NO, 100, "A");
            Appointment billed = createAndPersist(today, PROVIDER_NO, 101, "B");

            // When
            List<Appointment> result = oscarAppointmentDao.search_unbill_history_daterange(
                    PROVIDER_NO, yesterday, tomorrow);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(unbilled.getId());
            assertThat(result).extracting(Appointment::getId).doesNotContain(billed.getId());
        }

        @Test
        @DisplayName("should exclude appointments with demographicNo of 0")
        void shouldExcludeZeroDemographic_whenSearching() {
            // Given
            Appointment zeroDemoAppt = createAndPersist(today, PROVIDER_NO, 0, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.search_unbill_history_daterange(
                    PROVIDER_NO, yesterday, tomorrow);

            // Then
            assertThat(result).extracting(Appointment::getId).doesNotContain(zeroDemoAppt.getId());
        }

        @Test
        @DisplayName("should order results by date descending then startTime descending")
        void shouldOrderResults_byDateDescThenStartTimeDesc() {
            // Given
            Appointment older = createAndPersist(yesterday, PROVIDER_NO, 100, "A");
            Appointment newer = createAndPersist(today, PROVIDER_NO, 101, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.search_unbill_history_daterange(
                    PROVIDER_NO, lastWeek, tomorrow);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
            assertThat(result.get(0).getId()).isEqualTo(newer.getId());
            assertThat(result.get(1).getId()).isEqualTo(older.getId());
        }

        @Test
        @DisplayName("should exclude cancelled and no-show appointments by default")
        void shouldExcludeCancelledAndNoShow_byDefault() {
            // Given
            Appointment pending = createAndPersist(today, PROVIDER_NO, 100, "t");
            Appointment cancelled = createAndPersist(today, PROVIDER_NO, 101, "C");
            Appointment cancelledSigned = createAndPersist(today, PROVIDER_NO, 102, "CS");
            Appointment noShow = createAndPersist(today, PROVIDER_NO, 103, "N");
            Appointment noShowVerified = createAndPersist(today, PROVIDER_NO, 104, "NV");

            // When
            List<Appointment> result = oscarAppointmentDao.search_unbill_history_daterange(
                    PROVIDER_NO, yesterday, tomorrow);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(pending.getId())
                    .doesNotContain(cancelled.getId(), cancelledSigned.getId(),
                            noShow.getId(), noShowVerified.getId());
        }

        @Test
        @DisplayName("should match the three-argument form when both include flags are false")
        void shouldMatchDefaultOverload_whenIncludeFlagsFalse() {
            // Given
            createAndPersist(today, PROVIDER_NO, 100, "H");
            createAndPersist(today, PROVIDER_NO, 101, "C");
            createAndPersist(today, PROVIDER_NO, 102, "N");
            createAndPersist(today, PROVIDER_NO, 103, "B");

            // When
            List<Appointment> defaults = oscarAppointmentDao.search_unbill_history_daterange(
                    PROVIDER_NO, yesterday, tomorrow);
            List<Appointment> explicit = oscarAppointmentDao.findUnbilledAppointments(
                    PROVIDER_NO, yesterday, tomorrow, false, false);

            // Then
            assertThat(explicit).extracting(Appointment::getId)
                    .containsExactlyElementsOf(defaults.stream().map(Appointment::getId).toList());
        }

        @Test
        @DisplayName("should include no-show appointments only when requested")
        void shouldIncludeNoShowOnly_whenNoShowFlagSet() {
            // Given
            Appointment noShow = createAndPersist(today, PROVIDER_NO, 100, "N");
            Appointment cancelled = createAndPersist(today, PROVIDER_NO, 101, "C");
            Appointment billed = createAndPersist(today, PROVIDER_NO, 102, "B");

            // When
            List<Appointment> result = oscarAppointmentDao.findUnbilledAppointments(
                    PROVIDER_NO, yesterday, tomorrow, true, false);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(noShow.getId())
                    .doesNotContain(cancelled.getId(), billed.getId());
        }

        @Test
        @DisplayName("should include cancelled appointments only when requested")
        void shouldIncludeCancelledOnly_whenCancelledFlagSet() {
            // Given
            Appointment noShow = createAndPersist(today, PROVIDER_NO, 100, "N");
            Appointment cancelled = createAndPersist(today, PROVIDER_NO, 101, "C");
            Appointment billed = createAndPersist(today, PROVIDER_NO, 102, "B");

            // When
            List<Appointment> result = oscarAppointmentDao.findUnbilledAppointments(
                    PROVIDER_NO, yesterday, tomorrow, false, true);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(cancelled.getId())
                    .doesNotContain(noShow.getId(), billed.getId());
        }

        @Test
        @DisplayName("should still exclude billed appointments when both include flags are set")
        void shouldExcludeBilled_whenBothIncludeFlagsSet() {
            // Given
            Appointment noShow = createAndPersist(today, PROVIDER_NO, 100, "N");
            Appointment cancelled = createAndPersist(today, PROVIDER_NO, 101, "C");
            Appointment billed = createAndPersist(today, PROVIDER_NO, 102, "B");
            Appointment zeroDemo = createAndPersist(today, PROVIDER_NO, 0, "N");

            // When
            List<Appointment> result = oscarAppointmentDao.findUnbilledAppointments(
                    PROVIDER_NO, yesterday, tomorrow, true, true);

            // Then
            assertThat(result).extracting(Appointment::getId)
                    .contains(noShow.getId(), cancelled.getId())
                    .doesNotContain(billed.getId(), zeroDemo.getId());
        }
    }

    // ========================================================================
    // findAppointments (Object[] with Demographic join, Ontario HIN filter)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#findAppointments(Date, Date)}.
     * Joins Appointment with Demographic, filters by Ontario HIN, groups by DemographicNo.
     */
    @Nested
    @DisplayName("findAppointments")
    @Tag("read")
    class FindAppointments {

        @Test
        @DisplayName("should return appointment-demographic pairs for Ontario patients")
        void shouldReturnPairs_whenOntarioPatientHasAppointments() {
            // Given
            Demographic demo = createAndPersistDemographic("Jane", "Doe", "ON", "1234567890");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");

            // When
            List<Object[]> result = oscarAppointmentDao.findAppointments(yesterday, tomorrow);

            // Then
            assertThat(result).isNotEmpty();
            Object[] row = result.get(0);
            assertThat(row).hasSize(2);
            assertThat(row[0]).isInstanceOf(Appointment.class);
            assertThat(row[1]).isInstanceOf(Demographic.class);
        }

        @Test
        @DisplayName("should also match HcType ONTARIO (uppercase)")
        void shouldMatchHcTypeOntario_whenUppercase() {
            // Given
            Demographic demo = createAndPersistDemographic("Jane", "Doe", "ONTARIO", "2345678901");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");

            // When
            List<Object[]> result = oscarAppointmentDao.findAppointments(yesterday, tomorrow);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            // Verify the result contains an Appointment-Demographic pair for the ONTARIO patient
            assertThat(result).anySatisfy(row -> {
                assertThat(row[1]).isInstanceOf(Demographic.class);
                assertThat(((Demographic) row[1]).getHcType()).isEqualTo("ONTARIO");
            });
        }

        @Test
        @DisplayName("should exclude patients with empty HIN")
        void shouldExclude_whenHinIsEmpty() {
            // Given
            Demographic demo = createAndPersistDemographic("Jane", "Doe", "ON", "");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");

            // When
            List<Object[]> result = oscarAppointmentDao.findAppointments(yesterday, tomorrow);

            // Then - should not include this patient
            assertThat(result).noneMatch(row -> {
                Demographic d = (Demographic) row[1];
                return d.getDemographicNo().equals(demo.getDemographicNo());
            });
        }

        @Test
        @DisplayName("should exclude non-Ontario patients")
        void shouldExclude_whenNotOntarioHcType() {
            // Given
            Demographic demo = createAndPersistDemographic("Jane", "Doe", "BC", "3456789012");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");

            // When
            List<Object[]> result = oscarAppointmentDao.findAppointments(yesterday, tomorrow);

            // Then
            assertThat(result).noneMatch(row -> {
                Demographic d = (Demographic) row[1];
                return d.getDemographicNo().equals(demo.getDemographicNo());
            });
        }
    }

    // ========================================================================
    // findPatientAppointments (Object[] with Demographic + Provider join)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#findPatientAppointments(String, Date, Date)}.
     * Joins Appointment with Demographic and Provider.
     */
    @Nested
    @DisplayName("findPatientAppointments")
    @Tag("read")
    class FindPatientAppointments {

        @Test
        @DisplayName("should return demographic-appointment-provider triples")
        void shouldReturnTriples_whenAppointmentsExist() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            Demographic demo = createAndPersistDemographic("Jane", "Doe", "ON", "4567890123");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");

            // When
            List<Object[]> result = oscarAppointmentDao.findPatientAppointments(PROVIDER_NO, yesterday, tomorrow);

            // Then
            assertThat(result).isNotEmpty();
            Object[] row = result.get(0);
            assertThat(row).hasSize(3);
            assertThat(row[0]).isInstanceOf(Demographic.class);
            assertThat(row[1]).isInstanceOf(Appointment.class);
            assertThat(row[2]).isInstanceOf(Provider.class);
        }

        @Test
        @DisplayName("should stream scalar export projections")
        void shouldStreamProjection_whenAppointmentsExist() {
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            Demographic demo = createAndPersistDemographic("Jane", "Doe", "ON", "4567890123");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");
            List<PatientAppointmentExportRow> streamedRows = new java.util.ArrayList<>();

            oscarAppointmentDao.streamPatientAppointments(
                    PROVIDER_NO, yesterday, tomorrow, streamedRows::add);

            assertThat(streamedRows).isNotEmpty();
            PatientAppointmentExportRow row = streamedRows.get(0);
            assertThat(row.patientFirstName()).isEqualTo("Jane");
            assertThat(row.patientLastName()).isEqualTo("Doe");
            assertThat(row.providerFirstName()).isEqualTo("John");
            assertThat(row.providerLastName()).isEqualTo("Smith");
        }

        @Test
        @DisplayName("should return all providers when providerNo is null")
        void shouldReturnAllProviders_whenProviderNoIsNull() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            createAndPersistProvider(PROVIDER_NO_2, "Jane", "Doe");
            Demographic demo = createAndPersistDemographic("Patient", "One", "ON", "5678901234");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");
            createAndPersist(today, PROVIDER_NO_2, demo.getDemographicNo(), "A");

            // When
            List<Object[]> result = oscarAppointmentDao.findPatientAppointments(null, yesterday, tomorrow);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should return all when date range is null")
        void shouldReturnAll_whenDateRangeIsNull() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            Demographic demo = createAndPersistDemographic("Patient", "Two", "ON", "6789012345");
            createAndPersist(today, PROVIDER_NO, demo.getDemographicNo(), "A");

            // When
            List<Object[]> result = oscarAppointmentDao.findPatientAppointments(PROVIDER_NO, null, null);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            Object[] row = result.get(0);
            assertThat(row).hasSize(3);
            assertThat(row[0]).isInstanceOf(Demographic.class);
            assertThat(row[1]).isInstanceOf(Appointment.class);
            assertThat(row[2]).isInstanceOf(Provider.class);
        }

        @Test
        @DisplayName("should return empty list when no matching appointments")
        void shouldReturnEmptyList_whenNoMatches() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");

            // When
            List<Object[]> result = oscarAppointmentDao.findPatientAppointments(PROVIDER_NO, yesterday, tomorrow);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findAppointmentAndProviderByAppointmentNo (Object[] join)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#findAppointmentAndProviderByAppointmentNo(Integer)}.
     * Returns {@code List<Object[]>} where each element is [Appointment, Provider].
     */
    @Nested
    @DisplayName("findAppointmentAndProviderByAppointmentNo")
    @Tag("read")
    class FindAppointmentAndProviderByNo {

        @Test
        @DisplayName("should return appointment-provider pair for valid appointment")
        void shouldReturnPair_whenAppointmentExists() {
            // Given
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            Appointment appt = createAndPersist(today, PROVIDER_NO, 100, "A");

            // When
            List<io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow> result =
                    oscarAppointmentDao.findAppointmentAndProviderByAppointmentNo(appt.getId());

            // Then
            assertThat(result).hasSize(1);
            io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow row = result.get(0);
            // After projection: row carries only the location, appointment providerNo,
            // and provider OHIP no — the legacy Object[] of (Appointment, Provider) entities
            // was dropped to avoid lazy-init leakage.
            assertThat(row.appointmentProviderNo()).isEqualTo(PROVIDER_NO);
        }

        @Test
        @DisplayName("should return empty list for non-existent appointment")
        void shouldReturnEmptyList_whenAppointmentDoesNotExist() {
            // When
            List<io.github.carlos_emr.carlos.commn.dao.projection.AppointmentProviderRow> result =
                    oscarAppointmentDao.findAppointmentAndProviderByAppointmentNo(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getAllDemographicNoSince (List<Integer> return)
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#getAllDemographicNoSince(Date, java.util.List)}.
     * Returns distinct demographic numbers updated since a given date for specified programs.
     *
     * <p>Note: This method uses program_id in HQL which may behave as a column reference.
     * The method constructs a comma-separated string of program IDs passed as a single
     * parameter, which is a pattern that may behave differently in Hibernate 6.</p>
     */
    @Nested
    @DisplayName("getAllDemographicNoSince")
    @Tag("read")
    class GetAllDemographicNoSince {

        @Test
        @DisplayName("should bind program IDs as a collection")
        void shouldBindProgramIds_asCollection() {
            Date cutoff = new Date(System.currentTimeMillis() - 60_000);

            Appointment programOneAppointment = createTestAppointment(today, PROVIDER_NO, 54321, "A");
            programOneAppointment.setProgramId(PROGRAM_ID);
            entityManager.persist(programOneAppointment);

            Appointment programTwoAppointment = createTestAppointment(today, PROVIDER_NO, 54322, "A");
            programTwoAppointment.setProgramId(PROGRAM_ID + 1);
            entityManager.persist(programTwoAppointment);

            Appointment otherProgramAppointment = createTestAppointment(today, PROVIDER_NO, 54323, "A");
            otherProgramAppointment.setProgramId(PROGRAM_ID + 2);
            entityManager.persist(otherProgramAppointment);

            entityManager.flush();
            entityManager.clear();

            Program programOne = new Program();
            programOne.setId(PROGRAM_ID);
            Program programTwo = new Program();
            programTwo.setId(PROGRAM_ID + 1);

            List<Integer> result = oscarAppointmentDao.getAllDemographicNoSince(cutoff, List.of(programOne, programTwo));

            assertThat(result).contains(54321, 54322);
            assertThat(result).doesNotContain(54323);
        }

        @Test
        @DisplayName("should return empty list when programs are empty")
        void shouldReturnEmptyList_whenProgramsAreEmpty() {
            List<Integer> result = oscarAppointmentDao.getAllDemographicNoSince(new Date(), List.of());

            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findDemoAppointmentToday / findDemoAppointmentsToday
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#findDemoAppointmentToday(Integer)}.
     * Uses DATE(NOW()) which is database-function dependent.
     *
     * <p>Note: Uses {@code DATE(NOW())} in JPQL which may not work consistently
     * across H2 and MySQL. The test documents this behavior for the migration.</p>
     */
    @Nested
    @DisplayName("findDemoAppointmentToday")
    @Tag("read")
    class FindDemoAppointmentToday {

        @Test
        @DisplayName("should return null when no appointment exists today")
        void shouldReturnNull_whenNoAppointmentToday() {
            // When
            try (LogCapture capture = LogCapture.forLogger(OscarAppointmentDaoImpl.class)) {
                Appointment result = oscarAppointmentDao.findDemoAppointmentToday(99999);

                // Then: absence is routine and must not disclose the searched patient.
                assertThat(result).isNull();
                assertThat(capture.events()).isEmpty();
            }
        }

        @Test
        @DisplayName("should return earliest appointment when multiple appointments exist today")
        void shouldReturnEarliestAppointment_whenMultipleAppointmentsToday() {
            // Given
            Calendar cal = Calendar.getInstance();
            cal.set(Calendar.HOUR_OF_DAY, 0);
            cal.set(Calendar.MINUTE, 0);
            cal.set(Calendar.SECOND, 0);
            cal.set(Calendar.MILLISECOND, 0);
            Date currentDate = cal.getTime();

            Appointment later = createAndPersistWithTimes(currentDate, PROVIDER_NO, 12345, "A", time1100, time1200);
            Appointment earlier = createAndPersistWithTimes(currentDate, PROVIDER_NO, 12345, "A", time0900, time1000);
            entityManager.clear();

            // When
            try (LogCapture capture = LogCapture.forLogger(OscarAppointmentDaoImpl.class)) {
                Appointment result = oscarAppointmentDao.findDemoAppointmentToday(12345);

                // Then: preserve selection and useful diagnostics without patient data or exceptions.
                assertThat(result).isNotNull();
                assertThat(result.getId()).isEqualTo(earlier.getId());
                assertThat(result.getId()).isNotEqualTo(later.getId());
                assertThat(capture.messages()).containsExactly(
                        "Multiple appointments found today; returning earliest appointment");
                assertThat(capture.events()).allSatisfy(event -> {
                    assertThat(event.getThrown()).isNull();
                    assertThat(event.getMessage().getParameters()).isNullOrEmpty();
                });
            }
        }
    }

    /**
     * Tests for {@link OscarAppointmentDao#findDemoAppointmentsToday(Integer)}.
     * Uses DATE(NOW()) which is database-function dependent.
     */
    @Nested
    @DisplayName("findDemoAppointmentsToday")
    @Tag("read")
    class FindDemoAppointmentsToday {

        @Test
        @DisplayName("should return empty list when no appointments exist today")
        void shouldReturnEmptyList_whenNoAppointmentsToday() {
            // When
            List<Appointment> result = oscarAppointmentDao.findDemoAppointmentsToday(99999);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // Native SQL methods - documented but not executable in H2
    // ========================================================================

    /**
     * Tests for native SQL methods that require tables not in H2 test infrastructure.
     *
     * <p>The following methods use native SQL with complex joins across tables
     * not available in the test database (demographicExt with subqueries). These
     * are documented here for completeness but would need the demographic extension
     * table to be added to the test infrastructure before they can be integration-tested:</p>
     *
     * <ul>
     *   <li>{@code listAppointmentsByPeriodProvider} - joins appointment, demographic,
     *       demographicExt with complex subqueries</li>
     *   <li>{@code listProviderAppointmentCounts} - joins appointment, provider with
     *       GROUP BY and COUNT</li>
     * </ul>
     */
    @Nested
    @DisplayName("Native SQL methods (infrastructure-limited)")
    class NativeSqlMethods {

        @Test
        @DisplayName("listProviderAppointmentCounts should execute without error")
        void shouldExecuteListProviderAppointmentCounts_withoutError() {
            // Given - create a provider with status=1 (active) and an appointment
            createAndPersistProvider(PROVIDER_NO, "John", "Smith");
            createAndPersist(today, PROVIDER_NO, 100, "A");

            // When/Then - native SQL against appointment + provider tables
            // This method only needs the appointment and provider tables
            List<Object[]> result = oscarAppointmentDao.listProviderAppointmentCounts(yesterday, tomorrow);
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            Object[] row = result.get(0);
            // Verify the result structure: provider_no, first_name, last_name, count
            assertThat(row.length).isGreaterThanOrEqualTo(4);
            assertThat(row[0]).isEqualTo(PROVIDER_NO);
            assertThat(row[1]).isEqualTo("John");
            assertThat(row[2]).isEqualTo("Smith");
        }

        /** The visit half of the continuity report: a deleted bill or bill line shows no service code. */
        @Test
        void shouldListTheVisitsOfLiveBillLinesOnly_forTheContinuityReport() {
            createAndPersistProvider(PROVIDER_NO, "FAKE-Jane", "FAKE-Doctor");
            Integer patient = createAndPersistDemographic("FAKE-Pat", "FAKE-Patient", "ON", "").getDemographicNo();
            billVisit(patient, "D", "A001A", "O");
            billVisit(patient, "O", "A002A", "D");
            billVisit(patient, "O", "A003A", "O");
            billVisit(patient, null, "A004A", null);

            assertThat(oscarAppointmentDao.findAppointmentsByDemographicIds(Set.of(patient.toString()), yesterday, tomorrow))
                    .extracting(row -> row[3]).containsExactlyInAnyOrder("A003A", "A004A");
        }

        private void billVisit(int patient, String billStatus, String serviceCode, String lineStatus) {
            BillingONCHeader1 bill = new BillingONCHeader1();
            bill.setHeaderId(0);
            bill.setDemographicNo(patient);
            bill.setProviderNo(PROVIDER_NO);
            bill.setAppointmentNo(createAndPersist(today, PROVIDER_NO, patient, "B").getId());
            bill.setStatus(billStatus);
            bill.setBillingDate(today);
            bill.setBillingTime(today);
            bill.setTotal(new BigDecimal("50.00"));
            bill.setPaid(new BigDecimal("0.00"));
            entityManager.persist(bill);
            entityManager.flush();
            BillingONItem line = new BillingONItem();
            line.setCh1Id(bill.getId());
            line.setServiceCode(serviceCode);
            line.setFee("50.00");
            line.setServiceCount("1");
            line.setServiceDate(today);
            line.setDx("311");
            line.setStatus(lineStatus);
            entityManager.persist(line);
            entityManager.flush();
        }

        @Test
        @DisplayName("listProviderAppointmentCounts should tolerate null start and end dates (#6912 BUG-D03-07)")
        void shouldExecuteListProviderAppointmentCounts_withNullDateBounds() {
            createAndPersistProvider("DR01", "Alice", "Alpha");
            createAndPersist(today, "DR01", 100, "A");

            List<Object[]> result = oscarAppointmentDao.listProviderAppointmentCounts(null, null);
            assertThat(result).anySatisfy(row -> assertThat(row[0]).isEqualTo("DR01"));
        }

        @Test
        @DisplayName("listAppointmentsByPeriodProvider should short-circuit empty lists and accept String providers with null dates (#6912 BUG-D03-07)")
        void shouldSupportStringProvidersEmptyListsAndNullDates_inPeriodProviderQuery() {
            assertThat(oscarAppointmentDao.listAppointmentsByPeriodProvider(yesterday, tomorrow, List.of())).isEmpty();
            assertThat(oscarAppointmentDao.listAppointmentsByPeriodProvider(yesterday, tomorrow, null)).isEmpty();

            createAndPersistProvider("00047", "Zero", "Padded");
            createAndPersistProvider("DR02", "Alpha", "Num");
            createAndPersistProvider("47", "Unpadded", "Control");
            Appointment apptPadded = createAndPersist(today, "00047", 101, "A");
            Appointment apptAlpha = createAndPersist(today, "DR02", 102, "A");
            Appointment apptControl = createAndPersist(today, "47", 103, "A");
            Appointment legacy = createAndPersist(today, "DR02", 104, "A");
            entityManager.flush();
            entityManager.createNativeQuery("UPDATE appointment SET demographic_no = NULL WHERE appointment_no = ?1")
                    .setParameter(1, legacy.getId()).executeUpdate();

            // Execute with alphanumeric and zero-padded String provider IDs and null date bounds
            List<Object[]> results = oscarAppointmentDao.listAppointmentsByPeriodProvider(
                    null, null, List.of("00047", "DR02"));
            assertThat(results)
                    .extracting(row -> ((Number) row[0]).intValue())
                    .containsExactlyInAnyOrder(apptPadded.getId(), apptAlpha.getId())
                    .doesNotContain(apptControl.getId());
        }
    }
}
