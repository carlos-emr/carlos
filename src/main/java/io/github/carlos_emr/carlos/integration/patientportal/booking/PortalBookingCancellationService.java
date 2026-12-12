/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: GPL-2.0-or-later */
package io.github.carlos_emr.carlos.integration.patientportal.booking;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.OscarLog;
import io.github.carlos_emr.carlos.commn.model.PortalBookingOffer;
import io.github.carlos_emr.carlos.commn.model.Provider;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Date;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Transactional CARLOS-side cancellation for a confirmed portal booking (#4471).
 *
 * <p>There is deliberately no endpoint or polling job here. A future authenticated portal
 * protocol must supply the patient and original prompt/choice/slot binding and the clinic's
 * configured minimum notice. This primitive never interprets an unauthenticated request as proof
 * of patient identity. It does not implement rescheduling or report a result to the portal.
 */
@Service
public class PortalBookingCancellationService {
    static final String AUDIT_ACTION = "PortalJob.booking-sync.cancelledByPatient";
    private static final String SCHEDULED = "t";
    private static final String CANCELLED = "C";

    /** Result of a cancellation attempt. */
    public enum Outcome {
        /** The appointment and audit were committed as cancelled. */
        CANCELLED,
        /** A previous cancellation and its audit still agree. */
        ALREADY_CANCELLED,
        /** The request could not safely be applied. */
        REFUSED
    }

    /** Original portal booking identifiers, validated upstream against the authenticated patient. */
    public record Request(String slotId, long promptId, long choiceId, int demographicNo) { }

    private final PortalBookingOfferDao offers;
    private final OscarAppointmentDao appointments;
    private final OscarLogDao audit;
    private final TransactionTemplate transactions;
    private final Clock clock;

    @Autowired
    public PortalBookingCancellationService(PortalBookingOfferDao offers, OscarAppointmentDao appointments,
            OscarLogDao audit, PlatformTransactionManager transactionManager) {
        this(offers, appointments, audit, new TransactionTemplate(transactionManager), Clock.systemDefaultZone());
    }

    PortalBookingCancellationService(PortalBookingOfferDao offers, OscarAppointmentDao appointments,
            OscarLogDao audit, TransactionTemplate transactions, Clock clock) {
        this.offers = offers;
        this.appointments = appointments;
        this.audit = audit;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * Cancel a confirmed booking only if its patient, provider, source, status and scheduled times
     * still match the original offer. Other staff edits, such as notes, are not compared. The
     * clinic's caller must supply the minimum notice. A retry is acknowledged only when the
     * original cancellation audit and cancelled appointment still agree.
     */
    public Outcome cancel(Request request, Duration minimumNotice) {
        // The pre-read and the provider-lock operation must be separate transactions. Joining an
        // outer transaction could retain an old persistence snapshot while waiting for the lock.
        if (TransactionSynchronizationManager.isActualTransactionActive()) return Outcome.REFUSED;
        if (!validRequest(request, minimumNotice)) return Outcome.REFUSED;
        // As in booking, take no consistent read before the provider lock in the write transaction.
        PortalBookingOffer seen = transactions.execute(status -> offers.find(request.slotId()));
        if (!matchesOffer(seen, request) || seen.getProviderNo() == null) return Outcome.REFUSED;
        String provider = seen.getProviderNo();
        try {
            return transactions.execute(status -> cancelLocked(request, minimumNotice, provider));
        } catch (AppointmentChanged _) {
            // The exception escaped the transaction callback, so rollback has completed before
            // returning a refusal. All other database failures must remain visible to the caller.
            return Outcome.REFUSED;
        }
    }

    private static boolean validRequest(Request request, Duration minimumNotice) {
        return request != null && request.slotId() != null && request.slotId().matches("[A-Za-z0-9_-]{1,64}")
                && request.promptId() > 0 && request.choiceId() > 0 && request.demographicNo() > 0
                && minimumNotice != null && !minimumNotice.isNegative();
    }

    private Outcome cancelLocked(Request request, Duration minimumNotice, String provider) {
        if (!offers.lockProvider(provider) || !offers.supportsAtomicCancellation()) return Outcome.REFUSED;
        PortalBookingOffer offer = offers.findFreshForUpdate(request.slotId());
        if (!matchesOffer(offer, request) || !provider.equals(offer.getProviderNo()) || offer.getAppointmentNo() == null) {
            return Outcome.REFUSED;
        }
        Appointment appointment = lockAppointment(offer.getAppointmentNo());
        if (!matchesAppointment(appointment, offer)) return Outcome.REFUSED;
        String auditKey = "slot=" + request.slotId() + " choice=" + request.choiceId();
        var existing = audit.findByActionAndData(AUDIT_ACTION, auditKey);
        if (!existing.isEmpty()) {
            return existing.size() == 1 && Objects.equals(existing.get(0).getContentId(), String.valueOf(appointment.getId()))
                    && Objects.equals(existing.get(0).getDemographicId(), offer.getDemographicNo())
                    && PortalBookingOffer.CLOSED.equals(offer.getStatus())
                    && CANCELLED.equals(appointment.getStatus()) ? Outcome.ALREADY_CANCELLED : Outcome.REFUSED;
        }
        if (!PortalBookingOffer.CONFIRMED.equals(offer.getStatus()) || !SCHEDULED.equals(appointment.getStatus())) {
            return Outcome.REFUSED;
        }
        Instant now = clock.instant();
        Instant starts = offer.getStartTime().toInstant();
        if (!starts.isAfter(now) || Duration.between(now, starts).compareTo(minimumNotice) < 0) return Outcome.REFUSED;
        appointment.setStatus(CANCELLED);
        appointment.setLastUpdateUser(Provider.SYSTEM_PROVIDER_NO);
        appointment.setUpdateDateTime(Date.from(now));
        appointments.merge(appointment);
        // Prevent a stale pending-choice poll from reporting this cancellation as booked.
        offer.setStatus(PortalBookingOffer.CLOSED);
        offer.setUpdatedAt(Date.from(now));
        // Persist directly in this transaction: an audit failure must roll the cancellation back.
        OscarLog row = new OscarLog();
        row.setProviderNo(Provider.SYSTEM_PROVIDER_NO);
        row.setAction(AUDIT_ACTION);
        row.setContent("appointment");
        row.setContentId(String.valueOf(appointment.getId()));
        row.setDemographicId(offer.getDemographicNo());
        row.setData(auditKey);
        audit.persist(row);
        return Outcome.CANCELLED;
    }

    private Appointment lockAppointment(Integer appointmentNo) {
        try {
            return appointments.findForUpdate(appointmentNo);
        } catch (RuntimeException failure) {
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                // MariaDB ER_CHECKREAD: the row changed while this locking read waited.
                if (cause instanceof SQLException sql && sql.getErrorCode() == 1020
                        && "HY000".equals(sql.getSQLState())) {
                    throw new AppointmentChanged(failure);
                }
            }
            throw failure;
        }
    }

    private static final class AppointmentChanged extends RuntimeException {
        private AppointmentChanged(Throwable cause) { super(cause); }
    }

    private static boolean matchesOffer(PortalBookingOffer offer, Request request) {
        return offer != null && (PortalBookingOffer.CONFIRMED.equals(offer.getStatus())
                || PortalBookingOffer.CLOSED.equals(offer.getStatus()))
                && Objects.equals(offer.getSlotId(), request.slotId())
                && Objects.equals(offer.getPromptId(), request.promptId())
                && Objects.equals(offer.getChoiceId(), request.choiceId())
                && offer.getDemographicNo() == request.demographicNo()
                && offer.getStartTime() != null && offer.getDurationMinutes() > 0;
    }

    private boolean matchesAppointment(Appointment appointment, PortalBookingOffer offer) {
        if (appointment == null || !Objects.equals(appointment.getId(), offer.getAppointmentNo())
                || appointment.getBookingSource() != Appointment.BookingSource.PORTAL
                || appointment.getDemographicNo() != offer.getDemographicNo()
                || !Objects.equals(appointment.getProviderNo(), offer.getProviderNo())
                || appointment.getAppointmentDate() == null || appointment.getStartTime() == null
                || appointment.getEndTime() == null) return false;
        ZoneId zone = clock.getZone();
        var original = offer.getStartTime().toInstant().atZone(zone);
        var originalEnd = original.plusMinutes(offer.getDurationMinutes() - 1L);
        // A TIME column cannot identify which occurrence of a repeated local clock time was booked.
        // Refuse ambiguous or cross-day schedules instead of cancelling the wrong occurrence.
        if (original.getSecond() != 0 || original.getNano() != 0
                || !originalEnd.toLocalDate().equals(original.toLocalDate())
                || zone.getRules().getValidOffsets(original.toLocalDateTime()).size() != 1
                || zone.getRules().getValidOffsets(originalEnd.toLocalDateTime()).size() != 1) return false;
        LocalDate actualDate = appointment.getAppointmentDate() instanceof java.sql.Date date
                ? date.toLocalDate() : Instant.ofEpochMilli(appointment.getAppointmentDate().getTime()).atZone(zone).toLocalDate();
        return actualDate.equals(original.toLocalDate())
                && timeOf(appointment.getStartTime(), zone).equals(original.toLocalTime())
                && timeOf(appointment.getEndTime(), zone).equals(originalEnd.toLocalTime());
    }

    private static LocalTime timeOf(Date value, ZoneId zone) {
        return (value instanceof java.sql.Time time ? time.toLocalTime()
                : Instant.ofEpochMilli(value.getTime()).atZone(zone).toLocalTime());
    }
}
