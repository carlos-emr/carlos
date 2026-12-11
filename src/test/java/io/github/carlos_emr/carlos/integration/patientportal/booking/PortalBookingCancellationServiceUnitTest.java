/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.integration.patientportal.booking;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.PortalBookingOffer;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Tag("unit")
@Tag("patient-portal")
class PortalBookingCancellationServiceUnitTest {
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Instant START = Instant.parse("2027-01-15T14:00:00Z");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-13T14:00:00Z"), ZONE);
    private static final PortalBookingCancellationService.Request REQUEST =
            new PortalBookingCancellationService.Request("FAKE-slot-1", 7, 11, 123);

    private final PortalBookingOfferDao offers = mock(PortalBookingOfferDao.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final OscarLogDao audit = mock(OscarLogDao.class);
    private final PortalBookingCancellationService service = new PortalBookingCancellationService(
            offers, appointments, audit, new TransactionTemplate(mock(PlatformTransactionManager.class)), CLOCK);
    private PortalBookingOffer offer;
    private Appointment appointment;

    @BeforeEach
    void booking() {
        offer = new PortalBookingOffer();
        offer.setSlotId("FAKE-slot-1");
        offer.setPromptId(7L);
        offer.setChoiceId(11L);
        offer.setDemographicNo(123);
        offer.setProviderNo("101");
        offer.setAppointmentNo(55);
        offer.setStartTime(Date.from(START));
        offer.setDurationMinutes(15);
        offer.setStatus(PortalBookingOffer.CONFIRMED);
        appointment = new Appointment();
        appointment.setId(55);
        appointment.setProviderNo("101");
        appointment.setDemographicNo(123);
        appointment.setBookingSource(Appointment.BookingSource.PORTAL);
        appointment.setAppointmentDate(java.sql.Date.valueOf("2027-01-15"));
        appointment.setStartTime(java.sql.Time.valueOf("09:00:00"));
        appointment.setEndTime(java.sql.Time.valueOf("09:14:00"));
        appointment.setStatus("t");
        when(offers.find("FAKE-slot-1")).thenReturn(offer);
        when(offers.lockProvider("101")).thenReturn(true);
        when(offers.supportsAtomicCancellation()).thenReturn(true);
        when(offers.findFreshForUpdate("FAKE-slot-1")).thenReturn(offer);
        when(appointments.findForUpdate(55)).thenReturn(appointment);
        when(audit.findByActionAndData(PortalBookingCancellationService.AUDIT_ACTION, "slot=FAKE-slot-1 choice=11"))
                .thenReturn(List.of());
    }

    @Test
    void shouldRefuseOnlyTheSpecificStaleAppointmentLockFailure() {
        when(appointments.findForUpdate(55)).thenThrow(new IllegalStateException(new SQLException("changed", "HY000", 1020)));
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).merge(any());
        verify(audit, never()).persist(any());
    }

    @Test
    void shouldPropagateOtherAppointmentLockFailures() {
        var failure = new IllegalStateException(new SQLException("other", "HY000", 1205));
        when(appointments.findForUpdate(55)).thenThrow(failure);
        assertThatThrownBy(() -> service.cancel(REQUEST, Duration.ZERO)).isSameAs(failure);
    }

    @Test
    void shouldPropagateTheSameErrorFromAnAuditWrite() {
        var failure = new IllegalStateException(new SQLException("audit", "HY000", 1020));
        doThrow(failure).when(audit).persist(any());
        assertThatThrownBy(() -> service.cancel(REQUEST, Duration.ZERO)).isSameAs(failure);
    }

    @Test
    void shouldCancelMatchingBookingAndRequestAuditAfterAcquiringLocks() {
        assertThat(service.cancel(REQUEST, Duration.ofHours(24)))
                .isEqualTo(PortalBookingCancellationService.Outcome.CANCELLED);
        assertThat(appointment.getStatus()).isEqualTo("C");
        assertThat(appointment.getLastUpdateUser()).isEqualTo("-1");
        var order = inOrder(offers, appointments, audit);
        order.verify(offers).lockProvider("101");
        order.verify(offers).supportsAtomicCancellation();
        order.verify(offers).findFreshForUpdate("FAKE-slot-1");
        order.verify(appointments).findForUpdate(55);
        order.verify(audit).findByActionAndData(PortalBookingCancellationService.AUDIT_ACTION, "slot=FAKE-slot-1 choice=11");
        order.verify(appointments).merge(appointment);
        var row = ArgumentCaptor.forClass(OscarLog.class);
        order.verify(audit).persist(row.capture());
        assertThat(row.getValue().getProviderNo()).isEqualTo("-1");
        assertThat(row.getValue().getContentId()).isEqualTo("55");
        assertThat(row.getValue().getData()).isEqualTo("slot=FAKE-slot-1 choice=11");
    }

    @Test
    void shouldRecognizeOnlyAnAuditedRetryWithoutWritingAgain() {
        appointment.setStatus("C");
        OscarLog prior = new OscarLog();
        prior.setContentId("55");
        when(audit.findByActionAndData(PortalBookingCancellationService.AUDIT_ACTION, "slot=FAKE-slot-1 choice=11"))
                .thenReturn(List.of(prior));
        assertThat(service.cancel(REQUEST, Duration.ofHours(100)))
                .isEqualTo(PortalBookingCancellationService.Outcome.ALREADY_CANCELLED);
        verify(appointments, never()).merge(any());
        verify(audit, never()).persist(any());
    }

    @Test
    void shouldRefuseAStaffCancelledAppointmentWithoutOurAudit() {
        appointment.setStatus("C");
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldNotCancelAgainIfAnAuditedAppointmentWasReopened() {
        OscarLog prior = new OscarLog();
        prior.setContentId("55");
        when(audit.findByActionAndData(PortalBookingCancellationService.AUDIT_ACTION, "slot=FAKE-slot-1 choice=11"))
                .thenReturn(List.of(prior));
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldRefuseWithinNoticeAndAcceptTheExactBoundary() {
        assertThat(service.cancel(REQUEST, Duration.ofHours(49))).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        assertThat(service.cancel(REQUEST, Duration.ofHours(48))).isEqualTo(PortalBookingCancellationService.Outcome.CANCELLED);
    }

    @Test
    void shouldRefuseWrongPatientPromptChoiceOrUnconfirmedOffer() {
        for (var request : List.of(new PortalBookingCancellationService.Request("FAKE-slot-1", 8, 11, 123),
                new PortalBookingCancellationService.Request("FAKE-slot-1", 7, 12, 123),
                new PortalBookingCancellationService.Request("FAKE-slot-1", 7, 11, 124))) {
            assertThat(service.cancel(request, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        }
        offer.setStatus(PortalBookingOffer.BOOKED);
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldRefuseChangedAppointmentOrNonPortalBooking() {
        appointment.setStartTime(java.sql.Time.valueOf("09:01:00"));
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        appointment.setStartTime(java.sql.Time.valueOf("09:00:00"));
        appointment.setBookingSource(Appointment.BookingSource.OSCAR);
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldRefuseWhenStaffChangedSecondsWithinTheSameMinute() {
        appointment.setStartTime(java.sql.Time.valueOf("09:00:30"));
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldRefuseMissingPolicyAndUntrustedIdentifiersBeforeReading() {
        assertThat(service.cancel(REQUEST, null)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        assertThat(service.cancel(REQUEST, Duration.ofSeconds(-1))).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        assertThat(service.cancel(new PortalBookingCancellationService.Request("FAKE invalid", 7, 11, 123), Duration.ZERO))
                .isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(offers, never()).find(anyString());
    }

    @Test
    void shouldRefuseAnAmbientTransactionBeforeReading() {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
            verify(offers, never()).find(anyString());
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
    }

    @Test
    void shouldRefuseARepeatedLocalClockTime() {
        offer.setStartTime(Date.from(Instant.parse("2027-11-07T05:30:00Z")));
        appointment.setAppointmentDate(java.sql.Date.valueOf("2027-11-07"));
        appointment.setStartTime(java.sql.Time.valueOf("01:30:00"));
        appointment.setEndTime(java.sql.Time.valueOf("01:44:00"));
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).merge(any());
    }

    @Test
    void shouldRefuseWhenStorageCannotGuaranteeAtomicAudit() {
        when(offers.supportsAtomicCancellation()).thenReturn(false);
        assertThat(service.cancel(REQUEST, Duration.ZERO)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        verify(appointments, never()).findForUpdate(any());
        verify(audit, never()).persist(any());
    }

    @Test
    void shouldPropagateAuditFailureRatherThanReportSuccess() {
        doThrow(new IllegalStateException("FAKE audit failure")).when(audit).persist(any());
        assertThatThrownBy(() -> service.cancel(REQUEST, Duration.ZERO)).isInstanceOf(IllegalStateException.class);
    }
}
