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
 * {@code appointment.status} is nullable, and in SQL a comparison with a missing value is not true:
 * {@code status <> 'C'} leaves out a visit with no status as if it were cancelled. These tests hold
 * every query that lists a patient's or a provider's visits to showing such a visit, and to still
 * leaving out the ones it means to. Every patient name is FAKE.
 *
 * @since 2026-12-22
 */
@DisplayName("OscarAppointmentDao with a visit that has no status")
@Tag("integration")
@Tag("dao")
@Tag("appointment")
@Tag("query")
@Transactional
class OscarAppointmentDaoMissingStatusIntegrationTest extends CarlosTestBase {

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

    @BeforeEach
    void setUp() {
        visitDay = LocalDate.now().plusDays(3);
        visitDate = java.sql.Date.valueOf(visitDay);
        noStatus = persist("09:00:00", null);
        toDo = persist("10:00:00", "t");
        persist("11:00:00", "C");
    }

    @Test
    @DisplayName("should list it in the patient's appointment history, paged or whole")
    void shouldListVisit_inAppointmentHistory() {
        persist("12:00:00", "D");

        assertThat(oscarAppointmentDao.getAppointmentHistory(PATIENT)).extracting(Appointment::getId)
                .containsExactly(toDo.getId(), noStatus.getId());
        // The paged list shows cancelled visits too, and leaves out only the deleted one.
        assertThat(oscarAppointmentDao.getAppointmentHistory(PATIENT, 0, 10)).hasSize(3)
                .extracting(Appointment::getId).contains(toDo.getId(), noStatus.getId());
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
    @DisplayName("should find it when warning of a second booking in the group on one day")
    void shouldFindVisit_forGroupAndDay() {
        MyGroup member = new MyGroup();
        member.setId(new MyGroupPrimaryKey(GROUP, PROVIDER));
        entityManager.persist(member);
        entityManager.flush();

        assertThat(oscarAppointmentDao.search_group_day_appt(GROUP, PATIENT, visitDate))
                .extracting(Appointment::getId).containsExactlyInAnyOrder(noStatus.getId(), toDo.getId());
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
        persist("12:00:00", "B");
        String day = visitDay.toString();

        // The day sheet prints billed visits and leaves out only the cancelled one.
        assertThat(oscarAppointmentDao.findDaySheet(day, day, "00:00:00", "24:00:00", PROVIDER, false, "start_time"))
                .hasSize(3).extracting(AppointmentDaySheetRow::appointmentNo)
                .contains(noStatus.getId(), toDo.getId());
        assertThat(oscarAppointmentDao.findBillingOnNewReportUnbilledRows(PROVIDER, day, day))
                .extracting(BillingOnNewReportUnbilledRow::appointmentNo)
                .containsExactly(String.valueOf(noStatus.getId()), String.valueOf(toDo.getId()));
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
