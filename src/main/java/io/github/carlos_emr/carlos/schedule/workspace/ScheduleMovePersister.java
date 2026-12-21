/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.SortedSet;
import java.util.TreeSet;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.dao.ScheduleDateDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.managers.AppointmentUpdateException;
import io.github.carlos_emr.carlos.managers.ScheduleManager;
import io.github.carlos_emr.carlos.managers.ScheduleManager.AppointmentUpdateAction;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Stores a Schedule Workspace move that {@link ScheduleMoveValidator} accepted (#7452), checking the
 * overlap again where no other booking can slip in between.
 *
 * <p>The validator's overlap check reads the day without locks, so two users dropping appointments
 * into the same free slot at the same moment would both pass it. This transaction first takes the
 * provider row lock every booking path takes ({@code ScheduleDateDao.lockProviderForScheduleChange}:
 * the Add Appointment form, REST, the SOAP reservation, schedule overrides), then reads the target
 * day with the booking path's locking read, previous-day overnight visits included. A move whose new
 * interval now meets another active appointment, and whose user has not confirmed an overlap, is
 * refused with the confirmation list again, nothing stored.</p>
 *
 * <p>A move between columns locks both providers, in one order (by provider number), so two users
 * swapping appointments between the same two columns wait for each other instead of deadlocking.
 * The column the appointment leaves is the one {@link ScheduleMoveValidator} saw; if the appointment
 * has been moved or edited since, its version has changed and the move is refused as stale.
 * The edit itself is {@link ScheduleManager#updateAppointment}: it joins this transaction, so the
 * lock is held until the moved row commits.</p>
 *
 * <p>Nothing is read before the provider locks, and every read after them is a locking read. MariaDB
 * (11.6 and later, {@code innodb_snapshot_isolation}) takes a REPEATABLE READ transaction's snapshot
 * at its first plain read, and refuses a later locking read of a row committed after that snapshot
 * ("Record has changed since last read"). A plain read before the lock wait would therefore make
 * the waiting move fail exactly when another move has just taken the slot, instead of asking.
 * {@code ScheduleMovePersisterIntegrationTest} runs that race on H2 and on MariaDB.</p>
 *
 * @since 2026-12-21
 */
@Service
public class ScheduleMovePersister {

    private final ScheduleDateDao scheduleDateDao;
    private final OscarAppointmentDao appointmentDao;
    private final ScheduleManager scheduleManager;

    /**
     * @param scheduleDateDao the provider lock shared with every booking path
     * @param appointmentDao  the locking read of the target day
     * @param scheduleManager the versioned, archived and audited appointment edit
     */
    @Autowired
    public ScheduleMovePersister(ScheduleDateDao scheduleDateDao, OscarAppointmentDao appointmentDao,
                                 ScheduleManager scheduleManager) {
        this.scheduleDateDao = scheduleDateDao;
        this.appointmentDao = appointmentDao;
        this.scheduleManager = scheduleManager;
    }

    /**
     * Stores a move under the target provider's booking lock.
     *
     * @param loggedInInfo the caller
     * @param move         the validated move
     * @return the stored appointment, or what the user must confirm first
     * @throws AppointmentUpdateException {@code NOT_FOUND} for a missing appointment,
     *                                    {@code STALE_VERSION} for one changed since the check, or the
     *                                    versioned edit's own refusal
     * @throws SecurityException          when the caller may not write the patient's appointment
     */
    @Transactional
    public Outcome store(LoggedInInfo loggedInInfo, ScheduleMoveValidator.Move move) {
        SortedSet<String> providers = new TreeSet<>();
        providers.add(move.providerNo());
        if (move.sourceProviderNo() != null) {
            providers.add(move.sourceProviderNo());
        }
        for (String providerNo : providers) {
            // A historical row can name a provider no longer on file; only the target must exist.
            if (!scheduleDateDao.lockProviderForScheduleChange(providerNo) && providerNo.equals(move.providerNo())) {
                return Outcome.targetRefused();
            }
        }
        // Provider first, then the rows: the booking path's lock order.
        Appointment current = appointmentDao.findForUpdate(move.appointmentNo());
        if (current == null) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.NOT_FOUND);
        }
        if (!Objects.equals(current.getProviderNo(), move.sourceProviderNo())
                || !current.getEditVersion().equals(move.editVersion())) {
            // Changed since the check: the column it leaves may not be the one locked above.
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
        }
        List<String> confirm = new ArrayList<>(move.template());
        if (ScheduleMoveValidator.overlaps(appointmentDao.findDayForBooking(move.providerNo(),
                ScheduleWallClock.date(move.stored().date())), move.appointmentNo(), move.stored())) {
            confirm.add(ScheduleMoveValidator.OVERLAP);
        }
        if (!move.acknowledged().containsAll(confirm)) {
            return new Outcome(null, List.copyOf(confirm), false);
        }
        Appointment moved = scheduleManager.updateAppointment(loggedInInfo, move.appointmentNo(), move.editVersion(),
                AppointmentUpdateAction.UPDATE, appointment -> {
                    appointment.setAppointmentDate(ScheduleWallClock.date(move.stored().date()));
                    appointment.setStartTime(ScheduleWallClock.time(move.stored().start()));
                    appointment.setEndTime(ScheduleWallClock.time(move.stored().end()));
                    appointment.setProviderNo(move.providerNo());
                });
        return new Outcome(moved, null, false);
    }

    /**
     * What came of a move.
     *
     * @param moved     the stored appointment, or {@code null} when nothing was stored
     * @param confirm   what the user must confirm first, when an overlap appeared since the
     *                  validator's check
     * @param forbidden whether the target column is no longer a provider on file
     */
    public record Outcome(Appointment moved, List<String> confirm, boolean forbidden) {

        static Outcome targetRefused() {
            return new Outcome(null, null, true);
        }
    }
}
