/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

/**
 * Integration tests of {@link OscarAppointmentDao#findByProvidersAndDateRange}, the schedule
 * workspace's batch read that replaces one day-sheet query per provider column (issue #7452).
 * Every patient name is FAKE.
 *
 * @since 2026-12-21
 */
@DisplayName("OscarAppointmentDao provider and date range batch read")
@Tag("integration")
@Tag("dao")
@Tag("appointment")
@Tag("query")
@Transactional
class OscarAppointmentDaoProviderRangeIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_A = "998801";
    private static final String PROVIDER_B = "998802";
    private static final String PROVIDER_C = "998803";

    @Autowired
    private OscarAppointmentDao oscarAppointmentDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private Date monday;
    private Date tuesday;
    private Date wednesday;
    private Date sunday;

    @BeforeEach
    void setUp() {
        monday = day(2026, Calendar.DECEMBER, 21);
        tuesday = day(2026, Calendar.DECEMBER, 22);
        wednesday = day(2026, Calendar.DECEMBER, 23);
        sunday = day(2026, Calendar.DECEMBER, 27);
    }

    @Test
    @DisplayName("should return every provider's rows in the range in the day sheet's order")
    void shouldReturnRowsInDaySheetOrder_forSeveralProvidersAndDays() {
        Appointment bLate = persist(PROVIDER_B, monday, 10, 0, "t", null);
        Appointment aLate = persist(PROVIDER_A, monday, 10, 0, "t", null);
        Appointment aEarly = persist(PROVIDER_A, monday, 9, 0, "t", null);
        Appointment aTuesday = persist(PROVIDER_A, tuesday, 8, 0, "H", null);
        persist(PROVIDER_A, wednesday, 8, 0, "t", null);
        persist(PROVIDER_C, monday, 8, 0, "t", null);

        List<Appointment> found = oscarAppointmentDao.findByProvidersAndDateRange(
                List.of(PROVIDER_A, PROVIDER_B), monday, tuesday, 0, null);

        assertThat(found).extracting(Appointment::getId)
                .containsExactly(aEarly.getId(), aLate.getId(), bLate.getId(), aTuesday.getId());
    }

    @Test
    @DisplayName("should order a shared start time by status descending like the day sheet")
    void shouldOrderSharedStartTimeByStatusDescending_whenTwoRowsStartTogether() {
        Appointment here = persist(PROVIDER_A, monday, 9, 0, "H", null);
        Appointment toDo = persist(PROVIDER_A, monday, 9, 0, "t", null);

        List<Appointment> found = oscarAppointmentDao.findByProvidersAndDateRange(
                List.of(PROVIDER_A), monday, monday, 0, null);

        // Lower-case 't' sorts after upper-case 'H', so descending order puts it first, as
        // searchAppointmentDaySite does for one column.
        assertThat(found).extracting(Appointment::getId).containsExactly(toDo.getId(), here.getId());
    }

    @Test
    @DisplayName("should never return deleted rows")
    void shouldExcludeDeletedRows_whenStatusIsD() {
        persist(PROVIDER_A, monday, 9, 0, "D", null);
        Appointment kept = persist(PROVIDER_A, monday, 10, 0, "C", null);

        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, sunday, 0, null))
                .extracting(Appointment::getId).containsExactly(kept.getId());
    }

    @Test
    @DisplayName("should keep a visit with no status or a clinic's own d status, as the day sheet does")
    void shouldKeepRows_whenStatusIsMissingOrLowercaseD() {
        Appointment noStatus = persist(PROVIDER_A, monday, 9, 0, null, null);
        Appointment ownStatus = persist(PROVIDER_A, monday, 10, 0, "d", null);
        persist(PROVIDER_A, monday, 11, 0, "D", null);

        List<Appointment> found = oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday,
                monday, 0, null);

        assertThat(found).extracting(Appointment::getId).containsExactly(noStatus.getId(), ownStatus.getId());
        assertThat(found).extracting(Appointment::getId).containsExactlyElementsOf(oscarAppointmentDao
                .searchappointmentday(PROVIDER_A, monday, 0).stream().map(Appointment::getId).toList());
    }

    @Test
    @DisplayName("should read a visit or a caller without a program as program 0 when programs are on")
    void shouldTreatMissingProgramAsZero_whenProgramsAreEnabled() {
        Appointment noProgram = persist(PROVIDER_A, monday, 9, 0, "t", null);
        entityManager.createQuery("update Appointment a set a.programId = null where a.id = :id")
                .setParameter("id", noProgram.getId()).executeUpdate();
        Appointment programZero = persist(PROVIDER_A, monday, 10, 0, "t", null);
        Appointment another = persist(PROVIDER_A, monday, 11, 0, "t", null);
        entityManager.createQuery("update Appointment a set a.programId = 7 where a.id = :id")
                .setParameter("id", another.getId()).executeUpdate();
        entityManager.clear();
        // This release holds programs off whatever carlos.properties says, so the switch is stubbed.
        CarlosProperties programsOn = spy(CarlosProperties.getInstance());
        doReturn(true).when(programsOn).isProgramsEnabled();
        try (MockedStatic<CarlosProperties> properties = mockStatic(CarlosProperties.class)) {
            properties.when(CarlosProperties::getInstance).thenReturn(programsOn);
            for (Integer program : new Integer[]{0, null}) {
                assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, monday,
                        program, null)).extracting(Appointment::getId)
                        .containsExactly(noProgram.getId(), programZero.getId());
            }
            assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, monday, 7, null))
                    .extracting(Appointment::getId).containsExactly(another.getId());
        }
    }

    @Test
    @DisplayName("should restrict to a named site and ignore the none sentinel")
    void shouldFilterBySite_whenASiteIsNamed() {
        Appointment north = persist(PROVIDER_A, monday, 9, 0, "t", "FAKE North");
        Appointment south = persist(PROVIDER_A, monday, 10, 0, "t", "FAKE South");

        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, monday, 0,
                "FAKE North")).extracting(Appointment::getId).containsExactly(north.getId());
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, monday, 0, "none"))
                .extracting(Appointment::getId).containsExactly(north.getId(), south.getId());
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, monday, 0, " "))
                .extracting(Appointment::getId).containsExactly(north.getId(), south.getId());
    }

    @Test
    @DisplayName("should match the per-column day query for every provider")
    void shouldMatchPerColumnQuery_forEachProviderAndDay() {
        persist(PROVIDER_A, monday, 9, 0, "t", null);
        persist(PROVIDER_A, monday, 9, 30, "C", null);
        persist(PROVIDER_B, monday, 11, 0, "H", null);
        persist(PROVIDER_B, monday, 11, 0, "t", null);

        List<Appointment> batch = oscarAppointmentDao.findByProvidersAndDateRange(
                List.of(PROVIDER_A, PROVIDER_B), monday, monday, 0, null);
        List<Appointment> perColumn = new ArrayList<>();
        perColumn.addAll(oscarAppointmentDao.searchappointmentday(PROVIDER_A, monday, 0));
        perColumn.addAll(oscarAppointmentDao.searchappointmentday(PROVIDER_B, monday, 0));

        assertThat(batch).extracting(Appointment::getId)
                .containsExactlyElementsOf(perColumn.stream().map(Appointment::getId).toList());
    }

    @Test
    @DisplayName("should read providers in chunks and keep the documented order across chunks")
    void shouldKeepOrderAcrossChunks_whenProvidersExceedOneBatch() {
        // Provider numbers are sorted before they are split: 960001 opens the first chunk and
        // PROVIDER_A and PROVIDER_C close the last. The first chunk's visit is a day later, so the
        // date-first order holds only when the chunks are merged and sorted together, and a skipped
        // chunk at either end loses a visit.
        Appointment early = persist("960001", tuesday, 7, 0, "t", null);
        Appointment a = persist(PROVIDER_A, monday, 9, 0, "t", null);
        Appointment c = persist(PROVIDER_C, monday, 8, 0, "t", null);
        List<String> providers = new ArrayList<>();
        for (int i = 0; i < OscarAppointmentDaoImpl.PROVIDER_BATCH_SIZE + 5; i++) {
            providers.add(String.format("97%04d", i));
        }
        providers.addAll(Arrays.asList(PROVIDER_C, null, PROVIDER_A, PROVIDER_A, "960001"));

        List<Appointment> found = oscarAppointmentDao.findByProvidersAndDateRange(providers, monday, tuesday, 0, null);

        assertThat(found).extracting(Appointment::getId).containsExactly(a.getId(), c.getId(), early.getId());
    }

    @Test
    @DisplayName("should order a provider's day alike for a large group and a small one")
    void shouldKeepTheOrderOfADay_whenProvidersExceedOneBatch() {
        persist(PROVIDER_A, monday, 9, 0, "T", null);
        persist(PROVIDER_A, monday, 9, 0, null, null);
        persist(PROVIDER_A, monday, 9, 0, "a", null);
        Appointment untimed = persist(PROVIDER_A, monday, 9, 0, "t", null);
        untimed.setStartTime(null);
        entityManager.flush();
        List<String> many = new ArrayList<>(List.of(PROVIDER_A));
        for (int i = 0; i < OscarAppointmentDaoImpl.PROVIDER_BATCH_SIZE; i++) {
            many.add(String.format("97%04d", i));
        }

        List<Appointment> alone = oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, monday,
                0, null);

        assertThat(alone).hasSize(4);
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(many, monday, monday, 0, null))
                .extracting(Appointment::getId)
                .containsExactlyElementsOf(alone.stream().map(Appointment::getId).toList());
    }

    @Test
    @DisplayName("should return the visit of the day before that runs past midnight, first and with its own date")
    void shouldReturnTheVisitOfTheDayBefore_whenItRunsPastMidnight() {
        persist(PROVIDER_A, monday, 22, 0, "t", null);
        Appointment night = persist(PROVIDER_A, monday, 23, 0, "t", "FAKE North");
        night.setEndTime(time(9, 29));
        Appointment deleted = persist(PROVIDER_A, monday, 23, 30, "D", null);
        deleted.setEndTime(time(9, 29));
        Appointment twoDaysBefore = persist(PROVIDER_A, day(2026, Calendar.DECEMBER, 20), 23, 0, "t", null);
        twoDaysBefore.setEndTime(time(9, 29));
        Appointment untimed = persist(PROVIDER_A, monday, 23, 0, "t", null);
        untimed.setEndTime(null);
        Appointment next = persist(PROVIDER_A, tuesday, 9, 0, "t", "FAKE South");
        entityManager.flush();

        List<Appointment> found = oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), tuesday,
                wednesday, 0, null);

        assertThat(found).extracting(Appointment::getId).containsExactly(night.getId(), next.getId());
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), tuesday, tuesday, 0,
                "FAKE South")).extracting(Appointment::getId).containsExactly(next.getId());
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), wednesday, wednesday, 0, null))
                .isEmpty();
    }

    @Test
    @DisplayName("should not take a visit whose end is earlier only by its seconds for one past midnight")
    void shouldCompareWholeMinutes_whenStoredTimesHaveSeconds() {
        Appointment sameMinute = persist(PROVIDER_A, monday, 9, 0, "t", null);
        sameMinute.setStartTime(seconds(time(9, 0), 30));
        sameMinute.setEndTime(time(9, 0));
        Appointment night = persist(PROVIDER_A, monday, 23, 0, "t", null);
        night.setStartTime(seconds(time(23, 0), 30));
        night.setEndTime(seconds(time(22, 59), 45));
        entityManager.flush();

        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), tuesday, tuesday, 0, null))
                .extracting(Appointment::getId).containsExactly(night.getId());
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, monday, 0, null))
                .extracting(Appointment::getId).containsExactly(sameMinute.getId(), night.getId());
    }

    private static Date seconds(Date time, int seconds) {
        return new Date(time.getTime() + seconds * 1000L);
    }

    @Test
    @DisplayName("should return an empty list without querying for no providers")
    void shouldReturnEmptyList_forNoProviders() {
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(List.of(), monday, monday, 0, null)).isEmpty();
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(null, monday, monday, 0, null)).isEmpty();
        assertThat(oscarAppointmentDao.findByProvidersAndDateRange(Arrays.asList((String) null), monday, monday, 0,
                null)).isEmpty();
    }

    @Test
    @DisplayName("should refuse a missing or reversed date range")
    void shouldRejectRange_whenDatesAreMissingOrReversed() {
        assertThatThrownBy(() -> oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), null, monday,
                0, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), monday, null,
                0, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> oscarAppointmentDao.findByProvidersAndDateRange(List.of(PROVIDER_A), tuesday,
                monday, 0, null)).isInstanceOf(IllegalArgumentException.class);
    }

    private Appointment persist(String providerNo, Date date, int hour, int minute, String status, String location) {
        Appointment appt = new Appointment();
        appt.setAppointmentDate(date);
        appt.setProviderNo(providerNo);
        appt.setDemographicNo(0);
        appt.setStatus(status);
        appt.setStartTime(time(hour, minute));
        appt.setEndTime(time(hour, minute + 14));
        appt.setName("FAKE, Patient");
        appt.setNotes("");
        appt.setReason("");
        appt.setLocation(location);
        appt.setCreator("FAKE");
        appt.setCreateDateTime(new Date());
        appt.setUpdateDateTime(new Date());
        appt.setProgramId(0);
        entityManager.persist(appt);
        entityManager.flush();
        return appt;
    }

    private static Date day(int year, int month, int dayOfMonth) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(year, month, dayOfMonth, 0, 0, 0);
        return cal.getTime();
    }

    private static Date time(int hour, int minute) {
        Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(1970, Calendar.JANUARY, 1, hour, minute, 0);
        return cal.getTime();
    }
}
