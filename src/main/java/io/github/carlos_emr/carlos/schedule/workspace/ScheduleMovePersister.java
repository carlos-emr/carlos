/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.schedule.workspace;

import java.time.Clock;
import java.time.LocalDate;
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
 * day's rules and the overlap again where no other booking can slip in between.
 *
 * <p>The validator's overlap check reads the day without locks, so two users dropping appointments
 * into the same free slot at the same moment would both pass it. This transaction first takes the
 * provider row lock every booking path takes ({@code ScheduleDateDao.lockProviderForScheduleChange}:
 * the Add Appointment form, REST, the SOAP reservation, schedule overrides), then reads the target
 * day with the booking path's locking read, previous-day overnight visits included, then the moved
 * appointment, and then the template rules of the slots it would cover and the site the provider works
 * at that day. A move a rule now refuses is
 * refused with that rule; a move whose rules or new interval now need a confirmation the user has not
 * given (a template or date override changed in between, or another appointment took the slot) is
 * refused with the confirmation list again. Nothing is stored either way. Schedule overrides take the
 * same provider lock, so the rules read here are the ones in force when the move commits.</p>
 *
 * <p>The template code definitions (a letter's confirm rule) are shared by every provider and are
 * saved without the provider lock, so they are read here from the database, past the shared cache
 * ({@link ScheduleTemplateComposer#codesInForce}). That read sees the transaction's snapshot, which
 * MariaDB takes at the first plain read: the template's own rows, read just before the definition,
 * after every lock above is held. A definition committed before that snapshot is the one applied.
 * One committed after it, while this transaction is still open, is ordered after the move: the move
 * takes effect as if it had been stored just before the save, which reads and writes nothing the
 * move touches. A locking read of the definition would not order it the other way: on MariaDB it
 * fails ("Record has changed since last read") for exactly that save. Reading past the cache also
 * sees a save made through another server on the same database, which never evicts this server's
 * cache, and keeps this transaction from caching a definition when it commits, after a newer save
 * has evicted it (the cache defers a {@code put} to the reader's commit).</p>
 *
 * <p>A move between columns locks both providers, in one order (by provider number), so two users
 * swapping appointments between the same two columns wait for each other instead of deadlocking.
 * The column the appointment leaves is the one {@link ScheduleMoveValidator} saw; if the appointment
 * has been moved or edited since (its version, provider or site differs), the move is refused as
 * stale, and a deleted one as not found.
 * The edit itself is {@link ScheduleManager#updateAppointment}: it joins this transaction, so the
 * lock is held until the moved row commits.</p>
 *
 * <p>Nothing is read before the provider locks, and the appointment rows are read with locking
 * reads; the template, which no move changes, is read after them. MariaDB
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
    private final ScheduleTemplateComposer templateComposer;
    private final Clock clock;

    /**
     * @param scheduleDateDao  the provider lock shared with every booking path
     * @param appointmentDao   the locking read of the target day
     * @param scheduleManager  the versioned, archived and audited appointment edit
     * @param templateComposer the target slot's template rule and the day's site
     */
    @Autowired
    public ScheduleMovePersister(ScheduleDateDao scheduleDateDao, OscarAppointmentDao appointmentDao,
                                 ScheduleManager scheduleManager, ScheduleTemplateComposer templateComposer) {
        this(scheduleDateDao, appointmentDao, scheduleManager, templateComposer, Clock.systemDefaultZone());
    }

    ScheduleMovePersister(ScheduleDateDao scheduleDateDao, OscarAppointmentDao appointmentDao,
                          ScheduleManager scheduleManager, ScheduleTemplateComposer templateComposer, Clock clock) {
        this.scheduleDateDao = scheduleDateDao;
        this.appointmentDao = appointmentDao;
        this.scheduleManager = scheduleManager;
        this.templateComposer = templateComposer;
        this.clock = clock;
    }

    /**
     * Stores a move under the target provider's booking lock.
     *
     * @param loggedInInfo the caller
     * @param move         the validated move
     * @return the stored appointment, the rule that now refuses the move, or what the user must
     *         confirm first
     * @throws AppointmentUpdateException {@code NOT_FOUND} for a missing or deleted appointment,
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
        // Provider first, then the rows: the booking path's lock order. Of the rows, the target day
        // comes first, in one statement, and the moved appointment after it: when the move stays in
        // its own column and day it is one of the day's rows, already locked with them. The paths
        // that lock several appointments (the day sheet's acknowledge, group cancel and delete,
        // recurring changes) take no provider lock, so a move that locked its own row first could
        // hold a row one of them needs while waiting for a row that one holds. The order cannot rule
        // that out for a move between days, and the database locks a day's rows in the order it
        // scans them: it then ends one of the two, which stores nothing, and the controller stores a
        // move ended that way again.
        LocalDate date = move.stored().date();
        List<Appointment> day = appointmentDao.findDayForBooking(move.providerNo(), ScheduleWallClock.date(date));
        // Locks the moved row when it is not one of the day's, and reads it again either way.
        Appointment current = appointmentDao.findForUpdate(move.appointmentNo());
        if (ScheduleMoveValidator.isGone(current)) {
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.NOT_FOUND);
        }
        if (!Objects.equals(current.getProviderNo(), move.sourceProviderNo())
                || !Objects.equals(current.getLocation(), move.sourceLocation())
                || !current.getEditVersion().equals(move.editVersion())) {
            // Changed since the check: the column it leaves may not be the one locked above, nor the
            // site the validator allowed.
            throw new AppointmentUpdateException(AppointmentUpdateException.Reason.STALE_VERSION);
        }
        List<String> confirm = new ArrayList<>();
        String refused = ScheduleMoveValidator.templateRule(
                templateComposer.codesInForce(move.providerNo(), move.stored()), date, LocalDate.now(clock), confirm);
        if (refused != null) {
            return Outcome.ruleRefused(refused);
        }
        if (ScheduleMoveValidator.atOtherSite(templateComposer, move.sites(), current, move.providerNo(), date)) {
            confirm.add(ScheduleMoveValidator.OTHER_SITE);
        }
        if (ScheduleMoveValidator.overlaps(day, move.appointmentNo(), move.stored())) {
            confirm.add(ScheduleMoveValidator.OVERLAP);
        }
        if (!move.acknowledged().containsAll(confirm)) {
            return new Outcome(null, List.copyOf(confirm), false, null);
        }
        Appointment moved = scheduleManager.updateAppointment(loggedInInfo, move.appointmentNo(), move.editVersion(),
                AppointmentUpdateAction.UPDATE, appointment -> {
                    appointment.setAppointmentDate(ScheduleWallClock.date(move.stored().date()));
                    appointment.setStartTime(ScheduleWallClock.time(move.stored().start()));
                    appointment.setEndTime(ScheduleWallClock.time(move.stored().end()));
                    appointment.setProviderNo(move.providerNo());
                });
        return new Outcome(moved, null, false, null);
    }

    /**
     * What came of a move.
     *
     * @param moved     the stored appointment, or {@code null} when nothing was stored
     * @param confirm   what the user must confirm first, when the slot's rule, the day's site or an overlap has changed
     *                  since the validator's check
     * @param forbidden whether the target column is no longer a provider on file
     * @param rule      the template rule that now refuses the move ({@code templateSameDay} or
     *                  {@code templateSameWeek}), or {@code null}
     */
    public record Outcome(Appointment moved, List<String> confirm, boolean forbidden, String rule) {

        static Outcome targetRefused() {
            return new Outcome(null, null, true, null);
        }

        static Outcome ruleRefused(String rule) {
            return new Outcome(null, null, false, rule);
        }
    }
}
