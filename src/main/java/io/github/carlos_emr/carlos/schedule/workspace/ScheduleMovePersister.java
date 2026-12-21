/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.util.ArrayList;
import java.util.List;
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
 * The edit itself is {@link ScheduleManager#updateAppointment}: it joins this transaction, so the
 * lock is held until the moved row commits.</p>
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
     * @throws AppointmentUpdateException {@code NOT_FOUND} for a missing appointment, or the versioned
     *                                    edit's refusal ({@code STALE_VERSION} and the rest)
     * @throws SecurityException          when the caller may not write the patient's appointment
     */
    @Transactional
    public Outcome store(LoggedInInfo loggedInInfo, ScheduleMoveValidator.Move move) {
        Appointment current = appointmentDao.find(move.appointmentNo());
        if (current == null) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.NOT_FOUND);
        }
        SortedSet<String> providers = new TreeSet<>();
        providers.add(move.providerNo());
        if (current.getProviderNo() != null) {
            providers.add(current.getProviderNo());
        }
        for (String providerNo : providers) {
            // A historical row can name a provider no longer on file; only the target must exist.
            if (!scheduleDateDao.lockProviderForScheduleChange(providerNo) && providerNo.equals(move.providerNo())) {
                return Outcome.targetRefused();
            }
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
