/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.appointment.reminder;

import io.github.carlos_emr.carlos.commn.dao.AppointmentReminderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.OscarAppointmentDao;
import io.github.carlos_emr.carlos.commn.model.Appointment;
import io.github.carlos_emr.carlos.commn.model.AppointmentReminder;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

import java.text.MessageFormat;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #5887: the reminder service records the Add/Edit choice and sends what is due, once per appointment start.
 * The DAOs are mocked; the claim answers as the database would. FAKE patients only.
 */
@Tag("unit")
@Tag("appointment")
@DisplayName("Appointment reminder service")
class AppointmentReminderServiceUnitTest extends CarlosUnitTestBase {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 12, 10, 0);
    private static final int APPOINTMENT = 101;
    private static final int PATIENT = 42;

    private final AppointmentReminderDao reminders = mock(AppointmentReminderDao.class);
    private final OscarAppointmentDao appointments = mock(OscarAppointmentDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private final List<ClaimedReminder> handed = new ArrayList<>();
    private Function<ClaimedReminder, ReminderOutcome> channelAnswer = claimed -> new ReminderOutcome(AppointmentReminderStatus.SENT, 900);
    private AppointmentReminderService service;

    @BeforeEach
    void setUpService() {
        // A mock's default answer (false) would mean "no patient row" and fail every same-visit check closed.
        when(patients.lockForMerge(any())).thenReturn(true);
        service = serviceWith(TransactionOperations.withoutTransaction(), NOW);
    }

    /** The service with an email channel that records what it was handed, its clock at {@code now}. */
    private AppointmentReminderService serviceWith(TransactionOperations visitTransactions, LocalDateTime now) {
        AppointmentReminderChannel email = new AppointmentReminderChannel() {
            @Override
            public ReminderChannel channel() {
                return ReminderChannel.EMAIL;
            }

            @Override
            public ReminderOutcome send(ClaimedReminder reminder) {
                handed.add(reminder);
                return channelAnswer.apply(reminder);
            }
        };
        return new AppointmentReminderService(reminders, appointments, patients, () -> List.of(email),
                TransactionOperations.withoutTransaction(), visitTransactions,
                new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2)), Clock.fixed(now.atZone(ZONE).toInstant(), ZONE));
    }

    private static Date at(LocalDateTime time) {
        return Date.from(time.atZone(ZONE).toInstant());
    }

    private static Appointment appointment(LocalDateTime start, int patient, String status) {
        Appointment appointment = new Appointment();
        appointment.setId(APPOINTMENT);
        appointment.setAppointmentDate(at(start));
        appointment.setStartTime(at(start));
        appointment.setDemographicNo(patient);
        appointment.setStatus(status);
        // Booked days ago and not changed since, unless a test says otherwise.
        appointment.setCreateDateTime(at(NOW.minusDays(3)));
        appointment.setUpdateDateTime(at(NOW.minusDays(3)));
        return appointment;
    }

    private static AppointmentReminder requested() {
        AppointmentReminder reminder = AppointmentReminder.requested(APPOINTMENT, ReminderChannel.EMAIL, "999998", at(NOW.minusDays(3)));
        ReflectionTestUtils.setField(reminder, "id", 7L);
        return reminder;
    }

    /** The DAOs as the database would answer: the candidate, the claim, and the row read back by id. */
    private void stored(AppointmentReminder reminder, Appointment candidate, Appointment atClaim) {
        when(reminders.findDue(eq(ReminderChannel.EMAIL), any(), any(), anyInt(), any(), anyInt()))
                .thenReturn(List.of(new ReminderCandidate(reminder, candidate)));
        when(reminders.claim(any(), anyString(), any(), any())).thenAnswer(call -> {
            Collection<Long> ids = call.getArgument(0);
            if (!ids.contains(reminder.getId())) {
                return List.of();
            }
            reminder.claim(call.getArgument(1), call.getArgument(2));
            return List.of(reminder);
        });
        when(appointments.find(Integer.valueOf(APPOINTMENT))).thenReturn(atClaim);
        when(reminders.find(Long.valueOf(7L))).thenReturn(reminder);
    }

    /**
     * Group Appt books the patient with several providers at the same time. Only one booking holds the reminder,
     * but another booking's box can be ticked later on Edit: the patient still gets one reminder for the visit.
     */
    @Nested
    @DisplayName("Bookings for the same visit")
    class SameVisit {

        private final LocalDateTime start = NOW.plusHours(20);

        private ReminderCandidate sibling(long id, String status, AppointmentReminderStatus outcome) {
            Appointment other = appointment(start, PATIENT, status);
            other.setId(APPOINTMENT + 1);
            AppointmentReminder reminder = AppointmentReminder.requested(APPOINTMENT + 1, ReminderChannel.EMAIL, "999998",
                    at(NOW.minusDays(1)));
            ReflectionTestUtils.setField(reminder, "id", id);
            if (outcome != null) {
                reminder.startSending(at(start), PATIENT, at(NOW.minusHours(1)));
                if (outcome != AppointmentReminderStatus.SENDING) {
                    reminder.finish(outcome, 899, at(NOW.minusHours(1)));
                }
            }
            return new ReminderCandidate(reminder, other);
        }

        /** A sibling that failed this start and has no retry left: both of its attempts are spent. */
        private ReminderCandidate failedForGood(long id) {
            ReminderCandidate sibling = sibling(id, "t", AppointmentReminderStatus.FAILED);
            sibling.reminder().startSending(at(start), PATIENT, at(NOW.minusMinutes(40)));
            sibling.reminder().finish(AppointmentReminderStatus.FAILED, null, at(NOW.minusMinutes(40)));
            return sibling;
        }

        private void siblings(ReminderCandidate... found) {
            when(reminders.findSameVisit(eq(ReminderChannel.EMAIL), eq(PATIENT), eq(start), eq(7L), any()))
                    .thenReturn(List.of(found));
        }

        /**
         * #5887 (review): another booking at the same time holds an earlier reminder, which goes first. Until it has
         * gone, this one waits (not attempted, claim released) rather than ending as covered, so it can still send if
         * that one never does.
         */
        @Test
        void shouldWaitForTheEarlierBooking_whileItsReminderHasNotGoneYet() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(3L, "t", null));

            ReminderRun run = service.processDue(10);

            assertThat(handed).as("never sent twice for one visit").isEmpty();
            assertThat(run).isEqualTo(new ReminderRun(1, 0, 0));
            assertThat(reminder.getLastStatus()).as("not attempted").isNull();
            assertThat(reminder.getClaimToken()).as("released for the next run").isNull();
        }

        @ParameterizedTest(name = "{0}")
        // QUEUED: a text handed to the SMS queue (#884) counts as sent for the visit.
        @ValueSource(strings = {"SENT", "UNCONFIRMED", "QUEUED"})
        void shouldRecordTheReminderAsCovered_whenAnotherBookingWasAlreadyRemindedForTheStart(String outcome) {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(12L, "t", AppointmentReminderStatus.valueOf(outcome)));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.DUPLICATE);
        }

        @Test
        void shouldSend_whenTheOtherBookingIsLaterAndNotYetRemindedOrCancelled() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(12L, "t", null), sibling(3L, "C", null), sibling(14L, "t", AppointmentReminderStatus.BLOCKED_CONSENT));

            service.processDue(10);

            // A later booking waits for this one; a cancelled booking never covers it; a refusal is no reminder.
            assertThat(handed).hasSize(1);
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
        }

        /** Fail closed: never risk a second email. A definite failure, so its one retry checks again. */
        @Test
        void shouldNotSendButRecordAFailure_whenTheSameVisitCannotBeChecked() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            when(reminders.findSameVisit(any(), anyInt(), any(), anyLong(), any())).thenThrow(new IllegalStateException("FAKE"));

            try (LogCapture log = LogCapture.forLogger(AppointmentReminderService.class)) {
                service.processDue(10);

                assertThat(handed).isEmpty();
                assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.FAILED);
                assertThat(reminder.getAttempts()).as("its one retry is left").isEqualTo(1);
                assertThat(log.events()).filteredOn(event -> event.getLevel() == org.apache.logging.log4j.Level.WARN)
                        .extracting(event -> event.getMessage().getFormattedMessage())
                        .singleElement().satisfies(message -> assertThat(message)
                                .isEqualTo("Appointment reminder 7 could not be checked for the same visit "
                                        + "(java.lang.IllegalStateException); not sent")
                                .doesNotContain(String.valueOf(PATIENT)).doesNotContain(String.valueOf(APPOINTMENT))
                                .doesNotContain("FAKE"));
            }
        }

        /** A visit transaction that gives no answer marked nothing: nothing is sent, never unchecked. */
        @Test
        void shouldSendNothing_whenTheVisitTransactionGivesNoAnswer() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            TransactionOperations noAnswer = new TransactionOperations() {
                @Override
                public <T> T execute(TransactionCallback<T> action) {
                    return null;
                }
            };

            serviceWith(noAnswer, NOW).processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).as("not attempted").isNull();
        }

        /**
         * #5887 (review): two servers must not both decide to send for one visit. The patient's row is locked before
         * the other bookings are read, and the reminder is marked as being sent before that transaction commits, so
         * a second server waits on the lock and then reads this one's mark.
         */
        @Test
        void shouldLockThePatientBeforeReadingTheOtherBookings_andMarkBeforeCommit() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            List<String> steps = new ArrayList<>();
            when(patients.lockForMerge(any())).thenAnswer(call -> {
                steps.add("lock:" + call.getArgument(0));
                return true;
            });
            when(reminders.findSameVisit(any(), anyInt(), any(), anyLong(), any())).thenAnswer(call -> {
                steps.add("siblings");
                return List.of();
            });
            TransactionOperations recording = new TransactionOperations() {
                @Override
                public <T> T execute(TransactionCallback<T> action) {
                    steps.add("begin");
                    T result = action.doInTransaction(null);
                    steps.add("commit:" + reminder.getLastStatus());
                    return result;
                }
            };

            serviceWith(recording, NOW).processDue(10);

            assertThat(steps).containsExactly("begin", "lock:" + PATIENT, "siblings",
                    "commit:" + AppointmentReminderStatus.SENDING);
            assertThat(handed).hasSize(1);
        }

        /** The step must see what another server committed while it waited on the lock (see the MariaDB test). */
        @Test
        void shouldRunTheSameVisitStepAtReadCommitted() {
            assertThat(AppointmentReminderService.visitTransactions(mock(PlatformTransactionManager.class))
                    .getIsolationLevel()).isEqualTo(TransactionDefinition.ISOLATION_READ_COMMITTED);
        }

        /** No patient row to lock: the visit cannot be decided, so fail closed as for any failed check. */
        @Test
        void shouldNotSendButRecordAFailure_whenThePatientRowCannotBeLocked() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            when(patients.lockForMerge(any())).thenReturn(false);

            try (LogCapture log = LogCapture.forLogger(AppointmentReminderService.class)) {
                service.processDue(10);

                assertThat(handed).isEmpty();
                assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.FAILED);
                assertThat(reminder.getAttempts()).as("its one retry is left").isEqualTo(1);
                verify(reminders, never()).findSameVisit(any(), anyInt(), any(), anyLong(), any());
                assertThat(log.events()).filteredOn(event -> event.getLevel() == org.apache.logging.log4j.Level.WARN)
                        .extracting(event -> event.getMessage().getFormattedMessage())
                        .singleElement().satisfies(message -> assertThat(message)
                                .startsWith("Appointment reminder 7 could not be checked for the same visit")
                                .doesNotContain(String.valueOf(PATIENT)).doesNotContain(String.valueOf(APPOINTMENT)));
            }
        }

        /**
         * #5887 (second read): the booking is read before the patient lock. One given to another patient, or moved,
         * while this server waited on the lock is seen only when it is read again after the lock: it is then left to
         * a later run, which decides it under the right patient's lock, and nothing is decided for the old one.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"given to another patient", "moved"})
        void shouldReleaseTheClaimWithoutChecking_whenTheBookingChangedWhileWaitingForTheLock(String change) {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            doAnswer(call -> {
                if (change.equals("moved")) {
                    appointment.setStartTime(at(start.plusMinutes(15)));
                } else {
                    appointment.setDemographicNo(PATIENT + 1);
                }
                return null;
            }).when(appointments).refresh(appointment);

            ReminderRun run = service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(run.sent()).isZero();
            verify(reminders, never()).findSameVisit(any(), anyInt(), any(), anyLong(), any());
            assertThat(reminder.getLastStatus()).as("never marked as being sent").isNull();
            assertThat(reminder.getClaimToken()).as("released for the next run").isNull();
        }

        /**
         * An earlier booking that joins the visit while a later one's reminder is being sent (re-ticked, moved onto
         * this start, or un-cancelled) waits: it is not attempted, and the next run looks again.
         */
        @Test
        void shouldWaitForTheNextRun_whileAnotherBookingsReminderForTheStartIsBeingSent() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(12L, "t", AppointmentReminderStatus.SENDING));

            ReminderRun run = service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(run.sent()).isZero();
            assertThat(reminder.getLastStatus()).as("not attempted").isNull();
            assertThat(reminder.getAttempts()).isZero();
            assertThat(reminder.getClaimToken()).as("released for the next run").isNull();
        }

        @Test
        void shouldSend_whenTheEarlierBookingEndedThisStartWithoutAReminder() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(3L, "t", AppointmentReminderStatus.NO_SENDER), failedForGood(4L));

            service.processDue(10);

            // Neither earlier booking will send for this start, so this one must.
            assertThat(handed).hasSize(1);
        }

        /** If that retry fails too, this booking is still free to send: it waits, it is not covered. */
        @Test
        void shouldWait_forAnEarlierBookingWithItsRetryStillLeft() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(3L, "t", AppointmentReminderStatus.FAILED));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).as("not attempted").isNull();
            assertThat(reminder.getClaimToken()).as("released for the next run").isNull();
        }

        /**
         * The booking as it is now, after staff changed it: unticked, cancelled, deleted (the query then finds the
         * reminder without its booking), or moved to another time.
         */
        private ReminderCandidate changed(ReminderCandidate sibling, String change) {
            switch (change) {
                case "unticked" -> sibling.reminder().withdraw("999998", at(NOW.minusMinutes(30)));
                case "cancelled" -> sibling.appointment().setStatus("C");
                case "deleted" -> {
                    return new ReminderCandidate(sibling.reminder(), null);
                }
                default -> {
                    Appointment moved = appointment(start.plusHours(1), PATIENT, "t");
                    moved.setId(sibling.appointment().getId());
                    return new ReminderCandidate(sibling.reminder(), moved);
                }
            }
            return sibling;
        }

        /**
         * A booking whose reminder already went for this visit covers it whatever staff did to the booking after:
         * unticked its box, cancelled it, moved it or deleted it. Otherwise ticking another booking sends a second
         * email.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"unticked", "cancelled", "moved", "deleted"})
        void shouldRecordTheReminderAsCovered_whenTheBookingThatWasRemindedChangedAfter(String change) {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(changed(sibling(12L, "t", AppointmentReminderStatus.SENT), change));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.DUPLICATE);
        }

        /**
         * #884 (review): a text handed to the SMS queue covers the visit as a sent email does, also after its booking
         * was unticked, cancelled or moved, so the decision is pinned here as well as the H2 query.
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"unticked", "cancelled", "moved"})
        void shouldRecordTheReminderAsCovered_whenTheBookingWhoseTextWasQueuedChangedAfter(String change) {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(changed(sibling(12L, "t", AppointmentReminderStatus.QUEUED), change));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.DUPLICATE);
        }

        /** #884 (review): a text handed to the SMS queue is handed over, so the query also reads queued ones. */
        @Test
        void shouldAskForQueuedTexts_amongTheRemindersHandedOver() {
            assertThat(AppointmentReminderService.HANDED_OVER).contains(AppointmentReminderStatus.QUEUED);
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);

            service.processDue(10);

            verify(reminders).findSameVisit(eq(ReminderChannel.EMAIL), eq(PATIENT), eq(start), eq(7L),
                    org.mockito.ArgumentMatchers.argThat(statuses -> statuses.contains(AppointmentReminderStatus.QUEUED)));
        }

        /** A booking not yet reminded that left the visit will never send for it: this one must. */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"unticked", "cancelled", "moved", "deleted"})
        void shouldSend_whenTheEarlierBookingLeftTheVisitBeforeItsReminder(String change) {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(changed(sibling(3L, "t", null), change));

            service.processDue(10);

            assertThat(handed).hasSize(1);
        }

        /** An earlier booking's retry that the cutoff rules out will never send: this one must. */
        @Test
        void shouldSend_whenTheEarlierBookingsRetryCannotRunBeforeTheCutoff() {
            LocalDateTime soon = NOW.plusMinutes(140);
            Appointment appointment = appointment(soon, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            Appointment other = appointment(soon, PATIENT, "t");
            other.setId(APPOINTMENT + 1);
            AppointmentReminder failed = AppointmentReminder.requested(APPOINTMENT + 1, ReminderChannel.EMAIL, "999998",
                    at(NOW.minusDays(1)));
            ReflectionTestUtils.setField(failed, "id", 3L);
            // Failed 5 minutes ago: its retry would be at 10:25, after the 10:20 cutoff.
            failed.startSending(at(soon), PATIENT, at(NOW.minusMinutes(5)));
            failed.finish(AppointmentReminderStatus.FAILED, null, at(NOW.minusMinutes(5)));
            when(reminders.findSameVisit(eq(ReminderChannel.EMAIL), eq(PATIENT), eq(soon), eq(7L), any()))
                    .thenReturn(List.of(new ReminderCandidate(failed, other)));

            service.processDue(10);

            assertThat(handed).hasSize(1);
        }

        /** A version of this booking as the archive keeps it: at {@code when}, saved at {@code saved}. */
        private io.github.carlos_emr.carlos.commn.model.AppointmentArchive version(LocalDateTime when, LocalDateTime saved) {
            io.github.carlos_emr.carlos.commn.model.AppointmentArchive version = new io.github.carlos_emr.carlos.commn.model.AppointmentArchive();
            version.setAppointmentDate(java.sql.Date.valueOf(when.toLocalDate()));
            version.setStartTime(java.sql.Time.valueOf(when.toLocalTime()));
            version.setUpdateDateTime(at(saved));
            return version;
        }

        /**
         * #5887 (review): a booking moved into this start after another booking's reminder went for it is reminded
         * for it, once that booking has left (here, moved away). The earlier reminder was about the other booking.
         */
        @Test
        void shouldReadTheBookingHistoryOnce_whenSeveralDepartedBookingsWereReminded() {
            Appointment appointment = appointment(start, PATIENT, "t");
            appointment.setUpdateDateTime(at(NOW.minusMinutes(30)));
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            when(reminders.findArchivedVersions(APPOINTMENT, PATIENT))
                    .thenReturn(List.of(version(start.plusHours(5), NOW.minusDays(3))));
            ReminderCandidate earlier = changed(sibling(12L, "t", AppointmentReminderStatus.SENT), "moved");
            ReminderCandidate later = changed(sibling(14L, "t", AppointmentReminderStatus.SENT), "moved");
            // This booking arrived after the first handover but before the second.
            later.reminder().startSending(at(start), PATIENT, at(NOW.minusMinutes(20)));
            later.reminder().finish(AppointmentReminderStatus.SENT, null, at(NOW.minusMinutes(20)));
            siblings(earlier, later);

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.DUPLICATE);
            verify(reminders).findArchivedVersions(APPOINTMENT, PATIENT);
        }

        @Test
        void shouldSend_whenThisBookingMovedIntoTheStartAfterTheOtherWasReminded() {
            Appointment appointment = appointment(start, PATIENT, "t");
            appointment.setUpdateDateTime(at(NOW.minusMinutes(30)));
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            // Booked at another time three days ago; moved here 30 minutes ago, after the other went an hour ago.
            when(reminders.findArchivedVersions(APPOINTMENT, PATIENT))
                    .thenReturn(List.of(version(start.plusHours(5), NOW.minusDays(3))));
            siblings(changed(sibling(12L, "t", AppointmentReminderStatus.SENT), "moved"));

            service.processDue(10);

            assertThat(handed).hasSize(1);
        }

        /**
         * A booking that was already at this start when the other's reminder went is covered by it even after the
         * other is cancelled, and even though ticking its own box has saved it since.
         */
        @Test
        void shouldRecordTheReminderAsCovered_whenThisBookingWasHereBeforeTheOtherWasRemindedAndCancelled() {
            Appointment appointment = appointment(start, PATIENT, "t");
            appointment.setUpdateDateTime(at(NOW.minusMinutes(10)));
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            // Saved again 10 minutes ago (its box ticked), at the same start as when booked.
            when(reminders.findArchivedVersions(APPOINTMENT, PATIENT))
                    .thenReturn(List.of(version(start, NOW.minusDays(3))));
            siblings(changed(sibling(12L, "t", AppointmentReminderStatus.SENT), "cancelled"));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.DUPLICATE);
        }

        /**
         * A booking with no creation time and no archived version cannot tell since when it has been at this start, so
         * it counts as already here: the other booking's reminder, which went before that booking moved away, covers
         * it. Its last save (ticking its box, 10 minutes ago) is not taken as the time it arrived.
         */
        @Test
        void shouldRecordTheReminderAsCovered_whenThisBookingHasNoCreationTimeAndTheOtherHasLeft() {
            Appointment appointment = appointment(start, PATIENT, "t");
            appointment.setCreateDateTime(null);
            appointment.setUpdateDateTime(at(NOW.minusMinutes(10)));
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            when(reminders.findArchivedVersions(APPOINTMENT, PATIENT)).thenReturn(List.of());
            siblings(changed(sibling(12L, "t", AppointmentReminderStatus.SENT), "moved"));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.DUPLICATE);
        }

        @Test
        void shouldReadSinceWhenTheBookingIsAtItsStart_fromItsArchivedVersions() {
            Appointment appointment = appointment(start, PATIENT, "t");
            appointment.setUpdateDateTime(at(NOW.minusMinutes(5)));
            assertThat(service.atStartSince(appointment, start)).as("never changed: booked here")
                    .isEqualTo(NOW.minusDays(3));

            when(reminders.findArchivedVersions(APPOINTMENT, PATIENT)).thenReturn(List.of(
                    version(start, NOW.minusHours(2)), version(start.minusDays(1), NOW.minusDays(2)),
                    version(start, NOW.minusDays(3))));
            assertThat(service.atStartSince(appointment, start))
                    .as("moved here by the version saved 2 hours ago, then saved again 5 minutes ago")
                    .isEqualTo(NOW.minusHours(2));

            appointment.setCreateDateTime(null);
            when(reminders.findArchivedVersions(APPOINTMENT, PATIENT)).thenReturn(List.of());
            // Not its last save, which ticking the box moves: since when it has been at its start is unknown, which
            // counts as already here (one reminder).
            assertThat(service.atStartSince(appointment, start)).as("no creation time: since when is unknown").isNull();
        }

        /**
         * #884: a channel's quiet hours count too. A failure at 20:45 for a 09:30 start would retry at 21:15, inside
         * the quiet hours, and they end at 08:00, after the 07:30 cutoff: that retry never runs, so this one sends.
         */
        @Test
        void shouldSend_whenTheEarlierBookingsRetryFallsInTheChannelsQuietHours() {
            LocalDateTime evening = NOW.withHour(20).withMinute(50);
            LocalDateTime morning = NOW.plusDays(1).withHour(9).withMinute(30);
            ReminderWindow quiet = new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2),
                    java.time.LocalTime.of(21, 0), java.time.LocalTime.of(8, 0));
            AppointmentReminderChannel channel = new AppointmentReminderChannel() {
                @Override
                public ReminderChannel channel() {
                    return ReminderChannel.EMAIL;
                }

                @Override
                public ReminderOutcome send(ClaimedReminder claimed) {
                    handed.add(claimed);
                    return new ReminderOutcome(AppointmentReminderStatus.SENT, 900);
                }

                @Override
                public Optional<ReminderWindow> window() {
                    return Optional.of(quiet);
                }
            };
            AppointmentReminderService atEvening = new AppointmentReminderService(reminders, appointments, patients,
                    () -> List.of(channel), TransactionOperations.withoutTransaction(),
                    TransactionOperations.withoutTransaction(), new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2)),
                    Clock.fixed(evening.atZone(ZONE).toInstant(), ZONE));
            Appointment appointment = appointment(morning, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            Appointment other = appointment(morning, PATIENT, "t");
            other.setId(APPOINTMENT + 1);
            AppointmentReminder failed = AppointmentReminder.requested(APPOINTMENT + 1, ReminderChannel.EMAIL, "999998",
                    at(NOW.minusDays(1)));
            ReflectionTestUtils.setField(failed, "id", 3L);
            failed.startSending(at(morning), PATIENT, at(evening.minusMinutes(5)));
            failed.finish(AppointmentReminderStatus.FAILED, null, at(evening.minusMinutes(5)));
            when(reminders.findSameVisit(eq(ReminderChannel.EMAIL), eq(PATIENT), eq(morning), eq(7L), any()))
                    .thenReturn(List.of(new ReminderCandidate(failed, other)));

            atEvening.processDue(10);

            assertThat(handed).hasSize(1);
        }

        @ParameterizedTest(name = "{0} minutes after quiet hours")
        @ValueSource(ints = {1, 5, 6})
        void shouldYieldOnlyWhenTheRetryWindowLastsLongerThanTheJobPeriod(int minutes) {
            LocalDateTime evening = NOW.withHour(20).withMinute(50);
            LocalDateTime morning = NOW.plusDays(1).withHour(10).withMinute(minutes);
            ReminderWindow quiet = new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2),
                    java.time.LocalTime.of(21, 0), java.time.LocalTime.of(8, 0));
            AppointmentReminderChannel channel = new AppointmentReminderChannel() {
                @Override
                public ReminderChannel channel() {
                    return ReminderChannel.EMAIL;
                }

                @Override
                public ReminderOutcome send(ClaimedReminder claimed) {
                    handed.add(claimed);
                    return new ReminderOutcome(AppointmentReminderStatus.SENT, 900);
                }

                @Override
                public Optional<ReminderWindow> window() {
                    return Optional.of(quiet);
                }
            };
            AppointmentReminderService atEvening = new AppointmentReminderService(reminders, appointments, patients,
                    () -> List.of(channel), TransactionOperations.withoutTransaction(),
                    TransactionOperations.withoutTransaction(), new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2)),
                    Clock.fixed(evening.atZone(ZONE).toInstant(), ZONE));
            Appointment appointment = appointment(morning, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            Appointment other = appointment(morning, PATIENT, "t");
            other.setId(APPOINTMENT + 1);
            AppointmentReminder failed = AppointmentReminder.requested(APPOINTMENT + 1, ReminderChannel.EMAIL, "999998",
                    at(NOW.minusDays(1)));
            ReflectionTestUtils.setField(failed, "id", 3L);
            failed.startSending(at(morning), PATIENT, at(evening.minusMinutes(5)));
            failed.finish(AppointmentReminderStatus.FAILED, null, at(evening.minusMinutes(5)));
            when(reminders.findSameVisit(eq(ReminderChannel.EMAIL), eq(PATIENT), eq(morning), eq(7L), any()))
                    .thenReturn(List.of(new ReminderCandidate(failed, other)));

            atEvening.processDue(10);

            assertThat(handed).hasSize(minutes > 5 ? 0 : 1);
            // The sibling still has time to retry. This booking waits, eligible to be claimed again.
            assertThat(reminder.getClaimToken()).isNull();
            assertThat(reminder.getLastStatus()).isEqualTo(minutes > 5
                    ? null : AppointmentReminderStatus.SENT);
        }

        @Test
        void shouldSend_whenALaterBookingYieldedToThisOne() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(12L, "t", AppointmentReminderStatus.DUPLICATE));

            service.processDue(10);

            // The later booking was recorded as covered by this one: it must not cover this one in return.
            assertThat(handed).hasSize(1);
        }

        /**
         * #5887 (review): a booking recorded as covered sent nothing itself, so it never covers another. Here the
         * booking that covered it has since been deleted, and the earlier, covered booking is the only one left.
         */
        @Test
        void shouldSend_whenTheOnlyEarlierBookingWasItselfCovered() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            siblings(sibling(3L, "t", AppointmentReminderStatus.DUPLICATE));

            service.processDue(10);

            assertThat(handed).hasSize(1);
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
        }

        /**
         * #5887 (review): a reminder that went to a booking's earlier patient (Edit gave the booking to this patient
         * since) is no reminder for this patient: it covers nothing here.
         */
        @Test
        void shouldSend_whenTheOtherBookingsReminderWentToItsEarlierPatient() {
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);
            ReminderCandidate reassigned = sibling(12L, "t", null);
            reassigned.reminder().startSending(at(start), PATIENT + 1, at(NOW.minusHours(1)));
            reassigned.reminder().finish(AppointmentReminderStatus.SENT, 899, at(NOW.minusHours(1)));
            siblings(reassigned);

            service.processDue(10);

            // That later booking is due again for this patient, and yields to this one: one reminder, from here.
            assertThat(handed).hasSize(1);
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
        }

        /**
         * #5887 (review): a booking moved after its claim, from a time another booking already covers to a free one,
         * is decided, and marked, for the time it has when the step reads it: the old time's decision is never applied.
         */
        @Test
        void shouldCheckTheStartItMarks_whenTheBookingMovedAfterItsClaim() {
            LocalDateTime free = start.plusHours(1);
            Appointment covered = appointment(start, PATIENT, "t");
            Appointment moved = appointment(free, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, covered, covered);
            // Read by the claim at the covered time; moved before the step reads it.
            when(appointments.find(Integer.valueOf(APPOINTMENT))).thenReturn(covered, moved);
            siblings(sibling(12L, "t", AppointmentReminderStatus.SENT));

            service.processDue(10);

            assertThat(handed).extracting(ClaimedReminder::start).containsExactly(free);
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
            assertThat(reminder.getSentFor()).isEqualTo(at(free));
            verify(appointments, times(2)).find(Integer.valueOf(APPOINTMENT));
            verify(reminders, never()).findSameVisit(any(), anyInt(), eq(start), anyLong(), any());
        }

        @Test
        void shouldSayAnotherBookingCarriesTheReminder_onTheStatusLine() {
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(5)));
            reminder.finish(AppointmentReminderStatus.DUPLICATE, null, at(NOW.minusMinutes(5)));
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.of(reminder));

            assertThat(service.statusLine(appointment(start, PATIENT, "t"), Locale.ENGLISH))
                    .contains(new ReminderStatusLine("appointment.reminder.status.duplicate", ""));
        }
    }

    @Nested
    @DisplayName("Sending what is due")
    class Sending {

        @Test
        void shouldSendOnceAndRecordTheEmailLog_whenTheAppointmentIsDue() {
            LocalDateTime start = NOW.plusHours(20);
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);

            ReminderRun run = service.processDue(10);

            assertThat(run).isEqualTo(new ReminderRun(1, 1, 0));
            // The claim names who ticked the box, so an SMS failure alert can reach them (#884).
            assertThat(handed).containsExactly(new ClaimedReminder(7L, APPOINTMENT, PATIENT, start, "999998"));
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
            assertThat(reminder.getLastEmailLogId()).isEqualTo(900);
            assertThat(reminder.getSentFor()).isEqualTo(at(start));
            assertThat(reminder.getAttempts()).isEqualTo(1);
            assertThat(reminder.getClaimToken()).as("the claim is released").isNull();
        }

        @Test
        void shouldNotSendAgain_forTheStartAlreadyReminded() {
            LocalDateTime start = NOW.plusHours(20);
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusHours(1)));
            reminder.finish(AppointmentReminderStatus.SENT, 899, at(NOW.minusHours(1)));
            stored(reminder, appointment, appointment);

            assertThat(service.processDue(10)).isEqualTo(ReminderRun.NONE);
            assertThat(handed).isEmpty();
            verify(reminders, never()).claim(any(), anyString(), any(), any());
        }

        @Test
        void shouldRemindAgain_whenTheAppointmentMovedAfterItsReminder() {
            LocalDateTime oldStart = NOW.plusHours(4);
            LocalDateTime newStart = NOW.plusHours(22);
            AppointmentReminder reminder = requested();
            reminder.startSending(at(oldStart), PATIENT, at(NOW.minusHours(2)));
            reminder.finish(AppointmentReminderStatus.SENT, 899, at(NOW.minusHours(2)));
            Appointment moved = appointment(newStart, PATIENT, "t");
            stored(reminder, moved, moved);

            service.processDue(10);

            assertThat(handed).extracting(ClaimedReminder::start).containsExactly(newStart);
            assertThat(reminder.getSentFor()).isEqualTo(at(newStart));
            assertThat(reminder.getAttempts()).as("attempts count per start").isEqualTo(1);
        }

        /**
         * #5887 (review): Edit can give a booking to another patient without changing its number or start. Its
         * reminder went to the earlier patient; the new one is reminded too.
         */
        @Test
        void shouldRemindTheNewPatient_whenTheBookingWasGivenToAnotherPatientAfterItsReminder() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT + 1, at(NOW.minusHours(1)));
            reminder.finish(AppointmentReminderStatus.SENT, 899, at(NOW.minusHours(1)));
            Appointment reassigned = appointment(start, PATIENT, "t");
            stored(reminder, reassigned, reassigned);

            service.processDue(10);

            assertThat(handed).containsExactly(new ClaimedReminder(7L, APPOINTMENT, PATIENT, start, "999998"));
            assertThat(reminder.getSentForDemographicNo()).isEqualTo(PATIENT);
            assertThat(reminder.getAttempts()).as("attempts count per patient").isEqualTo(1);
        }

        @ParameterizedTest(name = "status {0}")
        @ValueSource(strings = {"C", "CS", "CV", "N", "NS"})
        void shouldNotRemind_whenTheAppointmentIsCancelledOrANoShow(String status) {
            Appointment appointment = appointment(NOW.plusHours(20), PATIENT, status);
            stored(requested(), appointment, appointment);

            service.processDue(10);

            assertThat(handed).isEmpty();
        }

        @Test
        void shouldNotRemind_whenTheAppointmentHasNoPatient() {
            Appointment appointment = appointment(NOW.plusHours(20), 0, "t");
            stored(requested(), appointment, appointment);

            service.processDue(10);

            assertThat(handed).isEmpty();
        }

        @ParameterizedTest(name = "{0} hours ahead")
        @ValueSource(ints = {25, 2, 1, -1})
        void shouldNotRemind_outsideTheWindow(int hoursAhead) {
            Appointment appointment = appointment(NOW.plusHours(hoursAhead), PATIENT, "t");
            stored(requested(), appointment, appointment);

            service.processDue(10);

            assertThat(handed).isEmpty();
        }

        @Test
        void shouldReleaseTheClaimWithoutSending_whenTheAppointmentWasCancelledMeanwhile() {
            AppointmentReminder reminder = requested();
            stored(reminder, appointment(NOW.plusHours(20), PATIENT, "t"), appointment(NOW.plusHours(20), PATIENT, "C"));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getClaimToken()).isNull();
            assertThat(reminder.getSentFor()).as("nothing was attempted").isNull();
        }

        @Test
        void shouldRecordUnconfirmedAndCarryOn_whenTheChannelThrows() {
            channelAnswer = claimed -> {
                throw new IllegalStateException("FAKE transport failure");
            };
            Appointment appointment = appointment(NOW.plusHours(20), PATIENT, "t");
            AppointmentReminder reminder = requested();
            stored(reminder, appointment, appointment);

            ReminderRun run = service.processDue(10);

            assertThat(run).isEqualTo(new ReminderRun(1, 0, 1));
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.UNCONFIRMED);
        }

        @Test
        void shouldSendNothing_forABatchOfZero() {
            assertThat(service.processDue(0)).isEqualTo(ReminderRun.NONE);
            verify(reminders, never()).findDue(any(), any(), any(), anyInt(), any(), anyInt());
        }

        @Test
        void shouldAskOnlyForStartsInsideTheWindow_notYetRemindedOrDueTheirRetry() {
            service.processDue(10);

            // Rows another run holds a claim on that is not yet stale are left out before the batch is counted.
            verify(reminders).findDue(ReminderChannel.EMAIL, NOW.plusHours(2), NOW.plusHours(24),
                    AppointmentReminderService.MAX_ATTEMPTS, at(NOW.minus(AppointmentReminderService.STALE_CLAIM)),
                    AppointmentReminderService.MAX_CANDIDATES);
        }
    }

    /**
     * M1 of the review: a run that fails or stops partway strands at most the reminder it was sending, and never
     * sends a start twice. The table is a small in-memory stand-in that claims and finds as the database does.
     */
    @Nested
    @DisplayName("A failure or a stop partway through a run")
    class PartwayThrough {

        private final Map<Long, AppointmentReminder> rows = new LinkedHashMap<>();
        private final Map<Integer, Appointment> booked = new HashMap<>();
        private final Map<Object, Integer> reads = new HashMap<>();
        private Long failReadsOf;
        private int failFromRead;
        private Integer failAppointmentReadsOf;
        private int failAppointmentRead;

        @BeforeEach
        void table() {
            when(reminders.findDue(eq(ReminderChannel.EMAIL), any(), any(), anyInt(), any(), anyInt())).thenAnswer(call -> {
                // As the query does: a row another run holds a claim on that is not yet stale is left out.
                Date staleBefore = call.getArgument(4);
                return rows.values().stream()
                        .filter(reminder -> reminder.getClaimToken() == null || reminder.getClaimedAt().before(staleBefore))
                        .map(reminder -> new ReminderCandidate(reminder, booked.get(reminder.getAppointmentNo())))
                        .toList();
            });
            when(reminders.claim(any(), anyString(), any(), any())).thenAnswer(call -> {
                Collection<Long> ids = call.getArgument(0);
                Date staleBefore = call.getArgument(3);
                List<AppointmentReminder> claimed = new ArrayList<>();
                for (Long id : ids) {
                    AppointmentReminder reminder = rows.get(id);
                    if (reminder != null && reminder.isRequested()
                            && (reminder.getClaimToken() == null || reminder.getClaimedAt().before(staleBefore))) {
                        reminder.claim(call.getArgument(1), call.getArgument(2));
                        claimed.add(reminder);
                    }
                }
                return claimed;
            });
            when(reminders.find(any(Long.class))).thenAnswer(call -> {
                Long id = call.getArgument(0);
                int read = reads.merge(id, 1, Integer::sum);
                if (id.equals(failReadsOf) && read >= failFromRead) {
                    throw new IllegalStateException("FAKE database failure");
                }
                return rows.get(id);
            });
            when(appointments.find(any(Integer.class))).thenAnswer(call -> {
                Integer number = call.getArgument(0);
                int read = reads.merge("appointment " + number, 1, Integer::sum);
                if (number.equals(failAppointmentReadsOf) && read == failAppointmentRead) {
                    throw new IllegalStateException("FAKE database failure");
                }
                return booked.get(number);
            });
            when(reminders.findAbandonedSending(eq(ReminderChannel.EMAIL), any())).thenAnswer(call -> {
                Date staleBefore = call.getArgument(1);
                return rows.values().stream()
                        .filter(reminder -> reminder.getLastStatus() == AppointmentReminderStatus.SENDING
                                && (reminder.getClaimToken() == null || reminder.getClaimedAt().before(staleBefore)))
                        .toList();
            });
        }

        private AppointmentReminder row(long id, LocalDateTime start) {
            int appointmentNo = (int) id + 100;
            AppointmentReminder reminder = AppointmentReminder.requested(appointmentNo, ReminderChannel.EMAIL, "999998",
                    at(NOW.minusDays(3)));
            ReflectionTestUtils.setField(reminder, "id", id);
            Appointment appointment = appointment(start, PATIENT, "t");
            appointment.setId(appointmentNo);
            rows.put(id, reminder);
            booked.put(appointmentNo, appointment);
            return reminder;
        }

        /** The same service, its clock at {@code now}: a later run. */
        private AppointmentReminderService runAt(LocalDateTime now) {
            return serviceWith(TransactionOperations.withoutTransaction(), now);
        }

        @Test
        void shouldSendTheRestAndRecordTheStrandedOneAsUnconfirmedLater_whenRecordingAnOutcomeFails() {
            AppointmentReminder first = row(7L, NOW.plusHours(20));
            AppointmentReminder second = row(8L, NOW.plusHours(21));
            // The first read is the step (the same-visit check and the start); the second and third are the outcome
            // and its one retry.
            failReadsOf = 7L;
            failFromRead = 2;

            ReminderRun run = service.processDue(10);

            assertThat(run).isEqualTo(new ReminderRun(2, 2, 0));
            assertThat(handed).extracting(ClaimedReminder::reminderId).containsExactly(7L, 8L);
            assertThat(second.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
            assertThat(second.getClaimToken()).isNull();
            assertThat(first.getLastStatus()).as("only the reminder being sent is stranded")
                    .isEqualTo(AppointmentReminderStatus.SENDING);

            failReadsOf = null;
            runAt(NOW.plus(AppointmentReminderService.STALE_CLAIM).plusMinutes(1)).processDue(10);

            assertThat(first.getLastStatus()).as("it may have gone: unconfirmed")
                    .isEqualTo(AppointmentReminderStatus.UNCONFIRMED);
            assertThat(first.getClaimToken()).isNull();
            assertThat(handed).as("never sent twice").extracting(ClaimedReminder::reminderId).containsExactly(7L, 8L);
        }

        @Test
        void shouldSendTheRest_andLeaveTheOneThatCouldNotStartToALaterRun() {
            AppointmentReminder first = row(7L, NOW.plusHours(20));
            AppointmentReminder second = row(8L, NOW.plusHours(21));
            // Read by the claim, then by the step: that second read fails.
            failAppointmentReadsOf = 107;
            failAppointmentRead = 2;

            ReminderRun run = service.processDue(10);

            assertThat(run).isEqualTo(new ReminderRun(2, 1, 0));
            assertThat(handed).extracting(ClaimedReminder::reminderId).containsExactly(8L);
            assertThat(second.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
            assertThat(first.getLastStatus()).as("not marked, so not stranded").isNull();
            assertThat(first.getSentFor()).isNull();

            runAt(NOW.plus(AppointmentReminderService.STALE_CLAIM).plusMinutes(1)).processDue(10);

            assertThat(handed).extracting(ClaimedReminder::reminderId).containsExactly(8L, 7L);
            assertThat(first.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
            assertThat(first.getAttempts()).isEqualTo(1);
        }

        @Test
        void shouldStopBetweenRemindersAndReleaseWhatItDidNotStart_whenInterrupted() {
            AppointmentReminder first = row(7L, NOW.plusHours(20));
            AppointmentReminder second = row(8L, NOW.plusHours(21));
            AppointmentReminder third = row(9L, NOW.plusHours(22));
            channelAnswer = claimed -> {
                // The scheduler stopping while the first reminder is sent.
                Thread.currentThread().interrupt();
                return new ReminderOutcome(AppointmentReminderStatus.SENT, 900);
            };
            try {
                ReminderRun run = service.processDue(10);

                assertThat(run).isEqualTo(new ReminderRun(3, 1, 0));
            } finally {
                assertThat(Thread.interrupted()).as("the interrupt is kept for the scheduler").isTrue();
            }
            assertThat(handed).extracting(ClaimedReminder::reminderId).containsExactly(7L);
            assertThat(first.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
            for (AppointmentReminder released : List.of(second, third)) {
                assertThat(released.getClaimToken()).as("released for the next run").isNull();
                assertThat(released.getLastStatus()).as("never marked as being sent").isNull();
            }
        }

        @Test
        void shouldRecordAnAbandonedSendAsUnconfirmed_andLeaveALiveOneToItsRun() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder abandoned = row(7L, start);
            abandoned.claim("FAKE-stopped-run", at(NOW.minus(AppointmentReminderService.STALE_CLAIM).minusMinutes(1)));
            abandoned.startSending(at(start), PATIENT, at(NOW.minusMinutes(16)));
            AppointmentReminder live = row(8L, NOW.plusHours(21));
            live.claim("FAKE-running", at(NOW.minusMinutes(1)));
            live.startSending(at(NOW.plusHours(21)), PATIENT, at(NOW.minusMinutes(1)));

            ReminderRun run = service.processDue(10);

            assertThat(run).isEqualTo(ReminderRun.NONE);
            assertThat(handed).as("neither is sent again").isEmpty();
            assertThat(abandoned.getLastStatus()).isEqualTo(AppointmentReminderStatus.UNCONFIRMED);
            assertThat(abandoned.getClaimToken()).isNull();
            assertThat(live.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENDING);
            assertThat(live.getClaimToken()).isEqualTo("FAKE-running");
        }

        @Test
        void shouldLeaveASlowBatchsLaterSend_toItsRun() {
            // Claimed with a batch 20 minutes ago, but its own send started a minute ago: not abandoned.
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder slow = row(7L, start);
            slow.claim("FAKE-slow-batch", at(NOW.minusMinutes(20)));
            slow.startSending(at(start), PATIENT, at(NOW.minusMinutes(1)));

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(slow.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENDING);
            assertThat(slow.getClaimToken()).isEqualTo("FAKE-slow-batch");
            assertThat(slow.getClaimedAt()).as("renewed when its send started").isEqualTo(at(NOW.minusMinutes(1)));
        }

        @Test
        void shouldNotSend_whenTheBoxWasUntickedAfterTheClaim() {
            AppointmentReminder reminder = row(7L, NOW.plusHours(20));
            channelAnswer = claimed -> new ReminderOutcome(AppointmentReminderStatus.SENT, 900);
            when(appointments.find(any(Integer.class))).thenAnswer(call -> {
                // Staff untick the box between the claim and the send.
                reminder.withdraw("999998", at(NOW));
                return booked.get(call.<Integer>getArgument(0));
            });

            service.processDue(10);

            assertThat(handed).isEmpty();
            assertThat(reminder.getClaimToken()).isNull();
            assertThat(reminder.getLastStatus()).isNull();
        }

        /**
         * #5887 (review): a reminder another run holds does not count in this run's batch. With a batch of one, a
         * held first reminder must not keep the run from the free second one until the other claim lapses.
         */
        @Test
        void shouldFillTheBatch_withRemindersNoOtherRunHolds() {
            AppointmentReminder held = row(7L, NOW.plusHours(20));
            held.claim("FAKE-other-run", at(NOW.minusMinutes(1)));
            AppointmentReminder free = row(8L, NOW.plusHours(21));

            ReminderRun run = service.processDue(1);

            assertThat(run).isEqualTo(new ReminderRun(1, 1, 0));
            assertThat(handed).extracting(ClaimedReminder::reminderId).containsExactly(8L);
            assertThat(free.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
            assertThat(held.getClaimToken()).as("left to the run that holds it").isEqualTo("FAKE-other-run");
            assertThat(held.getLastStatus()).isNull();
        }
    }

    /** One retry (#5887), for a definite transport failure only. */
    @Nested
    @DisplayName("One retry after a definite failure")
    class Retry {

        private AppointmentReminder attempted(LocalDateTime start, AppointmentReminderStatus status, LocalDateTime when) {
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(when));
            reminder.finish(status, null, at(when));
            return reminder;
        }

        @Test
        void shouldRetryOnce_halfAnHourAfterADefiniteFailure() {
            LocalDateTime start = NOW.plusHours(20);
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = attempted(start, AppointmentReminderStatus.FAILED, NOW.minus(AppointmentReminderService.RETRY_AFTER));
            stored(reminder, appointment, appointment);

            service.processDue(10);

            assertThat(handed).hasSize(1);
            assertThat(reminder.getAttempts()).isEqualTo(2);
            assertThat(reminder.getLastStatus()).isEqualTo(AppointmentReminderStatus.SENT);
        }

        @Test
        void shouldNotRetry_beforeHalfAnHourHasPassed() {
            LocalDateTime start = NOW.plusHours(20);
            Appointment appointment = appointment(start, PATIENT, "t");
            stored(attempted(start, AppointmentReminderStatus.FAILED, NOW.minusMinutes(29)), appointment, appointment);

            service.processDue(10);

            assertThat(handed).isEmpty();
        }

        @Test
        void shouldNotRetryASecondTime_afterTwoFailures() {
            LocalDateTime start = NOW.plusHours(20);
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = attempted(start, AppointmentReminderStatus.FAILED, NOW.minusHours(2));
            reminder.startSending(at(start), PATIENT, at(NOW.minusHours(1)));
            reminder.finish(AppointmentReminderStatus.FAILED, null, at(NOW.minusHours(1)));
            stored(reminder, appointment, appointment);

            service.processDue(10);

            assertThat(handed).isEmpty();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"UNCONFIRMED", "BLOCKED_CONSENT", "NO_ADDRESS", "INVALID_ADDRESS", "NO_SENDER",
                "NO_FOOTER", "NOT_PERMITTED", "SENDING", "SENT"})
        void shouldNeverRetry_aRefusalOrAnUnconfirmedSend(String status) {
            LocalDateTime start = NOW.plusHours(20);
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusHours(3)));
            if (!"SENDING".equals(status)) {
                reminder.finish(AppointmentReminderStatus.valueOf(status), null, at(NOW.minusHours(3)));
            }
            stored(reminder, appointment, appointment);

            service.processDue(10);

            assertThat(handed).isEmpty();
        }
    }

    @Nested
    @DisplayName("Recording the Add/Edit choice")
    class Choice {

        private final LoggedInInfo user = mock(LoggedInInfo.class);

        @BeforeEach
        void setUpUser() {
            when(user.getLoggedInProviderNo()).thenReturn("999998");
        }

        @Test
        void shouldStoreANewRequest_whenTheBoxIsTicked() {
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.empty());

            assertThat(service.recordRequest(user, APPOINTMENT, PATIENT, ReminderChannel.EMAIL, true)).isTrue();

            verify(reminders).persist(any(AppointmentReminder.class));
        }

        @Test
        void shouldStoreNothing_whenANewBookingLeavesTheBoxUnticked() {
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.empty());

            assertThat(service.recordRequest(user, APPOINTMENT, PATIENT, ReminderChannel.EMAIL, false)).isFalse();

            verify(reminders, never()).persist(any());
            verify(reminders, never()).merge(any());
        }

        @Test
        void shouldWithdrawAndKeepTheRow_whenTheBoxIsUntickedOnEdit() {
            AppointmentReminder reminder = requested();
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.of(reminder));

            assertThat(service.recordRequest(user, APPOINTMENT, PATIENT, ReminderChannel.EMAIL, false)).isTrue();

            assertThat(reminder.isRequested()).isFalse();
            assertThat(reminder.getUpdatedBy()).isEqualTo("999998");
            verify(reminders).merge(reminder);
            verify(reminders, never()).persist(any());
        }

        @Test
        void shouldChangeNothing_whenTheChoiceIsUnchanged() {
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.of(requested()));

            assertThat(service.recordRequest(user, APPOINTMENT, PATIENT, ReminderChannel.EMAIL, true)).isFalse();

            verify(reminders, never()).merge(any());
        }

        /**
         * #5887 (review): the staff audit is written in the choice's own transaction, by the call that lets a failure
         * through, never queued: a choice that rolls back leaves no audit row, and none is stored without one.
         */
        @Test
        void shouldWriteTheAuditInTheChoicesTransaction_andFailTheChoiceWithIt() {
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.empty());

            service.recordRequest(user, APPOINTMENT, PATIENT, ReminderChannel.EMAIL, true);

            logActionMock.verify(() -> LogAction.addLogStrict(user, "AppointmentReminder.requested", LogConst.CON_APPT,
                    String.valueOf(APPOINTMENT), String.valueOf(PATIENT), "channel=EMAIL"));
            logActionMock.verify(() -> LogAction.addLog(any(LoggedInInfo.class), anyString(), anyString(), anyString(),
                    any(), any()), never());

            logActionMock.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), anyString(), anyString(),
                    anyString(), any(), anyString())).thenThrow(new IllegalStateException("FAKE audit failure"));
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.of(requested()));

            assertThatThrownBy(() -> service.recordRequest(user, APPOINTMENT, PATIENT, ReminderChannel.EMAIL, false))
                    .isInstanceOf(IllegalStateException.class);
        }

        /** Group Update deletes the appointment and books it again under a new number. */
        @Test
        void shouldMoveTheReminderWithItsRemindedStart_whenGroupUpdateRebooksTheAppointment() {
            AppointmentReminder reminder = requested();
            reminder.startSending(at(NOW.plusHours(20)), PATIENT, at(NOW));
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.of(reminder));
            when(reminders.findByAppointment(201, ReminderChannel.EMAIL)).thenReturn(Optional.empty());

            assertThat(service.moveReminders(user, APPOINTMENT, 201)).isEqualTo(1);

            assertThat(reminder.getAppointmentNo()).isEqualTo(201);
            assertThat(reminder.isRequested()).isTrue();
            assertThat(reminder.getSentFor()).as("the same start is not reminded twice").isEqualTo(at(NOW.plusHours(20)));
            assertThat(reminder.getUpdatedBy()).isEqualTo("999998");
            verify(reminders).merge(reminder);
            // Its audit commits with the move.
            logActionMock.verify(() -> LogAction.addLogStrict(user, "AppointmentReminder.moved", LogConst.CON_APPT,
                    "201", null, "channel=EMAIL&fromAppointment=" + APPOINTMENT));
        }

        @Test
        void shouldMoveNothing_whenTheNewNumberHasItsOwnReminderOrTheNumbersAreNotTwo() {
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.of(requested()));
            when(reminders.findByAppointment(201, ReminderChannel.EMAIL)).thenReturn(Optional.of(requested()));

            assertThat(service.moveReminders(user, APPOINTMENT, 201)).isZero();
            assertThat(service.moveReminders(user, APPOINTMENT, APPOINTMENT)).isZero();
            assertThat(service.moveReminders(user, 0, 201)).isZero();
            assertThat(service.moveReminders(user, 202, 203)).as("nothing to move").isZero();

            verify(reminders, never()).merge(any());
        }

        @Test
        void shouldReadTheStoredChoice_forTheEditPage() {
            AppointmentReminder withdrawn = requested();
            withdrawn.withdraw("999998", at(NOW));
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.of(requested()));
            when(reminders.findByAppointment(102, ReminderChannel.EMAIL)).thenReturn(Optional.of(withdrawn));
            when(reminders.findByAppointment(103, ReminderChannel.EMAIL)).thenReturn(Optional.empty());

            assertThat(service.isRequested(APPOINTMENT, ReminderChannel.EMAIL)).isTrue();
            assertThat(service.isRequested(102, ReminderChannel.EMAIL)).isFalse();
            assertThat(service.isRequested(103, ReminderChannel.EMAIL)).isFalse();
        }
    }

    /** The line under the box on Edit Appointment. */
    @Nested
    @DisplayName("Status line on Edit")
    class StatusLine {

        private final DateTimeFormatter shown = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(Locale.ENGLISH);

        private Optional<ReminderStatusLine> line(Appointment appointment, AppointmentReminder reminder) {
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.EMAIL)).thenReturn(Optional.ofNullable(reminder));
            return service.statusLine(appointment, Locale.ENGLISH);
        }

        @Test
        void shouldSayNothing_withoutARequestedReminder() {
            Appointment appointment = appointment(NOW.plusHours(20), PATIENT, "t");
            AppointmentReminder withdrawn = requested();
            withdrawn.withdraw("999998", at(NOW));

            assertThat(line(appointment, null)).isEmpty();
            assertThat(line(appointment, withdrawn)).isEmpty();
            assertThat(line(appointment(NOW.plusHours(20), PATIENT, "C"), requested())).isEmpty();
            assertThat(line(appointment(NOW.minusHours(1), PATIENT, "t"), requested())).as("already started").isEmpty();
        }

        @Test
        void shouldSayWhenItWillGo_beforeTheWindowOpens() {
            LocalDateTime start = NOW.plusDays(3);

            assertThat(line(appointment(start, PATIENT, "t"), requested()))
                    .contains(new ReminderStatusLine("appointment.reminder.status.scheduled", shown.format(start.minusHours(24))));
        }

        @Test
        void shouldSayItGoesSoonOrIsTooLate_dependingOnTheCutoff() {
            assertThat(line(appointment(NOW.plusHours(20), PATIENT, "t"), requested()))
                    .contains(new ReminderStatusLine("appointment.reminder.status.due", ""));
            assertThat(line(appointment(NOW.plusHours(1), PATIENT, "t"), requested()))
                    .contains(new ReminderStatusLine("appointment.reminder.status.tooLate", ""));
        }

        @Test
        void shouldSayWhenItWasSent_forTheCurrentStart() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusHours(1)));
            reminder.finish(AppointmentReminderStatus.SENT, 900, at(NOW.minusHours(1)));

            assertThat(line(appointment(start, PATIENT, "t"), reminder))
                    .contains(new ReminderStatusLine("appointment.reminder.status.sent", shown.format(NOW.minusHours(1))));
        }

        @Test
        void shouldIgnoreAReminderSentForAnEarlierStart_afterTheAppointmentMoved() {
            AppointmentReminder reminder = requested();
            reminder.startSending(at(NOW.plusHours(3)), PATIENT, at(NOW.minusHours(1)));
            reminder.finish(AppointmentReminderStatus.SENT, 900, at(NOW.minusHours(1)));

            assertThat(line(appointment(NOW.plusDays(3), PATIENT, "t"), reminder)).map(ReminderStatusLine::messageKey)
                    .contains("appointment.reminder.status.scheduled");
        }

        /** #5887 (review): a reminder that went to the booking's earlier patient is not shown as sent to this one. */
        @Test
        void shouldNotSayItWasSent_toAPatientItWasNotSentTo() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT + 1, at(NOW.minusHours(1)));
            reminder.finish(AppointmentReminderStatus.SENT, 900, at(NOW.minusHours(1)));

            // Given to this patient since: their reminder is still to go.
            assertThat(line(appointment(start, PATIENT, "t"), reminder))
                    .contains(new ReminderStatusLine("appointment.reminder.status.due", ""));
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"SENDING", "UNCONFIRMED", "FAILED", "BLOCKED_CONSENT", "NO_ADDRESS", "INVALID_ADDRESS",
                "NO_SENDER", "NO_FOOTER", "NOT_PERMITTED"})
        void shouldNameWhatHappened_forEveryOutcome(String status) {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(10)));
            if (!"SENDING".equals(status)) {
                reminder.finish(AppointmentReminderStatus.valueOf(status), null, at(NOW.minusMinutes(10)));
            }
            String expected = switch (status) {
                case "SENDING" -> "appointment.reminder.status.sending";
                case "UNCONFIRMED" -> "appointment.reminder.status.unconfirmed";
                case "FAILED" -> "appointment.reminder.status.failed";
                case "BLOCKED_CONSENT" -> "appointment.reminder.status.blockedConsent";
                case "NO_ADDRESS", "INVALID_ADDRESS" -> "appointment.reminder.status.noAddress";
                case "NO_SENDER", "NO_FOOTER" -> "appointment.reminder.status.notSetUp";
                default -> "appointment.reminder.status.notPermitted";
            };

            assertThat(line(appointment(start, PATIENT, "t"), reminder)).map(ReminderStatusLine::messageKey).contains(expected);
        }

        /**
         * The line is shown to anyone who may open the appointment (#5887), so it carries a time or nothing:
         * never an address, an email's id or text, or an error. Every outcome is checked, a stored email included.
         */
        @ParameterizedTest(name = "{0}")
        @org.junit.jupiter.params.provider.EnumSource(AppointmentReminderStatus.class)
        void shouldCarryOnlyATime_forEveryOutcome(AppointmentReminderStatus status) {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(10)));
            if (status != AppointmentReminderStatus.SENDING) {
                reminder.finish(status, 900, at(NOW.minusMinutes(10)));
            }

            Optional<ReminderStatusLine> shownLine = line(appointment(start, PATIENT, "t"), reminder);

            assertThat(shownLine).hasValueSatisfying(found -> {
                assertThat(found.messageKey()).startsWith("appointment.reminder.status.");
                assertThat(found.argument()).isIn("", shown.format(NOW.minusMinutes(10)));
            });
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"en", "fr", "es", "pl", "pt_BR"})
        void shouldHaveEveryStatusLine_inEveryBundle(String language) {
            ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language.replace('_', '-')));
            java.util.Set<String> timed = java.util.Set.of("sent", "unconfirmed", "failed", "scheduled");
            // Each channel words its own lines (#884), and QUEUED/EXPIRED come with the SMS channel.
            for (ReminderChannel channel : ReminderChannel.values()) {
                for (String key : new String[]{"sent", "queued", "expired", "sending", "unconfirmed", "failed", "blockedConsent",
                        "noAddress", "notSetUp", "notPermitted", "scheduled", "due", "tooLate", "duplicate"}) {
                    String fullKey = AppointmentReminderService.statusKeyPrefix(channel) + key;
                    String pattern = bundle.getString(fullKey);
                    // The page always passes the value, so every line is a MessageFormat pattern.
                    String line = new MessageFormat(pattern).format(new Object[]{"FAKE-WHEN"});
                    assertThat(line).as(fullKey).doesNotContain("{", "}");
                    if (timed.contains(key)) {
                        assertThat(line).as(fullKey).contains("FAKE-WHEN");
                    }
                }
            }
        }
    }

    /** #884: the text reminder's line, which knows the quiet hours and where a text failed. */
    @Nested
    @DisplayName("Text reminder status line")
    class SmsStatusLine {

        private static final String KEYS = "appointment.reminder.sms.status.";
        private final DateTimeFormatter shown = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
                .withLocale(Locale.ENGLISH);
        private AppointmentReminderStatus queueSays;

        /** The service as seen at {@code now}, with a text channel of {@code leadHours} and quiet hours 21:00-08:00. */
        private Optional<ReminderStatusLine> line(LocalDateTime now, int leadHours, LocalDateTime start,
                                                  AppointmentReminder reminder) {
            ReminderWindow window = new ReminderWindow(Duration.ofHours(leadHours), Duration.ofHours(2),
                    ReminderWindow.SMS_QUIET_FROM, ReminderWindow.SMS_QUIET_UNTIL, ReminderWindow.SMS_HANDOVER_MARGIN);
            AppointmentReminderChannel sms = new AppointmentReminderChannel() {
                @Override
                public ReminderChannel channel() {
                    return ReminderChannel.SMS;
                }

                @Override
                public ReminderOutcome send(ClaimedReminder claimed) {
                    throw new AssertionError("not sent from the status line");
                }

                @Override
                public int maxAttempts() {
                    return 2;
                }

                @Override
                public Optional<ReminderWindow> window() {
                    return Optional.of(window);
                }

                @Override
                public AppointmentReminderStatus currentStatus(AppointmentReminder stored) {
                    return queueSays == null ? stored.getLastStatus() : queueSays;
                }
            };
            AppointmentReminderService atNow = new AppointmentReminderService(reminders, appointments, patients,
                    () -> List.of(sms), TransactionOperations.withoutTransaction(),
                    TransactionOperations.withoutTransaction(), new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2)),
                    Clock.fixed(now.atZone(ZONE).toInstant(), ZONE));
            when(reminders.findByAppointment(APPOINTMENT, ReminderChannel.SMS)).thenReturn(Optional.of(reminder));
            return atNow.statusLine(appointment(start, PATIENT, "t"), ReminderChannel.SMS, Locale.ENGLISH);
        }

        private AppointmentReminder textRequested() {
            return AppointmentReminder.requested(APPOINTMENT, ReminderChannel.SMS, "999998", at(NOW.minusDays(3)));
        }

        @Test
        void shouldSayTheTextIsBeingHandedOver_whileTheAttemptIsInProgress() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = textRequested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(1)));

            assertThat(line(NOW, 24, start, reminder))
                    .contains(new ReminderStatusLine(KEYS + "sending", ""));
        }

        @Test
        @DisplayName("should say 08:00 for a text due in the last minutes before the quiet hours")
        void shouldSayItGoesAtEight_whenDueJustBeforeTheQuietHours() {
            ReminderWindow sms = ReminderWindow.forSmsHoursBefore("24");
            LocalDateTime justBefore = NOW.withHour(20).withMinute(55);
            LocalDateTime tomorrow = NOW.plusDays(1).withHour(14);

            assertThat(sms.nextSendTime(tomorrow, justBefore)).contains(NOW.plusDays(1).withHour(8));
            assertThat(line(justBefore, 24, tomorrow, textRequested()))
                    .contains(new ReminderStatusLine(KEYS + "scheduled", shown.format(NOW.plusDays(1).withHour(8))));
        }

        @Test
        @DisplayName("should say 08:00, not too close, for a box ticked at night for tomorrow afternoon")
        void shouldSayItGoesAtEight_whenTickedAtNight() {
            LocalDateTime night = NOW.withHour(22);
            LocalDateTime tomorrow = NOW.plusDays(1).withHour(14);

            assertThat(line(night, 24, tomorrow, textRequested()))
                    .contains(new ReminderStatusLine(KEYS + "scheduled", shown.format(NOW.plusDays(1).withHour(8))));
        }

        @Test
        @DisplayName("should say the quiet hours stop it when all the time left falls in them, never that it will go")
        void shouldSayTheQuietHoursStopIt_whenAllTheTimeLeftFallsInThem() {
            LocalDateTime night = NOW.withHour(22);
            LocalDateTime earlyTomorrow = NOW.plusDays(1).withHour(9);

            assertThat(line(night, 3, earlyTomorrow, textRequested()))
                    .contains(new ReminderStatusLine(KEYS + "quietHours", ""));
        }

        @Test
        @DisplayName("should say due inside the window by day, and too late after the cutoff")
        void shouldSayDueByDay_andTooLateAfterTheCutoff() {
            assertThat(line(NOW, 24, NOW.plusHours(20), textRequested()))
                    .contains(new ReminderStatusLine(KEYS + "due", ""));
            assertThat(line(NOW, 24, NOW.plusHours(1), textRequested()))
                    .contains(new ReminderStatusLine(KEYS + "tooLate", ""));
        }

        @Test
        @DisplayName("should say a text that never reached the queue sent nothing, and whether it is tried again")
        void shouldSayNothingWasSent_whenTheTextNeverReachedTheQueue() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = textRequested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(10)));
            reminder.finish(AppointmentReminderStatus.FAILED, null, null, at(NOW.minusMinutes(10)));

            assertThat(line(NOW, 24, start, reminder))
                    .contains(new ReminderStatusLine(KEYS + "notQueuedRetry", shown.format(NOW.minusMinutes(10))));

            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(5)));
            reminder.finish(AppointmentReminderStatus.FAILED, null, null, at(NOW.minusMinutes(5)));
            assertThat(line(NOW, 24, start, reminder))
                    .contains(new ReminderStatusLine(KEYS + "notQueued", shown.format(NOW.minusMinutes(5))));
        }

        @Test
        @DisplayName("should send staff to the SMS Queue only for a text the queue took and failed")
        void shouldPointToTheSmsQueue_forATextTheQueueFailed() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = textRequested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(10)));
            reminder.finish(AppointmentReminderStatus.QUEUED, null, 55L, at(NOW.minusMinutes(10)));
            queueSays = AppointmentReminderStatus.FAILED;

            assertThat(line(NOW, 24, start, reminder))
                    .contains(new ReminderStatusLine(KEYS + "failed", shown.format(NOW.minusMinutes(10))));
        }

        @Test
        @DisplayName("should say the clinic's details made the text too long")
        void shouldSayTheTextDidNotFit_whenItWasTooLong() {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = textRequested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(10)));
            reminder.finish(AppointmentReminderStatus.TOO_LONG, null, null, at(NOW.minusMinutes(10)));

            assertThat(line(NOW, 24, start, reminder)).contains(new ReminderStatusLine(KEYS + "doesNotFit", ""));
        }

        /**
         * The text line is shown to anyone who may open the appointment, so it carries a time or nothing: never the
         * number, the text, its SMS row or an error. Every outcome is checked, with a text handed over.
         */
        @ParameterizedTest(name = "{0}")
        @org.junit.jupiter.params.provider.EnumSource(AppointmentReminderStatus.class)
        void shouldCarryOnlyATime_forEveryTextOutcome(AppointmentReminderStatus status) {
            LocalDateTime start = NOW.plusHours(20);
            AppointmentReminder reminder = textRequested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusMinutes(10)));
            if (status != AppointmentReminderStatus.SENDING) {
                reminder.finish(status, null, 55L, at(NOW.minusMinutes(10)));
            }

            assertThat(line(NOW, 24, start, reminder)).hasValueSatisfying(found -> {
                assertThat(found.argument()).isIn("", shown.format(NOW.minusMinutes(10)));
                // The sentence as staff read it, in every language: no SMS row id or anything but the time.
                for (String language : new String[]{"en", "fr", "es", "pl", "pt_BR"}) {
                    ResourceBundle bundle = ResourceBundle.getBundle("oscarResources",
                            Locale.forLanguageTag(language.replace('_', '-')));
                    String shownLine = new MessageFormat(bundle.getString(found.messageKey()))
                            .format(new Object[]{found.argument()});
                    assertThat(shownLine).as(language + " " + found.messageKey()).doesNotContain("55")
                            .doesNotContain("{").doesNotContain("''");
                }
            });
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"en", "fr", "es", "pl", "pt_BR"})
        void shouldHaveTheTextOnlyLines_inEveryBundle(String language) {
            ResourceBundle bundle = ResourceBundle.getBundle("oscarResources", Locale.forLanguageTag(language.replace('_', '-')));
            for (String key : new String[]{"quietHours", "doesNotFit", "notQueued", "notQueuedRetry"}) {
                String pattern = bundle.getString(KEYS + key);
                assertThat(new MessageFormat(pattern).format(new Object[]{"FAKE-WHEN"})).as(key)
                        .doesNotContain("{", "}").doesNotContain("''");
            }
        }
    }

    /** #884: each channel has its own switch, window and number of attempts. */
    @Nested
    @DisplayName("Each channel's switch, window and attempts")
    class Channels {

        private AppointmentReminderService serviceWith(boolean enabled, int attempts, ReminderWindow channelWindow) {
            AppointmentReminderChannel channel = new AppointmentReminderChannel() {
                @Override
                public ReminderChannel channel() {
                    return ReminderChannel.EMAIL;
                }

                @Override
                public ReminderOutcome send(ClaimedReminder reminder) {
                    handed.add(reminder);
                    return new ReminderOutcome(AppointmentReminderStatus.SENT, 900);
                }

                @Override
                public boolean enabled() {
                    return enabled;
                }

                @Override
                public int maxAttempts() {
                    return attempts;
                }

                @Override
                public Optional<ReminderWindow> window() {
                    return Optional.ofNullable(channelWindow);
                }
            };
            return new AppointmentReminderService(reminders, appointments, patients, () -> List.of(channel),
                    TransactionOperations.withoutTransaction(), TransactionOperations.withoutTransaction(),
                    new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2)),
                    Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE));
        }

        @Test
        void shouldSendNothing_forAChannelThatIsSwitchedOff() {
            Appointment appointment = appointment(NOW.plusHours(20), PATIENT, "t");
            stored(requested(), appointment, appointment);

            serviceWith(false, 2, null).processDue(10);

            assertThat(handed).isEmpty();
            verify(reminders, never()).findDue(any(), any(), any(), anyInt(), any(), anyInt());
        }

        @Test
        void shouldNeverRetry_aChannelThatAllowsOneAttempt() {
            LocalDateTime start = NOW.plusHours(20);
            Appointment appointment = appointment(start, PATIENT, "t");
            AppointmentReminder reminder = requested();
            reminder.startSending(at(start), PATIENT, at(NOW.minusHours(2)));
            reminder.finish(AppointmentReminderStatus.FAILED, null, at(NOW.minusHours(2)));
            stored(reminder, appointment, appointment);

            serviceWith(true, 1, null).processDue(10);

            assertThat(handed).isEmpty();
            verify(reminders).findDue(eq(ReminderChannel.EMAIL), any(), any(), eq(1), any(), anyInt());
        }

        @Test
        void shouldHoldAReminder_duringTheChannelsQuietHours() {
            Appointment appointment = appointment(NOW.plusHours(20), PATIENT, "t");
            stored(requested(), appointment, appointment);
            ReminderWindow quietNow = new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2),
                    NOW.toLocalTime().minusHours(1), NOW.toLocalTime().plusHours(1));

            serviceWith(true, 2, quietNow).processDue(10);

            assertThat(handed).as("held until the quiet hours end").isEmpty();
        }

        @Test
        void shouldSend_onceTheChannelsQuietHoursAreOver() {
            Appointment appointment = appointment(NOW.plusHours(20), PATIENT, "t");
            stored(requested(), appointment, appointment);
            ReminderWindow quietEarlier = new ReminderWindow(Duration.ofHours(24), Duration.ofHours(2),
                    NOW.toLocalTime().minusHours(3), NOW.toLocalTime().minusHours(1));

            serviceWith(true, 2, quietEarlier).processDue(10);

            assertThat(handed).hasSize(1);
        }
    }

    @Test
    void shouldTreatOnlyCancelledAndNoShowStatuses_asNotToRemind() {
        assertThat(AppointmentReminderService.isCancelledOrNoShow("t")).isFalse();
        assertThat(AppointmentReminderService.isCancelledOrNoShow("H")).isFalse();
        assertThat(AppointmentReminderService.isCancelledOrNoShow(null)).isFalse();
        assertThat(AppointmentReminderService.isCancelledOrNoShow("C")).isTrue();
        assertThat(AppointmentReminderService.isCancelledOrNoShow("N")).isTrue();
    }
}
