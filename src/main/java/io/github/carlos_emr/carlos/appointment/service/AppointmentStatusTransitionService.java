/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.appointment.service;

import io.github.carlos_emr.carlos.appt.ApptStatusData;
import io.github.carlos_emr.carlos.commn.dao.AppointmentArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.event.EventService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.providers.gate.ProviderAddStatusValidator;
import io.github.carlos_emr.carlos.managers.AppointmentPatientAccess;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.util.function.Predicate;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Applies provider-schedule appointment status transitions as one locked,
 * transactional unit of work.
 *
 * @since 2026-07-29
 */
@Service
public class AppointmentStatusTransitionService {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private final OscarAppointmentDao appointmentDao;
    private final AppointmentArchiveDao appointmentArchiveDao;
    private final EventService eventService;
    private final SecurityInfoManager security;

    public AppointmentStatusTransitionService(
            OscarAppointmentDao appointmentDao,
            AppointmentArchiveDao appointmentArchiveDao,
            EventService eventService, SecurityInfoManager security) {
        this.security = security;
        this.appointmentDao = appointmentDao;
        this.appointmentArchiveDao = appointmentArchiveDao;
        this.eventService = eventService;
    }

    /**
     * Locks and re-reads the appointment, validates the submitted transition
     * against that locked state, then archives and updates it in one transaction.
     * The status-change event is published only after the transaction commits.
     *
     * @param appointmentNo appointment primary key
     * @param submittedProviderNo provider rendered into the schedule link
     * @param submittedCurrentStatus status rendered into the schedule link
     * @param requestedStatus requested next status
     * @param updatedBy authenticated provider applying the transition
     * @param actor the authenticated operator whose chart access is checked under lock
     * @return authoritative provider and updated status
     * @throws AppointmentStatusTransitionException when a precondition fails
     */
    @Transactional
    public TransitionResult transition(
            int appointmentNo,
            String submittedProviderNo,
            String submittedCurrentStatus,
            String requestedStatus,
            String updatedBy,
            LoggedInInfo actor) {
        return transition(appointmentNo, submittedProviderNo, submittedCurrentStatus, requestedStatus, updatedBy,
                actor, null, appointment -> true);
    }

    /**
     * The same transition, for a caller whose page draws only part of the schedule: {@code inScope}
     * is asked about the locked row, before anything else is checked or changed, so an appointment
     * moved out of the caller's view since the page drew it cannot be changed from there. Such a page
     * also sends the version it drew: a visit moved to another time keeps its provider and status, and
     * the click was meant for the time shown.
     *
     * @param appointmentNo appointment primary key
     * @param submittedProviderNo provider rendered into the schedule link
     * @param submittedCurrentStatus status rendered into the schedule link
     * @param requestedStatus requested next status
     * @param updatedBy authenticated provider applying the transition
     * @param actor the authenticated operator whose chart access is checked under lock
     * @param submittedVersion the {@link Appointment#getEditVersion() version} the page drew, or
     *                         {@code null} for a page that does not send it, which is not checked
     * @param inScope whether the caller's schedule draws the locked appointment (its provider and
     *                site, for example)
     * @return authoritative provider and updated status
     * @throws SecurityException when {@code inScope} refuses the locked appointment
     * @throws AppointmentStatusTransitionException when a precondition fails
     */
    @Transactional
    public TransitionResult transition(
            int appointmentNo,
            String submittedProviderNo,
            String submittedCurrentStatus,
            String requestedStatus,
            String updatedBy,
            LoggedInInfo actor,
            String submittedVersion,
            Predicate<Appointment> inScope) {
        if (actor == null || updatedBy == null || !updatedBy.equals(actor.getLoggedInProviderNo())
                || !security.hasPrivilege(actor, "_appointment", "w", null)) {
            throw new SecurityException("Missing appointment write privilege");
        }
        Appointment appointment = appointmentDao.findForUpdate(appointmentNo);
        if (appointment == null) {
            throw failure(
                    AppointmentStatusTransitionException.Reason.APPOINTMENT_NOT_FOUND,
                    "Appointment " + appointmentNo + " does not exist");
        }
        if (!inScope.test(appointment)) {
            throw new SecurityException("Appointment outside the caller's schedule");
        }

        AppointmentPatientAccess.require(actor, security, appointment.getDemographicNo(), "w");
        if (submittedVersion != null && !submittedVersion.equals(appointment.getEditVersion())) {
            throw failure(
                    AppointmentStatusTransitionException.Reason.STALE_VERSION,
                    "Appointment " + appointmentNo + " changed before this transition");
        }
        if (!ProviderAddStatusValidator.matchesCurrentStatus(
                appointment.getStatus(), submittedCurrentStatus)) {
            throw failure(
                    AppointmentStatusTransitionException.Reason.STALE_STATUS,
                    "Appointment " + appointmentNo + " status changed before this transition");
        }

        ApptStatusData statusData = new ApptStatusData();
        statusData.setApptStatus(appointment.getStatus());
        String calculatedNextStatus = statusData.getNextStatus();
        if (!ProviderAddStatusValidator.matchesCalculatedNextStatus(
                calculatedNextStatus, requestedStatus)) {
            throw failure(
                    AppointmentStatusTransitionException.Reason.INVALID_TRANSITION,
                    "Appointment " + appointmentNo + " transition is not allowed");
        }

        String authoritativeProviderNo = appointment.getProviderNo();
        if (authoritativeProviderNo == null
                || !authoritativeProviderNo.equals(submittedProviderNo)) {
            throw failure(
                    AppointmentStatusTransitionException.Reason.PROVIDER_MISMATCH,
                    "Appointment " + appointmentNo + " provider does not match");
        }

        appointmentArchiveDao.archiveAppointment(appointment);
        appointment.setStatus(requestedStatus);
        appointment.setLastUpdateUser(updatedBy);
        appointmentDao.merge(appointment);

        int demographicNo = appointment.getDemographicNo();
        publishAfterCommit(appointmentNo, authoritativeProviderNo, requestedStatus,
                () -> audit(actor, appointmentNo, demographicNo, requestedStatus));
        return new TransitionResult(authoritativeProviderNo, requestedStatus);
    }

    /**
     * Queues the audit row of a committed status change. Best effort, like the event: the status is
     * already stored, so an audit failure cannot undo the transition.
     */
    private static void audit(LoggedInInfo actor, int appointmentNo, int demographicNo,
                              String appointmentStatus) {
        String patient = demographicNo > 0 ? String.valueOf(demographicNo) : null;
        String data = "status=" + appointmentStatus;
        try {
            LogAction.addLog(actor, LogConst.UPDATE, LogConst.CON_APPT, String.valueOf(appointmentNo), patient, data);
        } catch (RuntimeException e) {
            LOGGER.error("Unable to queue the audit row of a committed appointment status change ({})",
                    e.getClass().getSimpleName());
        }
    }

    private void publishAfterCommit(
            int appointmentNo,
            String providerNo,
            String appointmentStatus,
            Runnable audit) {
        Runnable publish = () -> {
            // After the commit, never before: a rolled-back transition leaves no audit row
            // claiming a change, and the row is written outside the finished transaction.
            audit.run();
            try {
                eventService.appointmentStatusChanged(
                        this,
                        String.valueOf(appointmentNo),
                        providerNo,
                        appointmentStatus);
            } catch (RuntimeException e) {
                LOGGER.error(
                        "Unable to publish committed appointment status change for appointment {}",
                        appointmentNo,
                        e);
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            publish.run();
                        }
                    });
        } else {
            publish.run();
        }
    }

    private static AppointmentStatusTransitionException failure(
            AppointmentStatusTransitionException.Reason reason,
            String message) {
        return new AppointmentStatusTransitionException(reason, message);
    }

    public record TransitionResult(String providerNo, String appointmentStatus) {
    }
}
