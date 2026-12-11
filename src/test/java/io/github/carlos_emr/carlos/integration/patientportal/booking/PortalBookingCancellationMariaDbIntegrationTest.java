/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.integration.patientportal.booking;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.PortalBookingOffer;
import io.github.carlos_emr.carlos.integration.patientportal.PatientPortalBookingChoiceDto;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.IntegrationTestSeedService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.parallel.Isolated;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.mock;

/** Real transaction, audit rollback and concurrent retry checks on an owned Flyway schema. */
@Tag("integration")
@Tag("mariadb-native")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_DAO", matches = "true")
@EnabledIfEnvironmentVariable(named = "CARLOS_TEST_MARIADB_SCHEMA", matches = "flyway")
@Isolated("Uses committed synthetic booking and audit rows in an owned schema")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PortalBookingCancellationMariaDbIntegrationTest extends CarlosTestBase {
    private static final String PROVIDER = "997911";
    private static final int PATIENT = 997912;
    private static final String SLOT = "FAKE-cancel-4471";
    private static final String AUDIT_KEY = "slot=" + SLOT + " choice=11";
    private static final ZoneId ZONE = ZoneId.of("America/Toronto");
    private static final Instant START = Instant.parse("2027-01-15T14:00:00Z");
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2027-01-13T14:00:00Z"), ZONE);
    private static final PortalBookingCancellationService.Request REQUEST =
            new PortalBookingCancellationService.Request(SLOT, 7, 11, PATIENT);

    @Autowired private PortalBookingOfferDao offers;
    @Autowired private OscarAppointmentDao appointments;
    @Autowired private OscarLogDao audit;
    @Autowired private PlatformTransactionManager manager;
    @PersistenceContext(unitName = "entityManagerFactory") private EntityManager em;
    private Integer appointmentId;

    private TransactionTemplate tx() { return new TransactionTemplate(manager); }

    @BeforeEach
    void seedOnlyOwnedSchema() {
        appointmentId = tx().execute(status -> {
            assertThat(em.createNativeQuery("SELECT DATABASE()").getSingleResult().toString())
                    .startsWith("carlos_test_5399_dao_");
            assertThat(((Number) em.createNativeQuery("SELECT COUNT(*) FROM provider WHERE provider_no = ?1")
                    .setParameter(1, PROVIDER).getSingleResult()).intValue()).isZero();
            assertThat(((Number) em.createNativeQuery("SELECT COUNT(*) FROM demographic WHERE demographic_no = ?1")
                    .setParameter(1, PATIENT).getSingleResult()).intValue()).isZero();
            IntegrationTestSeedService.ensureProviderExists(em, PROVIDER);
            IntegrationTestSeedService.ensureDemographicExists(em, PATIENT);
            Appointment appointment = new Appointment();
            appointment.setProviderNo(PROVIDER);
            appointment.setDemographicNo(PATIENT);
            appointment.setAppointmentDate(java.sql.Date.valueOf("2027-01-15"));
            appointment.setStartTime(java.sql.Time.valueOf("09:00:00"));
            appointment.setEndTime(java.sql.Time.valueOf("09:14:00"));
            appointment.setStatus("t");
            appointment.setBookingSource(Appointment.BookingSource.PORTAL);
            em.persist(appointment);
            em.flush();
            PortalBookingOffer offer = new PortalBookingOffer();
            offer.setSlotId(SLOT);
            offer.setOperationId("FAKE-op-4471");
            offer.setPromptId(7L);
            offer.setChoiceId(11L);
            offer.setDemographicNo(PATIENT);
            offer.setProviderNo(PROVIDER);
            offer.setAppointmentNo(appointment.getId());
            offer.setStartTime(Date.from(START));
            offer.setDurationMinutes(15);
            offer.setTemplateCode("B");
            offer.setOfferedBy(PROVIDER);
            offer.setStatus(PortalBookingOffer.CONFIRMED);
            offer.setCreatedAt(Date.from(CLOCK.instant()));
            offer.setUpdatedAt(Date.from(CLOCK.instant()));
            offers.persist(offer);
            em.flush();
            return appointment.getId();
        });
    }

    @AfterEach
    void removeOnlyOwnedFixture() {
        if (appointmentId == null) return;
        tx().executeWithoutResult(status -> {
            assertThat(em.createNativeQuery("SELECT DATABASE()").getSingleResult().toString())
                    .startsWith("carlos_test_5399_dao_");
            em.createNativeQuery("DELETE FROM log WHERE action = ?1 AND data = ?2")
                    .setParameter(1, PortalBookingCancellationService.AUDIT_ACTION).setParameter(2, AUDIT_KEY).executeUpdate();
            em.createNativeQuery("DELETE FROM portal_booking_offer WHERE slot_id = ?1").setParameter(1, SLOT).executeUpdate();
            em.createNativeQuery("DELETE FROM appointment WHERE appointment_no = ?1").setParameter(1, appointmentId).executeUpdate();
            em.createNativeQuery("DELETE FROM demographic WHERE demographic_no = ?1").setParameter(1, PATIENT).executeUpdate();
            em.createNativeQuery("DELETE FROM provider WHERE provider_no = ?1").setParameter(1, PROVIDER).executeUpdate();
        });
    }

    @Test
    void shouldCommitOneCancellation_whenConcurrentRequestsRetry() throws Exception {
        var together = new CyclicBarrier(2);
        var atProviderLock = new CyclicBarrier(2);
        var connectionIds = ConcurrentHashMap.<Long>newKeySet();
        PortalBookingOfferDao observed = new PortalBookingOfferDao() {
            @Override public PortalBookingOffer find(String slot) { return offers.find(slot); }
            @Override public PortalBookingOffer findFreshForUpdate(String slot) { return offers.findFreshForUpdate(slot); }
            @Override public boolean supportsAtomicCancellation() { return offers.supportsAtomicCancellation(); }
            @Override public boolean lockProvider(String provider) {
                try {
                    atProviderLock.await(30, TimeUnit.SECONDS);
                } catch (Exception failure) {
                    throw new IllegalStateException("FAKE lock coordination failed", failure);
                }
                boolean locked = offers.lockProvider(provider);
                connectionIds.add(((Number) em.createNativeQuery("SELECT CONNECTION_ID()").getSingleResult()).longValue());
                return locked;
            }
        };
        var concurrentService = new PortalBookingCancellationService(observed, appointments, audit, tx(), CLOCK);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> {
                together.await(30, TimeUnit.SECONDS);
                return concurrentService.cancel(REQUEST, Duration.ofHours(24));
            });
            var second = pool.submit(() -> {
                together.await(30, TimeUnit.SECONDS);
                return concurrentService.cancel(REQUEST, Duration.ofHours(24));
            });
            assertThat(List.of(first.get(60, TimeUnit.SECONDS), second.get(60, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(PortalBookingCancellationService.Outcome.CANCELLED,
                            PortalBookingCancellationService.Outcome.ALREADY_CANCELLED);
        }
        assertThat(connectionIds).hasSize(2);
        tx().executeWithoutResult(status -> {
            assertThat(appointments.find(appointmentId).getStatus()).isEqualTo("C");
            assertThat(offers.find(SLOT).getStatus()).isEqualTo(PortalBookingOffer.CLOSED);
            assertThat(audit.findByActionAndData(PortalBookingCancellationService.AUDIT_ACTION, AUDIT_KEY)).hasSize(1);
        });
        var choice = new PatientPortalBookingChoiceDto(7, 11, PATIENT, SLOT, CLOCK.instant());
        var booking = new PortalBookingChoiceService(offers, mock(PortalOfferedSlotLoader.class), appointments,
                mock(DemographicDao.class), tx(), CLOCK);
        var settings = new PortalBookingSettings(java.util.Set.of('B'), 24, "in_person", null, true, 60);
        assertThat(booking.book(choice, "FAKE-key", settings).outcome())
                .isEqualTo(PortalBookingChoiceService.Outcome.CLOSED);
    }

    @Test
    void shouldRefuse_whenStaffChangesTimeConcurrently() throws Exception {
        var staffHasLock = new CountDownLatch(1);
        var cancellationReachedLock = new CountDownLatch(1);
        var staffCommitted = new CountDownLatch(1);
        var conflict = new java.util.concurrent.atomic.AtomicReference<SQLException>();
        OscarAppointmentDao observedAppointments = mock(OscarAppointmentDao.class);
        when(observedAppointments.findForUpdate(appointmentId)).thenAnswer(call -> {
            // Establish a repeatable-read snapshot before the staff transaction commits.
            em.createNativeQuery("SELECT appointment_no FROM appointment WHERE appointment_no = ?1")
                    .setParameter(1, appointmentId).getSingleResult();
            cancellationReachedLock.countDown();
            if (!staffCommitted.await(30, TimeUnit.SECONDS)) {
                throw new IllegalStateException("FAKE staff edit did not commit");
            }
            try {
                return appointments.findForUpdate(appointmentId);
            } catch (RuntimeException failure) {
                for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                    if (cause instanceof SQLException sql) conflict.set(sql);
                }
                throw failure;
            }
        });
        doAnswer(call -> {
            appointments.merge(call.getArgument(0));
            return null;
        }).when(observedAppointments).merge(any());
        var candidate = new PortalBookingCancellationService(offers, observedAppointments, audit, tx(), CLOCK);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var staff = pool.submit(() -> {
                try {
                    tx().executeWithoutResult(status -> {
                        Appointment locked = appointments.findForUpdate(appointmentId);
                        locked.setStartTime(java.sql.Time.valueOf("09:01:00"));
                        appointments.merge(locked);
                        staffHasLock.countDown();
                        try {
                            if (!cancellationReachedLock.await(30, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("FAKE cancellation did not reach the appointment lock");
                            }
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(interrupted);
                        }
                    });
                } finally {
                    staffCommitted.countDown();
                }
            });
            assertThat(staffHasLock.await(30, TimeUnit.SECONDS)).isTrue();
            var patient = pool.submit(() -> candidate.cancel(REQUEST, Duration.ofHours(24)));
            staff.get(60, TimeUnit.SECONDS);
            assertThat(patient.get(60, TimeUnit.SECONDS)).isEqualTo(PortalBookingCancellationService.Outcome.REFUSED);
        }
        assertThat((Throwable) conflict.get()).isNotNull();
        assertThat(conflict.get().getErrorCode()).isEqualTo(1020);
        assertThat(conflict.get().getSQLState()).isEqualTo("HY000");
        tx().executeWithoutResult(status -> {
            assertThat(appointments.find(appointmentId).getStatus()).isEqualTo("t");
            assertThat(((java.sql.Time) appointments.find(appointmentId).getStartTime()).toLocalTime())
                    .isEqualTo(java.time.LocalTime.of(9, 1));
            assertThat(audit.findByActionAndData(PortalBookingCancellationService.AUDIT_ACTION, AUDIT_KEY)).isEmpty();
        });
    }

    @Test
    void shouldRollBackAppointment_whenAuditInsertionFails() {
        OscarLogDao failingAudit = mock(OscarLogDao.class);
        doAnswer(call -> {
            em.flush();
            throw new IllegalStateException("FAKE audit unavailable");
        }).when(failingAudit).persist(any());
        var failing = new PortalBookingCancellationService(offers, appointments, failingAudit, tx(), CLOCK);
        Duration notice = Duration.ofHours(24);
        assertThatThrownBy(() -> failing.cancel(REQUEST, notice)).isInstanceOf(IllegalStateException.class);
        tx().executeWithoutResult(status -> {
            assertThat(appointments.find(appointmentId).getStatus()).isEqualTo("t");
            assertThat(offers.find(SLOT).getStatus()).isEqualTo(PortalBookingOffer.CONFIRMED);
            assertThat(audit.findByActionAndData(PortalBookingCancellationService.AUDIT_ACTION, AUDIT_KEY)).isEmpty();
        });
    }
}
