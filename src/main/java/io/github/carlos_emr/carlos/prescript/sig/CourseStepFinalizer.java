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
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Maximum;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * Handles site/course attachment and finalizes the composed {@link StepDraft} list into an
 * immutable {@link SigReading}: resolves cycles and repeated courses, runs
 * {@link ImpliedPartResolver} and {@link RepeatedDoseResolver}, checks cross-step consistency, and
 * emits whole-direction schedule/limit doubts.
 *
 * @since 2026-12-25
 */
final class CourseStepFinalizer {

    /** Treatment that comes back after three weeks or more is prescribed one cycle at a time. */
    private static final int SHORTEST_CYCLE = 21;

    private final ComposerState state;
    private final ComposerCursor cursor;

    CourseStepFinalizer(ComposerState state, ComposerCursor cursor) {
        this.state = state;
        this.cursor = cursor;
    }

    void addSite(Site stated) {
        Link link = cursor.link();
        if (cursor.next() instanceof Dose && link != Link.NONE
                && state.current.dose != null && state.current.schedule != null) {
            if (link == Link.OR) {
                state.doubt(SigDoubt.SITES_DIFFER);
            }
            state.placeAhead = stated;                                             // "R eye 1 gtt BID, L eye 1 gtt HS"
            state.placeAheadLink = link;
            return;
        }
        state.current.odSite |= stated.fromOd();
        Site known = state.current.site;
        if (known != null && known.isSamePlaces(stated)) {
            return;                                                                // "1 drop OU in each eye"
        }
        if (isPlaceOfNextStep(known)) {
            Dose same = state.current.dose;
            state.openStep();
            state.step.opening = link == Link.NONE ? Link.COMMA : link;
            state.addTo(state.step, same, Link.NONE);
            state.current.site = stated;
            state.current.odSite = stated.fromOd();
            return;
        }
        if (link == Link.OR && known != null) {
            state.doubt(SigDoubt.SITES_DIFFER);
            state.current.site = known.or(stated);
            return;
        }
        if (known != null && link == Link.NONE && !known.equals(stated) && known.organ() == stated.organ()) {
            state.doubt(SigDoubt.SITES_DIFFER);
        }
        state.current.site = known == null ? stated : known.and(stated);
    }

    /**
     * {@code 1 drop OS BID x 7 days, OD TID x 7 days}: after a complete step, a place with a schedule and a length of
     * its own opens the next one, which has the same dose.
     */
    private boolean isPlaceOfNextStep(Site known) {
        Link link = cursor.link();
        boolean ended = state.step.course != null && state.current.dose != null
                && state.current.schedule != null && !state.underHeader;
        if (!ended || link == Link.BRACKET || link == Link.OR || cursor.beforeNextDose(Course.class) == null) {
            return false;
        }
        return cursor.beforeNextDose(Schedule.class) instanceof Schedule schedule
                ? known != null || ScheduleCombiner.with(state.current.schedule, schedule) == null : link == Link.THEN;
    }

    void addCourse(Course stated) {
        if (isInPeriodOfSchedule(stated)) {
            return;
        }
        Link link = cursor.link();
        if (state.step.course != null && link == Link.THEN && state.step.isComplete()) {
            state.doubt(SigDoubt.STEP_INCOMPLETE);                                 // "x 7 days then continue for 7 days"
        }
        if (state.step.course == null) {
            state.step.course = stated;
        } else if (link == Link.AND && state.step.course.eachDay() && stated.eachDay()) {
            state.step.course = Course.of(state.step.course.days().plus(stated.days()), 1).everyDay();
        } else if (link == Link.OR && cursor.before() instanceof Course
                || state.step.course.days().sameValue(stated.days()) && state.scheduledAgain) {
            // "for 7 days or 14 days", "1 tab daily x 7 days, at bedtime x 7 days"
            state.doubt(SigDoubt.LENGTH_OPEN);
        } else if (!state.step.course.days().sameValue(stated.days()) && !isLengthOfCycles(stated)) {
            state.doubt(SigDoubt.LENGTHS_DIFFER);
        }
    }

    /**
     * {@code every 3 weeks on days 1 to 5}, {@code monthly on day 1}: numbered days after the period they are part of.
     */
    private boolean isInPeriodOfSchedule(Course stated) {
        Schedule known = state.current.schedule;
        boolean beforeThen = cursor.next() instanceof SigPhrase.Joint joint && joint.link() == Link.THEN;
        boolean ofStep = state.underHeader || state.step.course != null || beforeThen;
        if (ofStep || !stated.eachDay() || known == null || !known.isEveryFewDays()
                || !ExactAmount.of(known.days()).isAbove(stated.days())) {
            return false;
        }
        int on = stated.days().wholeValue();
        if (on > 1 && known.days() == 7) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);                                   // "2 tabs weekly on days 1 and 2"
        }
        state.current.schedule = on == 1 ? known : Schedule.daysOf(on, known.days());
        return true;
    }

    /**
     * {@code daily for 21 days, 7 days off, x 84 days}: the first length and the rest are
     * one cycle of the whole course.
     */
    private boolean isLengthOfCycles(Course stated) {
        Schedule both = cursor.before() instanceof SigPhrase.DaysOff ? state.withDaysOff() : null;
        if (both == null || ExactAmount.of(both.days()).isAbove(stated.days())) {
            return false;
        }
        state.current.schedule = both;
        state.step.course = stated;
        state.daysOff = 0;
        return true;
    }

    SigReading finish() {
        if (state.placeAhead != null) {
            state.current.odSite |= state.placeAhead.fromOd();
            if (state.current.site == null) {
                state.current.site = state.placeAhead;
            } else if (state.placeAheadLink == Link.OR) {
                state.current.site = state.current.site.or(state.placeAhead);
            } else {
                state.current.site = state.current.site.and(state.placeAhead);
            }
            state.placeAhead = null;
            state.placeAheadLink = Link.NONE;
        }
        state.keepScheduleWithoutDose();                                           // "BID x 7 days"
        if (state.steps.size() == 1 && state.step.counted != null) {
            state.addDispensed(state.step.counted);
        }
        resolveCycles();
        ImpliedPartResolver implied = new ImpliedPartResolver(state.steps, state::doubt);
        implied.resolveSharedSchedules();
        implied.resolveScheduleOfFirstStep();
        if (state.scheduledAtTheEnd) {
            implied.resolveScheduleOfAllSteps();
        }
        if (state.stepDown != null) {
            implied.resolveStepDown(state.stepDown, state.reduced);
        }
        StepDraft last = null;
        for (StepDraft each : state.steps) {
            implied.resolveSchedules(each, last);
            RepeatedDoseResolver.resolve(each, last, state::doubt);
            last = each;
        }
        implied.resolveSites(state.excludedSites);
        implied.checkTotals();
        checkSteps();
        if (hasSchedule(Schedule::namesTooFewTimes) || hasSchedule(Schedule::namesTimesTooClose)) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);
        }
        if (state.wakingHours && hasSchedule(Schedule::isHourly)) {
            state.doubt(SigDoubt.HOURLY_WHILE_AWAKE);
        }
        if ((state.asNeeded || state.onCondition) && hasSchedule(Schedule::isEveryFewMinutes)) {
            // "every 5 minutes x 3 prn chest pain"
            state.doubt(SigDoubt.MAY_REPEAT);
        }
        List<SigReading.Step> read = IntStream.range(0, state.steps.size())
                .mapToObj(i -> state.steps.get(i).toReading(i == 0 ? null : state.steps.get(i - 1))).toList();
        if (read.stream().anyMatch(SigReading.Step::alongside)
                && state.maxima.stream().anyMatch(maximum -> maximum.days() != Maximum.ONE_DOSE)) {
            state.doubt(SigDoubt.MAXIMUM_NOT_COMPARABLE);                          // it limits the sum of both
        }
        return new SigReading(read, state.method, List.copyOf(state.routes), state.onBody, state.asNeeded,
                state.onOccasion, state.cycles, state.daysOff, state.again, state.againAfter,
                List.copyOf(state.maxima), state.dispensed, List.copyOf(state.doubts));
    }

    /**
     * {@code days 1 to 14 of a 21-day cycle x 2 cycles}, {@code x 21 days, 7 days off x 3 cycles}: the number of cycles
     * says how long.
     */
    private void resolveCycles() {
        resolveRepeatedCourse();
        StepDraft.TimedDose only = state.steps.size() == 1 && state.cycles > 0 ? state.step.onlyDose() : null;
        Schedule schedule = only == null ? null : state.step.course == null ? only.schedule : state.withDaysOff();
        if (schedule != null && (state.step.course != null || schedule.basis() == Schedule.Basis.CYCLE
                || schedule.basis() == Schedule.Basis.DAYS && schedule.weekdays().isEmpty())) {
            only.schedule = schedule;
            state.step.course = Course.of(ExactAmount.of((long) state.cycles * schedule.days()), 1);
            state.cycles = 0;
            state.daysOff = 0;
        }
    }

    private void resolveRepeatedCourse() {
        StepDraft.TimedDose only = state.repeatedCourse != null && state.steps.size() == 1
                ? state.step.onlyDose() : null;
        if (only == null || only.schedule == null) {
            return;
        }
        // "x 21 days q28d" is prescribed for one cycle; "x 7 days every other week" goes on
        if (state.step.course == null && state.cycles == 0 && only.schedule.days() >= SHORTEST_CYCLE) {
            state.step.course = state.repeatedCourse;
        }
        boolean several = state.repeatedCourse.days().isAbove(ExactAmount.ONE);
        if (several && only.schedule.often() == null && (state.step.course != null || state.cycles > 0)) {
            state.doubt(SigDoubt.DAYS_OF_A_PERIOD);                                // "2 tabs x 14 days q3w": or BID?
        }
    }

    /**
     * Compares the lengths of the steps with each other and with the supply. {@code 1 tab BID x 7 days, 2 tabs daily x
     * 7 days} may be a second week or the first one said again, and of {@code x 90 days, dispense 30 days} it is not
     * clear which is the quantity.
     */
    private void checkSteps() {
        for (int i = 1; i < state.steps.size(); i++) {
            StepDraft current = state.steps.get(i);
            boolean unlinked = current.opening != Link.THEN && current.opening != Link.AND
                    && current.opening != Link.OR;
            if (unlinked && current.maySayAgain(state.steps.get(i - 1))) {
                state.doubt(SigDoubt.LENGTH_OPEN);
                break;
            }
        }
        if (state.supply != null && state.steps.stream().allMatch(each -> each.course != null)) {
            ExactAmount days = state.steps.stream().map(each -> each.course.days())
                    .reduce(ExactAmount.ZERO, ExactAmount::plus);
            if (!days.sameValue(state.supply.days())) {
                state.doubt(SigDoubt.LENGTH_OPEN);
            }
        }
    }

    private boolean hasSchedule(Predicate<Schedule> what) {
        return state.steps.stream().flatMap(each -> each.doses.stream())
                .anyMatch(dose -> dose.schedule != null && what.test(dose.schedule));
    }
}
