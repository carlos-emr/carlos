/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao.VisitRow;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PessimisticLockException;
import jakarta.persistence.Query;
import jakarta.persistence.TypedQuery;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("OscarAppointmentDaoImpl")
@Tag("unit")
@Tag("dao")
class OscarAppointmentDaoImplUnitTest {

    private static final String FIND_FOR_UPDATE_SQL =
            "SELECT * FROM appointment WHERE appointment_no = ?1 FOR UPDATE";

    private OscarAppointmentDaoImpl dao;
    private EntityManager entityManager;
    private Query query;

    @Test
    void shouldRefuseUnsupportedQueries_whenExtensionHasNoAvailabilityOrPagingImplementation() {
        OscarAppointmentDao extension = mock(OscarAppointmentDao.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        var day = java.sql.Date.valueOf("2026-08-03");
        assertThatThrownBy(() -> extension.hasBooking("999001", day, java.sql.Time.valueOf("09:00:00"),
                java.sql.Time.valueOf("09:30:00"))).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> extension.findByUpdateDateAndId(day, 0, 10))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> extension.findByProgramProviderDemographicDateAndId(1, "999001", 123, day, 0, 10))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @BeforeEach
    void setUp() {
        dao = new OscarAppointmentDaoImpl();
        entityManager = mock(EntityManager.class);
        query = mock(Query.class);
        dao.entityManager = entityManager;
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldBindPatientProviderAndFacilityBeforePaging_whenReadingOwnHistory() {
        TypedQuery<VisitRow> history = mock(TypedQuery.class, org.mockito.Mockito.RETURNS_SELF);
        var day = java.sql.Date.valueOf("2026-08-03");
        var slot = mock(VisitRow.class);
        when(slot.id()).thenReturn(77);
        var receipts = mock(Query.class, org.mockito.Mockito.RETURNS_SELF);
        when(entityManager.createNativeQuery(org.mockito.ArgumentMatchers.contains("u.appointment_target IN (:ids)"),
                eq(Object[].class))).thenReturn(receipts);
        var statement = org.mockito.ArgumentCaptor.forClass(String.class);
        when(entityManager.createQuery(statement.capture(), eq(VisitRow.class))).thenReturn(history);
        when(history.getResultList()).thenReturn(List.of(slot));
        assertThat(dao.getProviderHistory(101, "999001", 7, day, day, 100, 25)).containsExactly(slot);
        assertThat(statement.getValue()).contains("clinician.providerNo", "join Provider clinician",
                "a.demographicNo=:patient", "a.providerNo=:provider",
                "p.facilityId=:facility", "p.facilityId is null", "a.startTime desc, a.id desc")
                .doesNotContain("AppointmentArchive");
        verify(history).setParameter("patient", 101);
        verify(history).setParameter("provider", "999001");
        verify(history).setParameter("facility", 7);
        verify(history).setFirstResult(100);
        verify(history).setMaxResults(25);
        assertThat(dao.getProviderDay("999001", day, 101)).containsExactly(slot);
        assertThat(statement.getValue()).contains("a.status, a.programId", "left join Program", "a.appointmentDate=:day",
                "AppointmentArchive")
                .doesNotContain("a.status !=", "a.status <>");
        verify(history).setMaxResults(101);
        verify(receipts).setParameter("ids", java.util.Set.of("77"));
        when(history.getSingleResultOrNull()).thenReturn(slot);
        assertThat(dao.getProviderVisit("999001", 101, 77)).isSameAs(slot);
        assertThat(statement.getValue()).contains("clinician.providerNo", "join Provider clinician",
                "a.demographicNo=:patient", "a.providerNo=:provider", "a.id=:id");
    }

    @Test
    void shouldRefreshCachedStateWithAWriteLock_whenFindingAppointmentForUpdate() {
        Appointment appointment = new Appointment();
        appointment.setStatus("t");
        appointment.setDemographicNo(101);
        when(entityManager.createNativeQuery(FIND_FOR_UPDATE_SQL, Appointment.class))
                .thenReturn(query);
        when(query.setParameter(1, 42)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(appointment));
        doAnswer(call -> {
            appointment.setStatus("H");
            appointment.setDemographicNo(202);
            return null;
        }).when(entityManager).refresh(appointment, LockModeType.PESSIMISTIC_WRITE);

        Appointment result = dao.findForUpdate(42);

        assertThat(result).isSameAs(appointment);
        assertThat(result.getStatus()).isEqualTo("H");
        assertThat(result.getDemographicNo()).isEqualTo(202);
        verify(entityManager).createNativeQuery(FIND_FOR_UPDATE_SQL, Appointment.class);
        verify(query).setParameter(1, 42);
        var order = inOrder(query, entityManager);
        order.verify(query).getResultList();
        order.verify(entityManager).refresh(appointment, LockModeType.PESSIMISTIC_WRITE);
        verify(entityManager, never()).refresh(appointment);
    }

    @Test
    void shouldPropagateLockingRefreshFailure_withoutReturningTheCachedAppointment() {
        Appointment appointment = new Appointment();
        when(entityManager.createNativeQuery(FIND_FOR_UPDATE_SQL, Appointment.class)).thenReturn(query);
        when(query.setParameter(1, 42)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(appointment));
        var failure = new PessimisticLockException("locking refresh failed");
        doThrow(failure).when(entityManager).refresh(appointment, LockModeType.PESSIMISTIC_WRITE);

        assertThatThrownBy(() -> dao.findForUpdate(42)).isSameAs(failure);
        verify(entityManager, never()).refresh(appointment);
    }

    @Test
    void shouldReturnNull_whenLockedAppointmentDoesNotExist() {
        when(entityManager.createNativeQuery(FIND_FOR_UPDATE_SQL, Appointment.class))
                .thenReturn(query);
        when(query.setParameter(1, 42)).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of());

        assertThat(dao.findForUpdate(42)).isNull();
        verify(entityManager, never()).refresh(any(), any(LockModeType.class));
    }

    @Test
    void shouldReturnNullWithoutQuery_whenAppointmentIdIsNull() {
        assertThat(dao.findForUpdate(null)).isNull();
        verify(entityManager, never())
                .createNativeQuery(eq(FIND_FOR_UPDATE_SQL), eq(Appointment.class));
        verify(entityManager, never()).refresh(any(), any(LockModeType.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldBindKeysetPredicates_whenPagingProviderDayAndHistory() {
        TypedQuery<VisitRow> pageQuery = mock(TypedQuery.class, org.mockito.Mockito.RETURNS_SELF);
        var day = java.sql.Date.valueOf("2026-08-03");
        var time = java.sql.Time.valueOf("09:00:00");
        var slot = mock(VisitRow.class);
        when(slot.id()).thenReturn(77);
        var receipts = mock(Query.class, org.mockito.Mockito.RETURNS_SELF);
        when(entityManager.createNativeQuery(org.mockito.ArgumentMatchers.contains("u.appointment_target IN (:ids)"),
                eq(Object[].class))).thenReturn(receipts);
        var statement = org.mockito.ArgumentCaptor.forClass(String.class);
        when(entityManager.createQuery(statement.capture(), eq(VisitRow.class))).thenReturn(pageQuery);
        when(pageQuery.getResultList()).thenReturn(List.of(slot));

        assertThat(dao.getProviderDayPage("999001", day, time, 42, 100)).containsExactly(slot);
        assertThat(statement.getValue()).contains("a.startTime > cast(:afterStart as time)", "a.id > :afterId", "order by a.startTime, a.id");
        verify(pageQuery).setParameter("afterStart", "09:00:00");
        verify(pageQuery).setParameter("afterId", 42);
        verify(pageQuery).setMaxResults(100);
        verify(receipts).setParameter("ids", java.util.Set.of("77"));

        assertThat(dao.getProviderHistoryPage(101, "999001", 7, day, day, day, time, 42, 50)).containsExactly(slot);
        assertThat(statement.getValue()).contains("a.appointmentDate < :beforeDate", "a.startTime < cast(:beforeStart as time)",
                "a.id < :beforeId", "order by a.appointmentDate desc, a.startTime desc, a.id desc");
        verify(pageQuery).setParameter("beforeDate", day);
        verify(pageQuery).setParameter("beforeStart", "09:00:00");
        verify(pageQuery).setParameter("beforeId", 42);
        verify(pageQuery).setMaxResults(50);
    }
}
