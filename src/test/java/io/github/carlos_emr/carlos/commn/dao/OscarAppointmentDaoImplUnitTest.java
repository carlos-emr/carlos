/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License, version 3 or any later version.
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.CarlosProperties;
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
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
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
        assertThatThrownBy(() -> extension.findDayForAvailability("999001", day))
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> extension.findDayForBooking("999001", day))
                .isInstanceOf(UnsupportedOperationException.class);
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
    void shouldBindProgramAndSiteTogether_whenProgramFilteringIsEnabled() {
        // Programs are disabled in the release. Exercise the legacy query without changing global settings.
        var properties = mock(CarlosProperties.class);
        when(properties.isProgramsEnabled()).thenReturn(true);
        var day = java.sql.Date.valueOf("2026-08-03");
        TypedQuery<Appointment> appointments = mock();
        when(entityManager.createQuery(
                contains("COALESCE(appt.programId, 0) = :program AND appt.location = :site"), eq(Appointment.class)))
                .thenReturn(appointments);
        try (var settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            dao.searchAppointmentDaySite("999001", day, 57, "SITE1");
        }
        verify(appointments).setParameter("provider", "999001");
        verify(appointments).setParameter("day", day);
        verify(appointments).setParameter("program", 57);
        verify(appointments).setParameter("site", "SITE1");
        verify(appointments).getResultList();
    }

    @Test
    void shouldReserveProviderLockForAssignedAppointments_whenDelegatingOtherInserts() {
        Appointment unassigned = new Appointment();
        var archived = mock(io.github.carlos_emr.carlos.commn.model.AppointmentArchive.class);
        dao.persist(unassigned);
        dao.persist(archived);
        verify(entityManager, never()).createNativeQuery(any(String.class));
        verify(entityManager).persist(unassigned);
        verify(entityManager).persist(archived);
    }

    @Test
    void shouldSerializeDirectInsertsWithReservations_whenSavingAppointment() {
        Appointment appointment = new Appointment();
        appointment.setProviderNo("999001");
        when(entityManager.createNativeQuery("select provider_no from provider where provider_no = ?1 for update"))
                .thenReturn(query);
        when(query.getResultList()).thenReturn(List.of("999001"));

        dao.persist(appointment);

        var calls = inOrder(query, entityManager);
        calls.verify(query).setParameter(1, "999001");
        calls.verify(query).getResultList();
        calls.verify(entityManager).persist(appointment);
    }

    @Test
    void shouldStopBeforeInserting_whenTheProviderLockFails() {
        Appointment appointment = new Appointment();
        appointment.setProviderNo("999001");
        when(entityManager.createNativeQuery("select provider_no from provider where provider_no = ?1 for update"))
                .thenReturn(query);
        var failure = new jakarta.persistence.LockTimeoutException("Provider busy");
        when(query.getResultList()).thenThrow(failure);

        assertThatThrownBy(() -> dao.persist(appointment)).isSameAs(failure);
        verify(entityManager, never()).persist(appointment);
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
}
