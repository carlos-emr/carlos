/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.sig;

import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.Set;

/**
 * Merges incoming {@link Schedule} phrases into {@link ComposerState}: combines rates with times
 * of day, recognizes course periods ({@code x 14 days q3w}), checks daily count restatements, and
 * repeats the prior dose when a new step's schedule begins.
 *
 * @since 2026-12-25
 */
final class ScheduleMerger {

    private final ComposerState state;
    private final ComposerCursor cursor;

    ScheduleMerger(ComposerState state, ComposerCursor cursor) {
        this.state = state;
        this.cursor = cursor;
    }

    /**
     * {@code once daily in the morning and once daily at night}: each time has a rate of its own, which adds nothing.
     */
    boolean isRateOfNextTime(Schedule stated) {
        Schedule known = state.current().schedule;
        Link link = cursor.link();
        boolean named = known != null && (known.isMoments() || known.isOnceADayAtANamedTime());
        boolean ofNext = named && (link == Link.AND || link == Link.COMMA) && stated.sameRate(Schedule.rate(1, 1))
                && stated.moments().isEmpty() && cursor.next() instanceof Schedule time
                && time.isMoments() && time.times() == 1 && !ScheduleCombiner.namesTimesOf(known, time);
        if (ofNext) {
            state.current().schedule = known.atItsTime();
        }
        return ofNext;
    }

    void add(Schedule stated) {
        if (stated.doubt() != null) {
            state.doubt(stated.doubt());
        }
        if (areDaysOfAllDoses(stated)) {
            state.step().doses.forEach(dose -> dose.schedule = ScheduleCombiner.with(dose.schedule, stated));
            return;
        }
        Schedule known = state.current().schedule;
        Link link = cursor.link();
        state.noteScheduledAgain(known != null && state.step().course != null && !state.isUnderHeader()
                && !saysTimesOf(known, stated));
        if (handleExistingScheduleShortcuts(known, stated, link)) {
            return;
        }
        checkOpeningScheduleDoubts(known, link);
        Schedule schedule = stated.basis() == Schedule.Basis.OTHER_DAYS ? remainingDays(stated) : stated;
        if (addsBedtimeToMeals(schedule) || addsTimeOfDay(known, schedule)) {
            return;
        }
        if (known == null) {
            assignFirstSchedule(schedule, link);
        } else {
            combine(known, schedule);
        }
    }

    private boolean handleExistingScheduleShortcuts(Schedule known, Schedule stated, Link link) {
        if (isScheduleOfNextStep(stated)) {
            if (!known.isMoments() && stated.moments().size() > 1 && link != Link.THEN) {
                state.doubt(SigDoubt.TIMES_DIFFER);                                // "TID x 7 days, at 8 am and 8 pm"
            } else {
                state.repeatDose(stated, link);
            }
            return true;
        }
        if (known != null && handleKnownScheduleConflictOrRedundancy(known, stated, link)) {
            return true;
        }
        return isDailyCount(stated) || isPeriodOfCourse(stated);
    }

    private boolean handleKnownScheduleConflictOrRedundancy(Schedule known, Schedule stated, Link link) {
        if (link == Link.OR && known.isOnceADayAtANamedTime() && stated.isOnceADayAtANamedTime()) {
            state.current().schedule = Schedule.rate(1, 1);                        // "in the morning or at bedtime"
            return true;
        }
        if (isTimeWithoutDose(known, stated)) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);
            return true;
        }
        Schedule often = known.often();
        boolean timed = often != null && (often.isMoments() || often.isOnceADayAtANamedTime());
        if (timed && stated.isMoments() && isDecidedByTimes(often, stated)) {
            return true;
        }
        boolean several = known.isMoments() && known.times() > 1;                  // "am, noon or hs"
        if (link == Link.OR && (several || ScheduleCombiner.with(known, stated) == null)) {
            state.doubt(SigDoubt.ALTERNATIVE_SCHEDULE);
            return true;
        }
        return false;
    }

    private void checkOpeningScheduleDoubts(Schedule known, Link link) {
        if (known != null) {
            return;
        }
        SigPhrase before = cursor.before();
        if (link == Link.OR && before instanceof Dose) {
            state.doubt(SigDoubt.ALTERNATIVE_DOSE);                                // "1 or BID": something is missing
        }
        boolean besides = before instanceof SigPhrase.AsNeeded || before instanceof SigPhrase.OnOccasion
                || before instanceof Dose && !cursor.isAfterVerb();
        // "1 tab prn and at bedtime", "before exercise and at bedtime", "1 tab prn or BID"
        if (link == Link.AND && besides || link == Link.OR && before instanceof SigPhrase.AsNeeded) {
            state.doubt(SigDoubt.MAY_REPEAT);
        }
    }

    private void assignFirstSchedule(Schedule schedule, Link link) {
        if (state.isDated()) {
            state.doubt(SigDoubt.LAST_STEP_OPEN);                                  // "at 0, 2 and 6 weeks, then every 8 weeks"
        } else if (state.step().doseCount > 0 && state.current().dose != null && link == Link.THEN) {
            state.repeatDose(schedule, link);                                      // "x 3 doses, then daily x 7 days"
            return;
        }
        state.current().schedule = schedule;
        state.noteScheduledAtTheEnd();
    }

    /**
     * {@code AM 1 tab, PM x 30 days}: the times stand in front of the doses, and the dose of the second time is
     * missing. {@code Every morning 1 tab and at bedtime} is one dose taken at both times.
     */
    private boolean isTimeWithoutDose(Schedule known, Schedule stated) {
        return cursor.link() == Link.COMMA && cursor.before() instanceof Dose
                && known.isMoments() && stated.isMoments()
                && !(known.times() == 1 && ScheduleCombiner.namesTimesOf(known, stated));
    }

    /**
     * {@code 1 tab BID x 7 days, at bedtime x 7 days}: after a complete step, another number of doses a day with a
     * length of its own is the next step.
     */
    private boolean isScheduleOfNextStep(Schedule stated) {
        Schedule known = state.current().schedule;
        Link link = cursor.link();
        boolean ended = state.step().course != null && state.step().onlyDose() != null && known != null
                && !state.isUnderHeader();
        if (!ended || link == Link.OR || link == Link.BRACKET || stated.isOnce()
                || cursor.beforeNextDose(Course.class) == null) {
            return false;
        }
        if (stated.days() != 1 || known.days() != 1) {
            // "nightly x 4 weeks, every other night x 4 weeks"; "x 7 days, every 2 weeks x 8 weeks" may be a cycle
            return link != Link.NONE && !known.sameRate(stated)
                    && !ExactAmount.of(stated.days()).isAbove(state.step().course.days());
        }
        // "in the morning and in the evening": the second of the listed times
        boolean listed = stated.isMoments() && cursor.before() instanceof Schedule last && last.isMoments();
        return !listed && !(stated.isMoments() ? listsTimesOf(known, stated) : known.sameRate(stated));
    }

    /** {@code 1 tab at breakfast, 1 at lunch, Mon-Fri only}: the days are those of every dose before the comma. */
    private boolean areDaysOfAllDoses(Schedule stated) {
        return cursor.link() == Link.COMMA && !stated.weekdays().isEmpty() && state.step().doses.size() > 1
                && state.step().doses.stream().allMatch(dose -> dose.schedule != null && dose.schedule.isMoments());
    }

    /** {@code TID x 7 days, at 8 am, 2 pm and 8 pm}, {@code QPM x 7 days, at night}: nothing new is said. */
    private boolean saysTimesOf(Schedule known, Schedule stated) {
        return stated.isMoments() && (known.isMoments() ? ScheduleCombiner.namesTimesOf(known, stated)
                : known.isDailyRate() && known.times() > 1 && listsTimesOf(known, stated));
    }

    /**
     * {@code TID x 28 days before breakfast, lunch and dinner}: the times listed from here on are the times of the
     * schedule before the length.
     */
    private boolean listsTimesOf(Schedule known, Schedule stated) {
        Set<DayMoment> listed = stated.moments();
        for (SigPhrase phrase : cursor.following()) {
            if (phrase instanceof Schedule more && more.isMoments()) {
                listed = ScheduleCombiner.union(listed, more.moments());
            } else if (!(phrase instanceof SigPhrase.Joint)) {
                break;
            }
            if (listed == null) {
                return false;
            }
        }
        Set<DayMoment> all = ScheduleCombiner.union(known.moments(), listed);
        boolean complete = known.moments().size() == known.times();
        if (complete && known.times() == 1 && listed.size() == 1) {
            // "nightly x 7 days, with supper x 7 days"
            return ScheduleCombiner.namesTimesOf(known, stated);
        }
        return all != null && all.size() == known.times() && (!complete || listed.size() == known.times());
    }

    /**
     * {@code x 14 days q3w}, {@code on days 1 to 5, monthly}: a length and then the longer period that it is repeated
     * in are one cycle. After a comma it may also be the next step.
     */
    private boolean isPeriodOfCourse(Schedule stated) {
        Link link = cursor.link();
        boolean longer = state.step().course != null && !state.isUnderHeader() && link != Link.THEN && link != Link.OR
                && state.current().dose != null && stated.isEveryFewDays()
                && ExactAmount.of(stated.days()).isAbove(state.step().course.days());
        if (!longer) {
            return false;
        }
        int on = state.step().course.days().wholeValue();
        Schedule days = link == Link.NONE && on > 0 ? Schedule.daysOf(on, stated.days()) : null;
        Schedule both = days == null || state.current().schedule == null ? days
                : ScheduleCombiner.with(state.current().schedule, days);
        if (both == null) {
            state.doubt(SigDoubt.DAYS_OF_A_PERIOD);
            return true;
        }
        state.current().schedule = both;
        state.recordRepeatedCourse(state.step().course.eachDay() ? null : state.step().course);
        state.step().course = null;
        return true;
    }

    /** Two schedules for one dose: they say the same, complete each other, open a new step, or differ. */
    private void combine(Schedule known, Schedule stated) {
        Schedule both = ScheduleCombiner.with(known, stated);
        Link link = cursor.link();
        if (link == Link.THEN && (state.current().dose != null || state.step().course != null)
                && !state.isLaterThatDay(stated)) {
            combineAfterThen(known, stated, link);
            return;
        }
        if (both != null) {
            applyCombinedSchedule(known, stated, both, link);
            return;
        }
        combineUnmergedSchedules(known, stated, link);
    }

    private void combineAfterThen(Schedule known, Schedule stated, Link link) {
        // "daily x 5 days then daily prn x 5 days" goes on, "BID x 7 days then BID x 7 days" may be a slip
        boolean goesOn = cursor.beforeNextDose(Course.class) != null
                && cursor.beforeNextDose(SigPhrase.AsNeeded.class) != null;
        if (state.step().course != null && known.sameRate(stated) && !goesOn) {
            state.doubt(SigDoubt.STEP_INCOMPLETE);                                 // "2 tabs daily x 7 days then daily"
        }
        state.repeatDose(stated, link);
    }

    private void applyCombinedSchedule(Schedule known, Schedule stated, Schedule both, Link link) {
        state.current().schedule = both;
        if (link == Link.AND && known.isOnce()) {
            state.doubt(SigDoubt.MAY_REPEAT);                                      // "now and stat"
        }
        if (link == Link.AND && !known.weekdays().isEmpty() && known.weekdays().equals(stated.weekdays())
                && known.days() == 2 * ScheduleCodes.WEEK) {
            state.doubt(SigDoubt.SAME_DAY_TWICE);
        }
        if (both.doubt() != null && known.doubt() == null && stated.doubt() == null) {
            state.doubt(both.doubt());
        }
        if (link == Link.AND && !cursor.isAfterVerb() && known.isDailyRate() && known.sameRate(stated)) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);                                   // "daily and daily at bedtime"
        }
    }

    private void combineUnmergedSchedules(Schedule known, Schedule stated, Link link) {
        boolean ended = state.step().isComplete() && state.current().dose != null;
        if ((link == Link.NONE || link == Link.COMMA) && !ended && known.isOnSomeDays(stated)) {
            state.current().schedule = stated;
            return;
        }
        boolean times = known.isMoments() && stated.isMoments() && (link == Link.AND
                || link == Link.COMMA && stated.times() > 1);
        boolean alternateDays = known.days() == 2 * ScheduleCodes.WEEK && stated.days() == known.days()
                && (link == Link.AND || link == Link.COMMA);
        Schedule sum = !ended && (times || alternateDays) ? ScheduleCombiner.and(known, stated) : null;
        if (sum != null) {
            state.current().schedule = sum;                                        // "in the morning and 2 pm"
            return;
        }
        if (link == Link.STOP && ended) {
            state.doubt(SigDoubt.SCHEDULE_WITHOUT_DOSE);
        } else if (ended && !state.isUnderHeader()
                && (state.step().course != null || state.step().doseCount > 0 || link == Link.AND)) {
            state.repeatDose(stated, link);
        } else if (known.isMoments() || stated.isMoments()) {
            // "daily, in the morning and evening" may be one dose a day or two; "BID TID" is a contradiction
            state.doubt(SigDoubt.TIMES_UNCLEAR);
        } else if (known.fromOd() || stated.fromOd() || state.current().odSite
                || cursor.before() instanceof Schedule && known.isDailyRate() && stated.isDailyRate()) {
            // OD has already been read as a site or a rate. Only the two frequencies still disagree.
            state.doubt(SigDoubt.CONFLICTING_FREQUENCIES);
        } else {
            state.doubt(SigDoubt.SCHEDULES_DIFFER);
        }
    }

    /**
     * Times of day after times of day: {@code nightly with supper} and {@code QPM; taken at night} name one time. In a
     * new sentence, {@code 1 tab in the morning. Take at bedtime}, another time may add a dose or correct the first.
     */
    private boolean isDecidedByTimes(Schedule known, Schedule stated) {
        Link link = cursor.link();
        Schedule both = link == Link.AND ? ScheduleCombiner.with(known, stated) : null;
        if (both != null && both.times() == known.times()) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);                                   // "at bedtime and at bedtime"
            return true;
        }
        if (ScheduleCombiner.namesTimesOf(known, stated)) {
            return link != Link.AND && link != Link.OR && link != Link.THEN;
        }
        // "at 8 am. 2 pm. 8 pm" can only be a list
        boolean onClock = stated.moments().stream().allMatch(DayMoment.Clock.class::isInstance);
        boolean saidAgain = link == Link.BRACKET || link == Link.STOP && (cursor.isAfterVerb() || !onClock)
                || link == Link.NONE && cursor.isAfterVerb() && cursor.before() instanceof Dose
                        && known.times() == 1 && stated.times() == 1
                || link == Link.COMMA && state.step().course != null && known.times() == 1 && stated.times() == 1
                        && !(cursor.next() instanceof Schedule);
        Schedule all = saidAgain ? ScheduleCombiner.with(known, stated) : null;
        boolean adds = all != null && all.moments().size() > known.moments().size();
        if (adds) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);                                   // "in the morning; at bedtime"
        }
        return adds;
    }

    /** {@code 1 in the morning and 2 at bedtime, BID}: a daily count after timed doses is checked against them. */
    private boolean isDailyCount(Schedule stated) {
        boolean timed = state.step().doses.size() >= 2
                && state.step().doses.stream().allMatch(dose -> dose.schedule != null && dose.schedule.isMoments());
        if (!timed || !stated.isDailyRate() || stated.times() < 2 || cursor.link() == Link.THEN) {
            return false;
        }
        if (state.step().doses.stream().mapToInt(dose -> dose.schedule.times()).sum() != stated.times()) {
            boolean fromOd = stated.fromOd()
                    || state.step().doses.stream().anyMatch(dose -> dose.odSite || dose.schedule.fromOd());
            state.doubt(fromOd ? SigDoubt.CONFLICTING_FREQUENCIES : SigDoubt.SCHEDULES_DIFFER);
        }
        return true;
    }

    /**
     * {@code with meals and at bedtime} is four times a day, whether or not {@code TID} or
     * {@code QID} stands before it.
     */
    private boolean addsBedtimeToMeals(Schedule stated) {
        boolean bedtime = stated.isMoments() && stated.moments().equals(Set.of(DayMoment.Part.BEDTIME));
        Link link = cursor.link();
        boolean joined = link == Link.AND || link == Link.COMMA || link == Link.NONE;
        if (!bedtime || !joined || !(cursor.before() instanceof SigPhrase.WithMeals)) {
            return false;
        }
        Schedule known = state.current().schedule;
        if (known == null || known.isDailyRate() && known.moments().isEmpty() && known.times() == 3) {
            state.current().schedule = Schedule.rate(4, 1);
            return true;
        }
        return known.isDailyRate() && known.moments().isEmpty() && known.times() == 4;
    }

    /**
     * {@code TID and at bedtime}, {@code BID & HS}, {@code BID and at noon}: a dose on top of the others. After
     * {@code daily}, {@code QID} and {@code weekly} it may be one of those that are counted already.
     */
    private boolean addsTimeOfDay(Schedule known, Schedule stated) {
        if (cursor.link() != Link.AND || cursor.isAfterVerb() || known == null) {
            return false;
        }
        Schedule often = known.isMoments() ? stated : known;
        Schedule time = known.isMoments() ? known : stated;
        if (!time.isMoments() || time.times() != 1 || !often.moments().isEmpty()) {
            return false;
        }
        // "TID and at bedtime Mon and Fri": the days may be those of the last dose alone.
        boolean onSomeDays = cursor.next() instanceof Schedule days && days.isDayPattern();
        SigPhrase before = cursor.before();
        if (isAdditionalDailyMoment(often, time.moments().iterator().next())
                && !onSomeDays && !(before instanceof SigPhrase.WithMeals) && !(before instanceof Course)) {
            state.current().schedule = Schedule.rate(often.times() + 1, 1);
        } else {
            state.doubt(SigDoubt.TIMES_UNCLEAR);
        }
        return true;
    }

    private static boolean isAdditionalDailyMoment(Schedule often, DayMoment moment) {
        boolean late = moment == DayMoment.Part.BEDTIME
                || moment instanceof DayMoment.Clock clock && DayMoment.Part.BEDTIME.admits(clock);
        return often.isDailyRate()
                && (often.times() == 3 && late || often.times() == 2 && (late || moment == DayMoment.Part.NOON));
    }

    /** {@code 1 tab on Mon and Fri, 2 tabs on all other days}. */
    private Schedule remainingDays(Schedule stated) {
        Set<DayOfWeek> taken = EnumSet.noneOf(DayOfWeek.class);
        for (StepDraft.TimedDose other : state.step().doses) {
            if (other != state.current() && other.schedule != null) {
                if (!other.schedule.weekdays().isEmpty() && other.schedule.days() != ScheduleCodes.WEEK) {
                    state.doubt(SigDoubt.OTHER_DAYS);
                }
                taken.addAll(other.schedule.weekdays());
            }
        }
        Schedule rest = ScheduleCombiner.remainingDays(stated, taken);
        if (rest.doubt() != null) {
            state.doubt(rest.doubt());
        }
        return rest;
    }
}
