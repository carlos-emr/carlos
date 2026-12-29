/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Time;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.projection.BillingOnNewReportUnbilledRow;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.MyGroup;
import io.github.carlos_emr.carlos.commn.model.MyGroupPrimaryKey;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

/**
 * Which visits the lists of a patient's or a provider's visits show, by status. A visit with no
 * status is shown: the column is nullable, and in SQL {@code status <> 'C'} is not true for a missing
 * value, so a plain comparison leaves the visit out as if it were cancelled. A cancelled one is not,
 * whether its note was signed or verified ({@code CS}, {@code CV}) or not, and neither is a deleted one
 * ({@code D}). A clinic's own lowercase statuses are neither. Every patient name is FAKE.
 *
 * @since 2026-12-22
 */
@DisplayName("OscarAppointmentDao status filters")
@Tag("integration")
@Tag("dao")
@Tag("appointment")
@Tag("query")
@Transactional
class OscarAppointmentDaoStatusFilterIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "998811";
    private static final String GROUP = "FAKEGRP11";
    private static final int PATIENT = 99881101;

    @Autowired
    private OscarAppointmentDao oscarAppointmentDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private LocalDate visitDay;
    private Date visitDate;
    private Appointment noStatus;
    private Appointment toDo;
    private Appointment cancelled;

    @BeforeEach
    void setUp() {
        visitDay = LocalDate.now().plusDays(3);
        visitDate = java.sql.Date.valueOf(visitDay);
        noStatus = persist("09:00:00", null);
        toDo = persist("10:00:00", "t");
        cancelled = persist("11:00:00", "C");
    }

    @Test
    @DisplayName("should list it in the patient's appointment history, paged or whole")
    void shouldListVisit_inAppointmentHistory() {
        persist("12:00:00", "D");

        assertThat(oscarAppointmentDao.getAppointmentHistory(PATIENT)).extracting(Appointment::getId)
                .containsExactly(toDo.getId(), noStatus.getId());
        // The paged list shows cancelled visits too, and leaves out only the deleted one.
        assertThat(oscarAppointmentDao.getAppointmentHistory(PATIENT, 0, 10)).extracting(Appointment::getId)
                .containsExactlyInAnyOrder(toDo.getId(), noStatus.getId(), cancelled.getId());
    }

    @Test
    @DisplayName("should count its time as taken when looking for the next free slot")
    void shouldKeepTimeTaken_forProviderAndDay() {
        persist("12:00:00", "N");

        assertThat(oscarAppointmentDao.getByProviderAndDay(visitDate, PROVIDER)).extracting(Appointment::getId)
                .containsExactly(noStatus.getId(), toDo.getId());
    }

    @Test
    @DisplayName("should name it as the patient's next appointment")
    void shouldReturnVisit_asNextAppointment() {
        assertThat(oscarAppointmentDao.findNonCancelledFutureAppointments(PATIENT)).extracting(Appointment::getId)
                .containsExactlyInAnyOrder(noStatus.getId(), toDo.getId());

        entityManager.remove(toDo);
        entityManager.flush();

        assertThat(oscarAppointmentDao.findNextAppointment(PATIENT)).isNotNull()
                .extracting(Appointment::getId).isEqualTo(noStatus.getId());
        assertThat(oscarAppointmentDao.findNextAppointmentDates(List.of(PATIENT))).containsOnlyKeys(PATIENT);
    }

    @Test
    @DisplayName("should name the earliest visit of the day as the patient's next appointment")
    void shouldReturnEarliestVisit_whenTheNextDayHasSeveral() {
        Appointment early = persist("08:00:00", "T");

        assertThat(oscarAppointmentDao.findNextAppointment(PATIENT)).isNotNull()
                .extracting(Appointment::getId).isEqualTo(early.getId());
    }

    @Test
    @DisplayName("should find it when warning of a second booking in the group on one day")
    void shouldFindVisit_forGroupAndDay() {
        MyGroup member = new MyGroup();
        member.setId(new MyGroupPrimaryKey(GROUP, PROVIDER));
        entityManager.persist(member);
        entityManager.flush();

        persistCancelledAndDeleted();

        assertThat(oscarAppointmentDao.search_group_day_appt(GROUP, PATIENT, visitDate))
                .extracting(Appointment::getId).containsExactlyInAnyOrder(noStatus.getId(), toDo.getId());
    }

    @Test
    @DisplayName("should leave signed cancellations and deleted visits out of a patient's and a provider's visits")
    void shouldLeaveOutVisits_whenCancelledSignedOrDeleted() {
        persistCancelledAndDeleted();
        Appointment signedNoShow = persist("15:00:00", "NS");
        Appointment own = persist("16:00:00", "d");

        assertThat(oscarAppointmentDao.getAppointmentHistory(PATIENT)).extracting(Appointment::getId)
                .containsExactly(own.getId(), signedNoShow.getId(), toDo.getId(), noStatus.getId());
        assertThat(oscarAppointmentDao.getAppointmentHistory(PATIENT, 0, 10)).extracting(Appointment::getId)
                .contains(own.getId(), signedNoShow.getId(), cancelled.getId(), toDo.getId(), noStatus.getId())
                .hasSize(7);
        // A no-show gives its time back as well.
        assertThat(oscarAppointmentDao.getByProviderAndDay(visitDate, PROVIDER)).extracting(Appointment::getId)
                .containsExactly(noStatus.getId(), toDo.getId(), own.getId());
    }

    @Test
    @DisplayName("should not name a deleted or cancelled visit as the next appointment")
    void shouldReturnNoNextAppointment_whenOnlyDeletedOrCancelledRemain() {
        entityManager.remove(noStatus);
        entityManager.remove(toDo);
        persistCancelledAndDeleted();

        assertThat(oscarAppointmentDao.findNonCancelledFutureAppointments(PATIENT)).isEmpty();
        assertThat(oscarAppointmentDao.findNextAppointment(PATIENT)).isNull();
        assertThat(oscarAppointmentDao.findNextAppointmentDates(List.of(PATIENT))).isEmpty();
    }

    @Test
    @DisplayName("should list a visit with no status as not billed, and never a deleted one")
    void shouldListVisit_amongUnbilledAppointments() {
        persist("12:00:00", "BS");
        persistCancelledAndDeleted();

        assertThat(oscarAppointmentDao.search_unbill_history_daterange(PROVIDER, visitDate, visitDate))
                .extracting(Appointment::getId).containsExactly(toDo.getId(), noStatus.getId());
        // Asking for no-shows and cancellations as well does not bring back the deleted visit.
        assertThat(oscarAppointmentDao.findUnbilledAppointments(PROVIDER, visitDate, visitDate, true, true))
                .extracting(Appointment::getStatus).containsExactly("CV", "CS", "C", "t", null);
    }

    @Test
    @DisplayName("should list a visit with no status in the provider's day, and no cancelled or deleted one")
    void shouldListVisit_whenCancelledAreLeftOutOfTheDay() {
        persistCancelledAndDeleted();
        Appointment own = persist("16:00:00", "c");

        assertThat(oscarAppointmentDao.findByProviderAndDayandNotStatus(PROVIDER, visitDate, "C"))
                .extracting(Appointment::getId).containsExactly(noStatus.getId(), toDo.getId(), own.getId());
    }

    @Test
    @Tag("mariadb-native")
    @EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
    @DisplayName("should print it on the day sheet and list it as not billed")
    void shouldReturnVisit_fromNativeReports() {
        entityManager.createNativeQuery("INSERT INTO provider (provider_no,first_name,last_name,ohip_no,billing_no,"
                        + "provider_type,status,lastUpdateDate)"
                        + " VALUES (:provider,'FAKE','Sheet','','','doctor','1',CURRENT_TIMESTAMP)")
                .setParameter("provider", PROVIDER).executeUpdate();
        Appointment billed = persist("12:00:00", "B");
        persistCancelledAndDeleted();
        String day = visitDay.toString();

        // The day sheet prints billed visits and leaves out only cancelled and deleted ones.
        assertThat(oscarAppointmentDao.findDaySheet(day, day, "00:00:00", "24:00:00", PROVIDER, false, "start_time"))
                .extracting(AppointmentDaySheetRow::appointmentNo)
                .containsExactlyInAnyOrder(noStatus.getId(), toDo.getId(), billed.getId());
        assertThat(oscarAppointmentDao.findBillingOnNewReportUnbilledRows(PROVIDER, day, day))
                .extracting(BillingOnNewReportUnbilledRow::appointmentNo)
                .containsExactly(String.valueOf(noStatus.getId()), String.valueOf(toDo.getId()));
    }

    /** A cancelled visit whose note was signed, one whose note was verified, and a deleted visit. */
    private void persistCancelledAndDeleted() {
        persist("13:00:00", "CS");
        persist("13:30:00", "CV");
        persist("14:00:00", "D");
    }

    private Appointment persist(String start, String status) {
        Appointment appointment = new Appointment();
        appointment.setProviderNo(PROVIDER);
        appointment.setDemographicNo(PATIENT);
        appointment.setAppointmentDate(visitDate);
        appointment.setStartTime(Time.valueOf(start));
        appointment.setEndTime(Time.valueOf(start.substring(0, 3) + "14:00"));
        appointment.setName("FAKE, Patient");
        appointment.setNotes("");
        appointment.setReason("");
        appointment.setStatus(status);
        appointment.setCreator("FAKE");
        appointment.setCreateDateTime(new Date());
        appointment.setUpdateDateTime(new Date());
        entityManager.persist(appointment);
        entityManager.flush();
        return appointment;
    }
}
