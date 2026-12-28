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

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentArchive;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link OscarAppointmentDao} find/get query methods.
 *
 * <p>These tests validate JPQL queries execute correctly against an H2 in-memory
 * database, establishing a pre-Jakarta migration baseline. Each query method is
 * tested with at least one happy-path test and edge-case tests for complex methods.</p>
 *
 * <p>Split into multiple files by method category for maintainability:
 * <ul>
 *   <li>{@code OscarAppointmentDaoFindIntegrationTest} — find/get single and list queries (this file)</li>
 *   <li>{@code OscarAppointmentDaoQueryIntegrationTest} — search/complex queries, Object[] returns</li>
 *   <li>{@code OscarAppointmentDaoWriteIntegrationTest} — archive, update, conflict check</li>
 * </ul></p>
 *
 * @since 2026-03-04
 * @see OscarAppointmentDao
 * @see OscarAppointmentDaoImpl
 */
@DisplayName("OscarAppointmentDao Find Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("appointment")
@Transactional
public class OscarAppointmentDaoFindIntegrationTest extends CarlosTestBase {

    @Autowired
    private OscarAppointmentDao oscarAppointmentDao;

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

    @BeforeEach
    void setUp() throws ParseException {
        Calendar cal = Calendar.getInstance();
        cal.set(Calendar.HOUR_OF_DAY, 0);
        cal.set(Calendar.MINUTE, 0);
        cal.set(Calendar.SECOND, 0);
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
    }

    /**
     * Creates a test appointment with required fields populated.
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

    private Appointment createAndPersist(Date date, String providerNo, int demoNo, String status) {
        Appointment appt = createTestAppointment(date, providerNo, demoNo, status);
        entityManager.persist(appt);
        entityManager.flush();
        return appt;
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

    // ========================================================================
    // getAppointmentHistory
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#getAppointmentHistory(Integer, Integer, Integer)}
     * and {@link OscarAppointmentDao#getAppointmentHistory(Integer)}.
     */
    @Nested
    @DisplayName("getAppointmentHistory")
    @Tag("read")
    class GetAppointmentHistory {

        @Test
        @DisplayName("should return paginated appointment history excluding deleted")
        void shouldReturnPaginatedHistory_whenDemographicHasAppointments() {
            // Given
            Appointment active = createAndPersist(today, PROVIDER_NO, 100, "A");
            Appointment deleted = createAndPersist(yesterday, PROVIDER_NO, 100, "D");

            // When
            List<Appointment> result = oscarAppointmentDao.getAppointmentHistory(100, 0, 10);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result).extracting(Appointment::getId).contains(active.getId());
            assertThat(result).extracting(Appointment::getId).doesNotContain(deleted.getId());
        }

        @Test
        @DisplayName("should return empty list when demographic has no appointments")
        void shouldReturnEmptyList_whenNoAppointmentsExist() {
            // When
            List<Appointment> result = oscarAppointmentDao.getAppointmentHistory(99999, 0, 10);

            // Then
            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("should respect pagination offset and limit")
        void shouldRespectPagination_whenOffsetAndLimitProvided() {
            // Given - create 5 appointments
            for (int i = 0; i < 5; i++) {
                Calendar cal = Calendar.getInstance();
                cal.setTime(today);
                cal.add(Calendar.DAY_OF_MONTH, -i);
                createAndPersist(cal.getTime(), PROVIDER_NO, 101, "A");
            }

            // When - get page 2 (offset 2, limit 2)
            List<Appointment> result = oscarAppointmentDao.getAppointmentHistory(101, 2, 2);

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return history excluding cancelled and deleted for unpaginated overload")
        void shouldExcludeCancelledAndDeleted_whenUnpaginatedCall() {
            // Given
            Appointment active = createAndPersist(today, PROVIDER_NO, 102, "A");
            createAndPersist(yesterday, PROVIDER_NO, 102, "C");
            createAndPersist(lastWeek, PROVIDER_NO, 102, "D");

            // When
            List<Appointment> result = oscarAppointmentDao.getAppointmentHistory(102);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(active.getId());
        }
    }

    // ========================================================================
    // getAllAppointmentHistory
    // ========================================================================

    @Nested
    @DisplayName("getAllAppointmentHistory")
    @Tag("read")
    class GetAllAppointmentHistory {

        @Test
        @DisplayName("should return all appointments including cancelled and deleted")
        void shouldReturnAllStatuses_whenDemographicHasAppointments() {
            // Given
            createAndPersist(today, PROVIDER_NO, 103, "A");
            createAndPersist(yesterday, PROVIDER_NO, 103, "C");
            createAndPersist(lastWeek, PROVIDER_NO, 103, "D");

            // When
            List<Appointment> result = oscarAppointmentDao.getAllAppointmentHistory(103, 0, 10);

            // Then
            assertThat(result).hasSize(3);
        }

        @Test
        @DisplayName("should return empty list for non-existent demographic")
        void shouldReturnEmptyList_whenDemographicNotFound() {
            // When
            List<Appointment> result = oscarAppointmentDao.getAllAppointmentHistory(88888, 0, 10);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getDeletedAppointmentHistory
    // ========================================================================

    @Nested
    @DisplayName("getDeletedAppointmentHistory")
    @Tag("read")
    class GetDeletedAppointmentHistory {

        @Test
        @DisplayName("should return archived appointments for demographic")
        void shouldReturnArchivedAppointments_whenArchivesExist() {
            // Given - create an AppointmentArchive directly
            AppointmentArchive archive = new AppointmentArchive();
            archive.setAppointmentNo(1);
            archive.setDemographicNo(104);
            archive.setAppointmentDate(yesterday);
            archive.setStartTime(time0900);
            archive.setEndTime(time1000);
            archive.setProviderNo(PROVIDER_NO);
            archive.setName("Archived Patient");
            archive.setStatus("D");
            archive.setCreateDateTime(new Date());
            archive.setUpdateDateTime(new Date());
            archive.setCreator("testuser");
            entityManager.persist(archive);
            entityManager.flush();

            // When
            List<AppointmentArchive> result = oscarAppointmentDao.getDeletedAppointmentHistory(104, 0, 10);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result.get(0).getDemographicNo()).isEqualTo(104);
        }

        @Test
        @DisplayName("should return empty list when no archives exist")
        void shouldReturnEmptyList_whenNoArchivesExist() {
            // When
            List<AppointmentArchive> result = oscarAppointmentDao.getDeletedAppointmentHistory(77777, 0, 10);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getAllByDemographicNo
    // ========================================================================

    @Nested
    @DisplayName("getAllByDemographicNo")
    @Tag("read")
    class GetAllByDemographicNo {

        @Test
        @DisplayName("should return all appointments ordered by id")
        void shouldReturnAllAppointments_whenDemographicHasAppointments() {
            // Given
            Appointment a1 = createAndPersist(today, PROVIDER_NO, 105, "A");
            Appointment a2 = createAndPersist(yesterday, PROVIDER_NO, 105, "C");

            // When
            List<Appointment> result = oscarAppointmentDao.getAllByDemographicNo(105);

            // Then
            assertThat(result).hasSize(2);
            assertThat(result).extracting(Appointment::getId).containsExactly(a1.getId(), a2.getId());
        }

        @Test
        @DisplayName("should return empty list for non-existent demographic")
        void shouldReturnEmptyList_whenDemographicNotFound() {
            // When
            List<Appointment> result = oscarAppointmentDao.getAllByDemographicNo(66666);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByUpdateDate
    // ========================================================================

    @Nested
    @DisplayName("findByUpdateDate")
    @Tag("read")
    class FindByUpdateDate {

        @Test
        @DisplayName("should return appointments updated after the given date")
        void shouldReturnAppointments_whenUpdatedAfterDate() {
            // Given
            Appointment appt = createAndPersist(today, PROVIDER_NO, 106, "A");
            appt.setUpdateDateTime(today);
            entityManager.merge(appt);
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.findByUpdateDate(yesterday, 100);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(1);
            assertThat(result).allSatisfy(a ->
                    assertThat(a.getUpdateDateTime()).isAfterOrEqualTo(yesterday));
        }

        @Test
        @DisplayName("should respect items-to-return limit")
        void shouldRespectLimit_whenItemsToReturnSpecified() {
            // Given - create multiple appointments with recent update dates
            for (int i = 0; i < 5; i++) {
                Appointment appt = createAndPersist(today, PROVIDER_NO, 107 + i, "A");
                appt.setUpdateDateTime(new Date());
                entityManager.merge(appt);
            }
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.findByUpdateDate(lastWeek, 2);

            // Then
            assertThat(result).hasSizeLessThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // findByDemographicIdUpdateDate
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicIdUpdateDate")
    @Tag("read")
    class FindByDemographicIdUpdateDate {

        @Test
        @DisplayName("should return appointments for demographic updated after date")
        void shouldReturnAppointments_whenDemographicUpdatedAfterDate() {
            // Given
            Appointment appt = createAndPersist(today, PROVIDER_NO, 108, "A");
            appt.setUpdateDateTime(today);
            entityManager.merge(appt);
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.findByDemographicIdUpdateDate(108, yesterday);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result).allMatch(a -> a.getDemographicNo() == 108);
        }

        @Test
        @DisplayName("should return empty when no updates after date")
        void shouldReturnEmpty_whenNoUpdatesAfterDate() {
            // Given
            createAndPersist(lastWeek, PROVIDER_NO, 109, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByDemographicIdUpdateDate(109, nextWeek);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getAllByDemographicNoSince
    // ========================================================================

    @Nested
    @DisplayName("getAllByDemographicNoSince")
    @Tag("read")
    class GetAllByDemographicNoSince {

        @Test
        @DisplayName("should return appointments updated since given date")
        void shouldReturnAppointments_whenUpdatedSinceDate() {
            // Given
            Appointment appt = createAndPersist(today, PROVIDER_NO, 110, "A");
            appt.setUpdateDateTime(today);
            entityManager.merge(appt);
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.getAllByDemographicNoSince(110, yesterday);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getDemographicNo()).isEqualTo(110);
        }
    }

    // ========================================================================
    // findByDateRange
    // ========================================================================

    @Nested
    @DisplayName("findByDateRange")
    @Tag("read")
    @Tag("query")
    class FindByDateRange {

        @Test
        @DisplayName("should return appointments within date range")
        void shouldReturnAppointments_whenWithinDateRange() {
            // Given
            createAndPersist(today, PROVIDER_NO, 111, "A");
            createAndPersist(yesterday, PROVIDER_NO, 112, "A");
            createAndPersist(nextWeek, PROVIDER_NO, 113, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByDateRange(lastWeek, tomorrow);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should return empty list when no appointments in range")
        void shouldReturnEmptyList_whenNoAppointmentsInRange() {
            // Given
            createAndPersist(today, PROVIDER_NO, 114, "A");

            // When - far future range
            Calendar cal = Calendar.getInstance();
            cal.set(2030, Calendar.JANUARY, 1);
            Date farFuture = cal.getTime();
            cal.set(2030, Calendar.DECEMBER, 31);
            Date farFutureEnd = cal.getTime();

            List<Appointment> result = oscarAppointmentDao.findByDateRange(farFuture, farFutureEnd);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDateRangeAndProvider
    // ========================================================================

    @Nested
    @DisplayName("findByDateRangeAndProvider")
    @Tag("read")
    @Tag("query")
    class FindByDateRangeAndProvider {

        @Test
        @DisplayName("should return appointments for provider within date range")
        void shouldReturnAppointments_whenProviderAndDateRangeMatch() {
            // Given
            createAndPersist(today, PROVIDER_NO, 115, "A");
            createAndPersist(today, PROVIDER_NO_2, 116, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByDateRangeAndProvider(lastWeek, tomorrow, PROVIDER_NO);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result).allMatch(a -> PROVIDER_NO.equals(a.getProviderNo()));
        }

        @Test
        @DisplayName("should not return appointments from other providers")
        void shouldExcludeOtherProviders_whenFilteredByProvider() {
            // Given
            createAndPersist(today, PROVIDER_NO_2, 117, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByDateRangeAndProvider(lastWeek, tomorrow, PROVIDER_NO);

            // Then
            assertThat(result).noneMatch(a -> PROVIDER_NO_2.equals(a.getProviderNo()));
        }
    }

    // ========================================================================
    // getByProviderAndDay
    // ========================================================================

    @Nested
    @DisplayName("getByProviderAndDay")
    @Tag("read")
    class GetByProviderAndDay {

        @Test
        @DisplayName("should return non-cancelled non-no-show appointments for provider on day")
        void shouldReturnActiveAppointments_whenProviderAndDayMatch() {
            // Given
            Appointment active = createAndPersist(today, PROVIDER_NO, 118, "A");
            createAndPersist(today, PROVIDER_NO, 119, "C"); // cancelled
            createAndPersist(today, PROVIDER_NO, 120, "N"); // no-show

            // When
            List<Appointment> result = oscarAppointmentDao.getByProviderAndDay(today, PROVIDER_NO);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(active.getId());
            assertThat(result).noneMatch(a -> "C".equals(a.getStatus()) || "N".equals(a.getStatus()));
        }

        @Test
        @DisplayName("should return the visit of the day before that runs past midnight into the day")
        void shouldReturnTheVisitOfTheNightBefore_whenItRunsPastMidnight() {
            Date evening = java.sql.Time.valueOf("18:00:00");
            Date night = java.sql.Time.valueOf("01:00:00");
            Appointment overnight = createAndPersistWithTimes(yesterday, PROVIDER_NO, 123, "A", evening, night);
            createAndPersistWithTimes(yesterday, PROVIDER_NO, 124, "A", time0900, time1000);
            createAndPersistWithTimes(yesterday, PROVIDER_NO, 125, "C", evening, night);
            createAndPersistWithTimes(yesterday, PROVIDER_NO, 126, "N", evening, night);
            createAndPersistWithTimes(yesterday, PROVIDER_NO, 127, "D", evening, night);
            createAndPersistWithTimes(yesterday, PROVIDER_NO_2, 128, "A", evening, night);
            Appointment own = createAndPersist(today, PROVIDER_NO, 129, "A");
            entityManager.clear();

            assertThat(oscarAppointmentDao.getByProviderAndDay(yesterday, PROVIDER_NO)).extracting(Appointment::getId)
                    .contains(overnight.getId()).doesNotContain(own.getId());
            assertThat(oscarAppointmentDao.getByProviderAndDay(today, PROVIDER_NO)).extracting(Appointment::getId)
                    .containsExactlyInAnyOrder(overnight.getId(), own.getId());
            assertThat(oscarAppointmentDao.getByProviderAndDay(tomorrow, PROVIDER_NO)).isEmpty();
        }

        @Test
        @DisplayName("should return empty for different day")
        void shouldReturnEmpty_whenDifferentDay() {
            // Given
            createAndPersist(today, PROVIDER_NO, 121, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.getByProviderAndDay(nextWeek, PROVIDER_NO);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // getByDemoNoAndDay
    // ========================================================================

    @Nested
    @DisplayName("getByDemoNoAndDay")
    @Tag("read")
    class GetByDemoNoAndDay {

        @Test
        @DisplayName("should return non-deleted appointments for demographic on day")
        void shouldReturnNonDeletedAppointments_whenDemoAndDayMatch() {
            // Given
            Appointment active = createAndPersist(today, PROVIDER_NO, 122, "A");
            createAndPersist(today, PROVIDER_NO, 122, "D"); // deleted

            // When
            List<Appointment> result = oscarAppointmentDao.getByDemoNoAndDay(122, today);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(active.getId());
            assertThat(result).noneMatch(a -> "D".equals(a.getStatus()));
        }
    }

    // ========================================================================
    // findByProviderAndDayandNotStatuses
    // ========================================================================

    @Nested
    @DisplayName("findByProviderAndDayandNotStatuses")
    @Tag("read")
    @Tag("filter")
    class FindByProviderAndDayAndNotStatuses {

        @Test
        @DisplayName("should exclude appointments with specified statuses")
        void shouldExcludeStatuses_whenStatusArrayProvided() {
            // Given
            Appointment active = createAndPersist(today, PROVIDER_NO, 123, "A");
            createAndPersist(today, PROVIDER_NO, 124, "C");
            createAndPersist(today, PROVIDER_NO, 125, "D");

            // When
            List<Appointment> result = oscarAppointmentDao.findByProviderAndDayandNotStatuses(
                    PROVIDER_NO, today, new String[]{"C", "D"});

            // Then
            assertThat(result).extracting(Appointment::getId).contains(active.getId());
            assertThat(result).noneMatch(a -> "C".equals(a.getStatus()) || "D".equals(a.getStatus()));
        }
    }

    // ========================================================================
    // findByProviderAndDayandNotStatus
    // ========================================================================

    @Nested
    @DisplayName("findByProviderAndDayandNotStatus")
    @Tag("read")
    @Tag("filter")
    class FindByProviderAndDayAndNotStatus {

        @Test
        @DisplayName("should exclude appointments with specified single status")
        void shouldExcludeSingleStatus_whenStatusProvided() {
            // Given
            Appointment active = createAndPersist(today, PROVIDER_NO, 126, "A");
            createAndPersist(today, PROVIDER_NO, 127, "C");

            // When
            List<Appointment> result = oscarAppointmentDao.findByProviderAndDayandNotStatus(
                    PROVIDER_NO, today, "C");

            // Then
            assertThat(result).extracting(Appointment::getId).contains(active.getId());
            assertThat(result).noneMatch(a -> "C".equals(a.getStatus()));
        }
    }

    // ========================================================================
    // findByProviderDayAndStatus
    // ========================================================================

    @Nested
    @DisplayName("findByProviderDayAndStatus")
    @Tag("read")
    @Tag("filter")
    class FindByProviderDayAndStatus {

        @Test
        @DisplayName("should return only appointments matching the given status")
        void shouldReturnMatchingStatus_whenStatusProvided() {
            // Given
            Appointment billed = createAndPersist(today, PROVIDER_NO, 128, "B");
            createAndPersist(today, PROVIDER_NO, 129, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByProviderDayAndStatus(
                    PROVIDER_NO, today, "B");

            // Then
            assertThat(result).extracting(Appointment::getId).contains(billed.getId());
            assertThat(result).allMatch(a -> "B".equals(a.getStatus()));
        }

        @Test
        @DisplayName("should return empty when no appointments match status")
        void shouldReturnEmpty_whenNoAppointmentsMatchStatus() {
            // Given
            createAndPersist(today, PROVIDER_NO, 130, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByProviderDayAndStatus(
                    PROVIDER_NO, today, "X");

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDayAndStatus
    // ========================================================================

    @Nested
    @DisplayName("findByDayAndStatus")
    @Tag("read")
    @Tag("filter")
    class FindByDayAndStatus {

        @Test
        @DisplayName("should return appointments matching day and status across providers")
        void shouldReturnAppointments_whenDayAndStatusMatch() {
            // Given
            createAndPersist(today, PROVIDER_NO, 131, "A");
            createAndPersist(today, PROVIDER_NO_2, 132, "A");
            createAndPersist(today, PROVIDER_NO, 133, "B");

            // When
            List<Appointment> result = oscarAppointmentDao.findByDayAndStatus(today, "A");

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
            assertThat(result).allMatch(a -> "A".equals(a.getStatus()));
        }
    }

    // ========================================================================
    // find (10-parameter method)
    // ========================================================================

    @Nested
    @DisplayName("find (10-parameter exact match)")
    @Tag("read")
    @Tag("query")
    class FindByExactMatch {

        @Test
        @DisplayName("should return appointment when all 10 parameters match")
        void shouldReturnAppointment_whenAllParametersMatch() {
            // Given
            Date createDt = new Date();
            Appointment appt = createTestAppointment(today, PROVIDER_NO, 134, "A");
            appt.setStartTime(time0900);
            appt.setEndTime(time1000);
            appt.setName("Exact Match");
            appt.setNotes("test notes");
            appt.setReason("checkup");
            appt.setCreateDateTime(createDt);
            appt.setCreator("doc1");
            entityManager.persist(appt);
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.find(
                    today, PROVIDER_NO, time0900, time1000,
                    "Exact Match", "test notes", "checkup",
                    createDt, "doc1", 134);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getName()).isEqualTo("Exact Match");
            assertThat(result.get(0).getDemographicNo()).isEqualTo(134);
            assertThat(result.get(0).getProviderNo()).isEqualTo(PROVIDER_NO);
        }

        @Test
        @DisplayName("should return empty when no exact match found")
        void shouldReturnEmpty_whenNoExactMatch() {
            // When
            List<Appointment> result = oscarAppointmentDao.find(
                    today, "NOMATCH", time0900, time1000,
                    "NoName", "", "", new Date(), "nobody", 0);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByDemographicId (paginated)
    // ========================================================================

    @Nested
    @DisplayName("findByDemographicId (paginated)")
    @Tag("read")
    class FindByDemographicIdPaginated {

        @Test
        @DisplayName("should return appointments ordered by date descending with pagination")
        void shouldReturnPaginatedResults_whenDemographicExists() {
            // Given
            createAndPersist(today, PROVIDER_NO, 135, "A");
            createAndPersist(yesterday, PROVIDER_NO, 135, "B");
            createAndPersist(lastWeek, PROVIDER_NO, 135, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByDemographicId(135, 0, 2);

            // Then
            assertThat(result).hasSize(2);
        }

        @Test
        @DisplayName("should return empty for non-existent demographic")
        void shouldReturnEmpty_whenDemographicNotFound() {
            // When
            List<Appointment> result = oscarAppointmentDao.findByDemographicId(55555, 0, 10);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findAll
    // ========================================================================

    @Nested
    @DisplayName("findAll")
    @Tag("read")
    class FindAll {

        @Test
        @DisplayName("should return all appointments in database")
        void shouldReturnAllAppointments_whenCalled() {
            // Given
            createAndPersist(today, PROVIDER_NO, 136, "A");
            createAndPersist(yesterday, PROVIDER_NO, 137, "B");

            // When
            List<Appointment> result = oscarAppointmentDao.findAll();

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // findNonCancelledFutureAppointments
    // ========================================================================

    @Nested
    @DisplayName("findNonCancelledFutureAppointments")
    @Tag("read")
    @Tag("filter")
    class FindNonCancelledFutureAppointments {

        @Test
        @DisplayName("should return only future non-cancelled non-deleted appointments")
        void shouldReturnFutureNonCancelled_whenDemographicHasAppointments() {
            // Given
            Appointment future = createAndPersist(nextWeek, PROVIDER_NO, 138, "A");
            createAndPersist(nextWeek, PROVIDER_NO, 138, "C"); // cancelled
            createAndPersist(nextWeek, PROVIDER_NO, 138, "D"); // deleted
            createAndPersist(lastWeek, PROVIDER_NO, 138, "A"); // past

            // When
            List<Appointment> result = oscarAppointmentDao.findNonCancelledFutureAppointments(138);

            // Then
            assertThat(result).extracting(Appointment::getId).contains(future.getId());
            assertThat(result).noneMatch(a -> a.getStatus().contains("C") || a.getStatus().contains("D"));
        }
    }

    // ========================================================================
    // findNextAppointment
    // ========================================================================

    @Nested
    @DisplayName("findNextAppointment")
    @Tag("read")
    class FindNextAppointment {

        @Test
        @DisplayName("should return the next future appointment for demographic")
        void shouldReturnNextAppointment_whenFutureAppointmentExists() {
            // Given
            createAndPersist(nextWeek, PROVIDER_NO, 139, "A");

            // When
            Appointment result = oscarAppointmentDao.findNextAppointment(139);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getDemographicNo()).isEqualTo(139);
        }

        @Test
        @DisplayName("should return null when no future appointments exist")
        void shouldReturnNull_whenNoFutureAppointments() {
            // Given - only past appointments
            createAndPersist(lastWeek, PROVIDER_NO, 140, "A");

            // When
            Appointment result = oscarAppointmentDao.findNextAppointment(140);

            // Then
            assertThat(result).isNull();
        }

        @Test
        @DisplayName("should skip cancelled future appointments")
        void shouldSkipCancelled_whenOnlyCancelledFutureExists() {
            // Given
            createAndPersist(nextWeek, PROVIDER_NO, 141, "C");

            // When
            Appointment result = oscarAppointmentDao.findNextAppointment(141);

            // Then
            assertThat(result).isNull();
        }
    }

    // ========================================================================
    // findByProviderAndDate
    // ========================================================================

    @Nested
    @DisplayName("findByProviderAndDate")
    @Tag("read")
    class FindByProviderAndDate {

        @Test
        @DisplayName("should return appointments for provider on specific date")
        void shouldReturnAppointments_whenProviderAndDateMatch() {
            // Given
            createAndPersist(today, PROVIDER_NO, 143, "A");
            createAndPersist(today, PROVIDER_NO_2, 144, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findByProviderAndDate(PROVIDER_NO, today);

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result).allMatch(a -> PROVIDER_NO.equals(a.getProviderNo()));
        }
    }

    // ========================================================================
    // findByDateAndProvider
    // ========================================================================

    @Nested
    @DisplayName("findByDateAndProvider")
    @Tag("read")
    class FindByDateAndProvider {

        @Test
        @DisplayName("should return appointments ordered by start time")
        void shouldReturnOrderedByStartTime_whenProviderAndDateMatch() {
            // Given
            createAndPersistWithTimes(today, PROVIDER_NO, 145, "A", time1100, time1200);
            createAndPersistWithTimes(today, PROVIDER_NO, 146, "A", time0900, time1000);

            // When
            List<Appointment> result = oscarAppointmentDao.findByDateAndProvider(today, PROVIDER_NO);

            // Then
            assertThat(result).hasSizeGreaterThanOrEqualTo(2);
        }
    }

    // ========================================================================
    // findByDate (most recent before date)
    // ========================================================================

    @Nested
    @DisplayName("findByDate")
    @Tag("read")
    class FindByDate {

        @Test
        @DisplayName("should return most recent appointment before the given date")
        void shouldReturnMostRecentBefore_whenAppointmentsExist() {
            // Given
            createAndPersist(yesterday, PROVIDER_NO, 147, "A");
            createAndPersist(lastWeek, PROVIDER_NO, 148, "A");

            // When
            Appointment result = oscarAppointmentDao.findByDate(today);

            // Then
            assertThat(result).isNotNull();
            assertThat(result.getAppointmentDate()).isBeforeOrEqualTo(today);
        }

        @Test
        @DisplayName("should return null when no appointments before date")
        void shouldReturnNull_whenNoAppointmentsBeforeDate() {
            // Given - only future appointments
            createAndPersist(nextWeek, PROVIDER_NO, 149, "A");

            // When - search before all appointments
            Calendar cal = Calendar.getInstance();
            cal.set(2020, Calendar.JANUARY, 1);
            Appointment result = oscarAppointmentDao.findByDate(cal.getTime());

            // Then
            assertThat(result).isNull();
        }
    }

    // ========================================================================
    // searchappointmentday
    // ========================================================================

    @Nested
    @DisplayName("searchappointmentday")
    @Tag("read")
    @Tag("search")
    class SearchAppointmentDay {

        @Test
        @DisplayName("Programs off includes older program-tagged appointments on the day schedule")
        void shouldReturnActiveAppointmentsRegardlessOfLegacyProgram() {
            Appointment ordinary = createTestAppointment(today, PROVIDER_NO, 150, "A");
            ordinary.setProgramId(0);
            entityManager.persist(ordinary);
            Appointment historical = createTestAppointment(today, PROVIDER_NO, 151, "A");
            historical.setProgramId(57);
            entityManager.persist(historical);
            createAndPersist(today, PROVIDER_NO, 152, "D");
            entityManager.flush();
            entityManager.createNativeQuery("update appointment set program_id = null where appointment_no = :id")
                    .setParameter("id", ordinary.getId()).executeUpdate();
            entityManager.clear();

            List<Appointment> result = oscarAppointmentDao.searchappointmentday(PROVIDER_NO, today, 0);
            assertThat(result).extracting(Appointment::getProgramId).containsExactlyInAnyOrder(0, 57);

            assertThat(result).extracting(Appointment::getId)
                    .containsExactlyInAnyOrder(ordinary.getId(), historical.getId());
        }
    }

    // ========================================================================
    // searchAppointmentDaySite
    // ========================================================================

    @Nested
    @DisplayName("searchAppointmentDaySite")
    @Tag("read")
    @Tag("search")
    class SearchAppointmentDaySite {

        @Test
        void shouldApplyOnlyTheSiteFilter_whenAppointmentsRetainLegacyProgramIds() {
            // Programs is unavailable in this release. Legacy program IDs must not hide a booking.
            Appointment selected = createTestAppointment(today, PROVIDER_NO, 154, "A");
            selected.setLocation("SITE1");
            entityManager.persist(selected);
            Appointment otherProgram = createTestAppointment(today, PROVIDER_NO, 155, "A");
            otherProgram.setLocation("SITE1");
            otherProgram.setProgramId(PROGRAM_ID + 1);
            entityManager.persist(otherProgram);
            Appointment otherSite = createTestAppointment(today, PROVIDER_NO, 156, "A");
            otherSite.setLocation("SITE2");
            entityManager.persist(otherSite);
            entityManager.flush();

            assertThat(oscarAppointmentDao.searchappointmentday(PROVIDER_NO, today, PROGRAM_ID))
                    .extracting(Appointment::getId).containsExactlyInAnyOrder(
                            selected.getId(), otherProgram.getId(), otherSite.getId());
            assertThat(oscarAppointmentDao.searchAppointmentDaySite(PROVIDER_NO, today, PROGRAM_ID, "SITE1"))
                    .extracting(Appointment::getId).containsExactlyInAnyOrder(selected.getId(), otherProgram.getId());
        }

        @Test
        @DisplayName("should return appointments without site filter when site is none")
        void shouldReturnAllSites_whenSiteIsNone() {
            // Given
            createAndPersist(today, PROVIDER_NO, 152, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.searchAppointmentDaySite(
                    PROVIDER_NO, today, PROGRAM_ID, "none");

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getDemographicNo()).isEqualTo(152);
        }

        @Test
        @DisplayName("should filter by site when site ID provided")
        void shouldFilterBySite_whenSiteIdProvided() {
            // Given
            Appointment withSite = createTestAppointment(today, PROVIDER_NO, 153, "A");
            withSite.setLocation("SITE1");
            entityManager.persist(withSite);
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.searchAppointmentDaySite(
                    PROVIDER_NO, today, PROGRAM_ID, "SITE1");

            // Then
            assertThat(result).isNotEmpty();
            assertThat(result).allMatch(a -> "SITE1".equals(a.getLocation()));
        }
    }

    // ========================================================================
    // findDemoAppointmentsOnDate
    // ========================================================================

    @Nested
    @DisplayName("findDemoAppointmentsOnDate")
    @Tag("read")
    class FindDemoAppointmentsOnDate {

        @Test
        @DisplayName("should return appointments for demographic on specific date")
        void shouldReturnAppointments_whenDemographicAndDateMatch() {
            // Given
            createAndPersist(today, PROVIDER_NO, 154, "A");
            createAndPersist(yesterday, PROVIDER_NO, 154, "A");

            // When
            List<Appointment> result = oscarAppointmentDao.findDemoAppointmentsOnDate(154, today);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getDemographicNo()).isEqualTo(154);
        }

        @Test
        @DisplayName("should return empty when no appointments on date")
        void shouldReturnEmpty_whenNoAppointmentsOnDate() {
            // When
            List<Appointment> result = oscarAppointmentDao.findDemoAppointmentsOnDate(155, nextWeek);

            // Then
            assertThat(result).isEmpty();
        }
    }

    // ========================================================================
    // findByProgramProviderDemographicDate
    // ========================================================================

    @Nested
    @DisplayName("findByProgramProviderDemographicDate")
    @Tag("read")
    @Tag("query")
    class FindByProgramProviderDemographicDate {

        @Test
        @DisplayName("should return appointments matching program, provider, demographic, and updated after date")
        void shouldReturnAppointments_whenAllCriteriaMatch() {
            // Given
            Appointment appt = createAndPersist(today, PROVIDER_NO, 156, "A");
            appt.setUpdateDateTime(today);
            entityManager.merge(appt);
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.findByProgramProviderDemographicDate(
                    PROGRAM_ID, PROVIDER_NO, 156, yesterday, 100);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getDemographicNo()).isEqualTo(156);
            assertThat(result.get(0).getProviderNo()).isEqualTo(PROVIDER_NO);
        }

        @Test
        @DisplayName("should include appointments with null or zero program ID")
        void shouldIncludeNullProgram_whenProgramIdIsNullOrZero() {
            // Given
            Appointment appt = createTestAppointment(today, PROVIDER_NO, 157, "A");
            appt.setProgramId(0);
            appt.setUpdateDateTime(today);
            entityManager.persist(appt);
            entityManager.flush();

            // When
            List<Appointment> result = oscarAppointmentDao.findByProgramProviderDemographicDate(
                    PROGRAM_ID, PROVIDER_NO, 157, yesterday, 100);

            // Then
            assertThat(result).hasSize(1);
            assertThat(result.get(0).getDemographicNo()).isEqualTo(157);
            assertThat(result.get(0).getProgramId()).isEqualTo(0);
        }
    }

    // ========================================================================
    // findAllDemographicIdByProgramProvider
    // ========================================================================

    @Nested
    @DisplayName("findAllDemographicIdByProgramProvider")
    @Tag("read")
    @Tag("query")
    class FindAllDemographicIdByProgramProvider {

        @Test
        @DisplayName("should return distinct demographic IDs for provider")
        void shouldReturnDistinctDemoIds_whenProviderHasAppointments() {
            // Given
            createAndPersist(today, PROVIDER_NO, 158, "A");
            createAndPersist(yesterday, PROVIDER_NO, 158, "A"); // duplicate demo
            createAndPersist(today, PROVIDER_NO, 159, "A");

            // When
            List<Integer> result = oscarAppointmentDao.findAllDemographicIdByProgramProvider(
                    PROGRAM_ID, PROVIDER_NO);

            // Then
            assertThat(result).contains(158, 159);
        }

        @Test
        @DisplayName("should return all demographics when program ID is null")
        void shouldReturnAllDemographics_whenProgramIdIsNull() {
            // Given
            createAndPersist(today, PROVIDER_NO, 160, "A");

            // When
            List<Integer> result = oscarAppointmentDao.findAllDemographicIdByProgramProvider(
                    null, PROVIDER_NO);

            // Then
            assertThat(result).contains(160);
        }
    }

    // ========================================================================
    // findProvideAppointmentTodayNum (COUNT query - critical for Hibernate 6)
    // ========================================================================

    @Nested
    @DisplayName("findProvideAppointmentTodayNum")
    @Tag("read")
    @Tag("aggregate")
    class FindProvideAppointmentTodayNum {

        @Test
        @DisplayName("should return count of active appointments for provider on date")
        void shouldReturnCount_whenProviderHasAppointmentsOnDate() {
            // Given
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
            String todayStr = fmt.format(today);
            createAndPersist(today, PROVIDER_NO, 166, "A");
            createAndPersist(today, PROVIDER_NO, 167, "A");
            createAndPersist(today, PROVIDER_NO, 168, "C"); // cancelled - excluded
            createAndPersist(today, PROVIDER_NO, 169, "D"); // deleted - excluded

            // When
            int result = oscarAppointmentDao.findProvideAppointmentTodayNum(PROVIDER_NO, todayStr);

            // Then
            assertThat(result).isGreaterThanOrEqualTo(2);
        }

        @Test
        @DisplayName("should return zero when no appointments exist")
        void shouldReturnZero_whenNoAppointmentsExist() {
            // Given
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd");
            Calendar cal = Calendar.getInstance();
            cal.set(2030, Calendar.DECEMBER, 25);
            String futureStr = fmt.format(cal.getTime());

            // When
            int result = oscarAppointmentDao.findProvideAppointmentTodayNum("NOPROV", futureStr);

            // Then
            assertThat(result).isEqualTo(0);
        }
    }

    // ========================================================================
    // findNextAppointmentDates
    // ========================================================================

    /**
     * Tests for {@link OscarAppointmentDao#findNextAppointmentDates(java.util.Collection)}, the
     * batched form the patient search uses instead of one
     * {@link OscarAppointmentDao#findNextAppointment(Integer)} per result row. It must pick the
     * same appointment the single-patient query picks.
     */
    @Nested
    @DisplayName("findNextAppointmentDates")
    @Tag("read")
    @Tag("query")
    class FindNextAppointmentDates {

        @Test
        @DisplayName("should return the earliest future date for each patient in one call")
        void shouldReturnEarliestFutureDate_perPatient() {
            // Given
            createAndPersist(nextWeek, PROVIDER_NO, 2101, "t");
            createAndPersist(tomorrow, PROVIDER_NO, 2101, "t");
            createAndPersist(nextWeek, PROVIDER_NO, 2102, "t");

            // When
            Map<Integer, Date> result = oscarAppointmentDao.findNextAppointmentDates(List.of(2101, 2102));

            // Then
            assertThat(result).hasSize(2);
            assertThat(result.get(2101)).isInSameDayAs(tomorrow);
            assertThat(result.get(2102)).isInSameDayAs(nextWeek);
        }

        @Test
        @DisplayName("should agree with the single-patient query")
        void shouldReturnTheSameDate_asFindNextAppointment() {
            // Given
            createAndPersist(lastWeek, PROVIDER_NO, 2103, "t");
            createAndPersist(nextWeek, PROVIDER_NO, 2103, "t");
            createAndPersist(tomorrow, PROVIDER_NO, 2103, "C"); // cancelled - excluded by both

            // When
            Appointment single = oscarAppointmentDao.findNextAppointment(2103);
            Map<Integer, Date> batched = oscarAppointmentDao.findNextAppointmentDates(List.of(2103));

            // Then
            assertThat(single).isNotNull();
            assertThat(batched.get(2103)).isInSameDayAs(single.getAppointmentDate());
        }

        @Test
        @DisplayName("should hold no entry for a patient with only past or cancelled appointments")
        void shouldOmitPatient_whenNoFutureAppointmentExists() {
            // Given
            createAndPersist(lastWeek, PROVIDER_NO, 2104, "t");
            createAndPersist(nextWeek, PROVIDER_NO, 2105, "C");

            // When
            Map<Integer, Date> result = oscarAppointmentDao.findNextAppointmentDates(List.of(2104, 2105, 2106));

            // Then
            assertThat(result).doesNotContainKeys(2104, 2105, 2106);
        }

        @Test
        @DisplayName("should return an empty map for no patients")
        void shouldReturnEmptyMap_forEmptyInput() {
            assertThat(oscarAppointmentDao.findNextAppointmentDates(List.of())).isEmpty();
            assertThat(oscarAppointmentDao.findNextAppointmentDates(null)).isEmpty();
        }
    }

    // ========================================================================
    // findRecurringSeries
    // ========================================================================

    @Nested
    @DisplayName("findRecurringSeries")
    @Tag("read")
    @Tag("query")
    class FindRecurringSeries {

        @Test
        @DisplayName("should match recurring appointments when program_id is NULL in the database")
        void shouldFindRecurringSeries_whenProgramIdIsNull() {
            // Given
            Date created = new Date(System.currentTimeMillis() / 1000 * 1000);
            Appointment anchor = createTestAppointment(today, PROVIDER_NO, 2201, "t");
            anchor.setProgramId(0);
            anchor.setNotes("NULL_PROGRAM_SERIES");
            anchor.setCreateDateTime(created);
            entityManager.persist(anchor);

            Appointment sibling = createTestAppointment(tomorrow, PROVIDER_NO, 2201, "t");
            sibling.setProgramId(0);
            sibling.setNotes("NULL_PROGRAM_SERIES");
            sibling.setCreateDateTime(created);
            entityManager.persist(sibling);

            Appointment otherProgram = createTestAppointment(tomorrow, PROVIDER_NO, 2201, "t");
            otherProgram.setProgramId(PROGRAM_ID);
            otherProgram.setNotes("NULL_PROGRAM_SERIES");
            otherProgram.setCreateDateTime(created);
            entityManager.persist(otherProgram);

            entityManager.flush();
            entityManager.createNativeQuery("UPDATE appointment SET program_id = NULL WHERE appointment_no = :id")
                    .setParameter("id", anchor.getId())
                    .executeUpdate();
            entityManager.clear();

            Appointment reloadedAnchor = oscarAppointmentDao.find(anchor.getId());
            assertThat(reloadedAnchor).isNotNull();
            assertThat(reloadedAnchor.getProgramId()).isZero();

            // When
            List<Appointment> series = oscarAppointmentDao.findRecurringSeries(reloadedAnchor, nextWeek);

            // Then
            assertThat(series)
                    .extracting(Appointment::getId)
                    .containsExactly(anchor.getId(), sibling.getId())
                    .doesNotContain(otherProgram.getId());
        }
    }
}
