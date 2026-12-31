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

import java.util.ArrayList;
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
                && state.current().dose != null && state.current().schedule != null) {
            if (link == Link.OR) {
                state.doubt(SigDoubt.SITES_DIFFER);
            }
            state.holdPlaceAhead(stated, link);                                    // "R eye 1 gtt BID, L eye 1 gtt HS"
            return;
        }
        state.current().odSite |= stated.fromOd();
        Site known = state.current().site;
        boolean same = known != null && known.isSamePlaces(stated);
        // After separate doses, "then left eye daily" selects that side even if it was named last.
        if ((!same || link == Link.THEN && state.step().doses.size() > 1) && isPlaceOfNextStep(known)) {
            state.openStepForSite(link, stated);
            return;
        }
        if (same) {
            return;                                                                // "1 drop OU in each eye"
        }
        if (link == Link.OR && known != null) {
            state.doubt(SigDoubt.SITES_DIFFER);
            state.current().site = known.or(stated);
            return;
        }
        // "1 drop OD QAM and OS QHS" gives each eye its own time.
        if (known != null && known.isDropOrSpraySite() && known.isOtherSideOf(stated)
                && hasDifferentSchedule(state.current().schedule)) {
            state.doubt(SigDoubt.SITES_DIFFER);
            state.doubt(SigDoubt.TIMES_UNCLEAR);
            state.current().site = known.or(stated);
            return;
        }
        if (known != null && link == Link.NONE && !known.equals(stated) && known.organ() == stated.organ()) {
            state.doubt(SigDoubt.SITES_DIFFER);
        }
        state.current().site = known == null ? stated : known.and(stated);
    }

    /** Check every time on the second side, including the extra bedtime dose in "OD QAM, OS QAM and QHS". */
    private boolean hasDifferentSchedule(Schedule first) {
        if (first == null) {
            return false;
        }
        for (SigPhrase phrase : cursor.following()) {
            if (phrase instanceof Dose || phrase instanceof SigPhrase.DayHeader
                    || phrase instanceof SigPhrase.Joint joint && joint.link() == Link.THEN) {
                break;
            }
            if (phrase instanceof Schedule later && !first.equals(later)) {
                return true;
            }
        }
        return false;
    }

    /**
     * {@code 1 drop OS BID x 7 days, OD TID x 7 days}: after a complete step, a place with a schedule and a length of
     * its own opens the next one, which has the same dose.
     */
    private boolean isPlaceOfNextStep(Site known) {
        Link link = cursor.link();
        boolean ended = state.step().course != null && state.current().dose != null
                && state.current().schedule != null && !state.isUnderHeader();
        if (!ended || link == Link.BRACKET || link == Link.OR || cursor.beforeNextDose(Course.class) == null) {
            return false;
        }
        return cursor.beforeNextDose(Schedule.class) instanceof Schedule schedule
                ? known != null || ScheduleCombiner.with(state.current().schedule, schedule) == null : link == Link.THEN;
    }

    void addCourse(Course stated) {
        if (isInPeriodOfSchedule(stated)) {
            return;
        }
        Link link = cursor.link();
        if (state.step().course != null && link == Link.THEN && state.step().isComplete()) {
            state.doubt(SigDoubt.STEP_INCOMPLETE);                                 // "x 7 days then continue for 7 days"
        }
        if (state.step().course == null) {
            state.step().course = stated;
        } else if (link == Link.AND && state.step().course.eachDay() && stated.eachDay()) {
            state.step().course = Course.of(state.step().course.days().plus(stated.days()), 1).everyDay();
        } else if (link == Link.OR && cursor.before() instanceof Course
                || state.step().course.days().sameValue(stated.days()) && state.isScheduledAgain()) {
            // "for 7 days or 14 days", "1 tab daily x 7 days, at bedtime x 7 days"
            state.doubt(SigDoubt.LENGTH_OPEN);
        } else if (!state.step().course.days().sameValue(stated.days()) && !isLengthOfCycles(stated)) {
            state.doubt(SigDoubt.LENGTHS_DIFFER);
        }
    }

    /**
     * {@code every 3 weeks on days 1 to 5}, {@code monthly on day 1}: numbered days after the period they are part of.
     */
    private boolean isInPeriodOfSchedule(Course stated) {
        Schedule known = state.current().schedule;
        boolean beforeThen = cursor.next() instanceof SigPhrase.Joint joint && joint.link() == Link.THEN;
        boolean ofStep = state.isUnderHeader() || state.step().course != null || beforeThen;
        if (ofStep || !stated.eachDay() || known == null || !known.isEveryFewDays()
                || !ExactAmount.of(known.days()).isAbove(stated.days())) {
            return false;
        }
        int on = stated.days().wholeValue();
        if (on > 1 && known.days() == 7) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);                                   // "2 tabs weekly on days 1 and 2"
        }
        state.current().schedule = on == 1 ? known : Schedule.daysOf(on, known.days());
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
        state.current().schedule = both;
        state.step().course = stated;
        state.clearDaysOff();
        return true;
    }

    SigReading finish() {
        state.flushPlaceAhead();
        state.keepScheduleWithoutDose();                                           // "BID x 7 days"
        state.promoteSingleStepCounted();
        resolveCycles();
        List<StepDraft> steps = new ArrayList<>(state.steps());
        ImpliedPartResolver implied = new ImpliedPartResolver(steps, state::doubt);
        implied.resolveSharedSchedules();
        implied.resolveScheduleOfFirstStep();
        if (state.isScheduledAtTheEnd()) {
            implied.resolveScheduleOfAllSteps();
        }
        if (state.stepDown() != null) {
            implied.resolveStepDown(state.stepDown(), state.reducedStep());
        }
        StepDraft last = null;
        for (StepDraft each : steps) {
            implied.resolveSchedules(each, last);
            RepeatedDoseResolver.resolve(each, last, state::doubt);
            last = each;
        }
        implied.resolveSites(state.excludedSites());
        implied.checkTotals();
        checkSupply(steps);
        if (hasSchedule(steps, Schedule::namesTooFewTimes) || hasSchedule(steps, Schedule::namesTimesTooClose)) {
            state.doubt(SigDoubt.TIMES_UNCLEAR);
        }
        if (state.isWakingHours() && hasSchedule(steps, Schedule::isHourly)) {
            state.doubt(SigDoubt.HOURLY_WHILE_AWAKE);
        }
        if (state.isAsNeededOrConditional() && hasSchedule(steps, Schedule::isEveryFewMinutes)) {
            // "every 5 minutes x 3 prn chest pain"
            state.doubt(SigDoubt.MAY_REPEAT);
        }
        List<SigReading.Step> read = IntStream.range(0, steps.size())
                .mapToObj(i -> readStep(steps, i)).toList();
        if (read.stream().anyMatch(SigReading.Step::alongside) && state.hasOverallPeriodMaximum()) {
            state.doubt(SigDoubt.MAXIMUM_NOT_COMPARABLE);                          // it limits the sum of both
        }
        return state.toReading(read);
    }

    /**
     * {@code days 1 to 14 of a 21-day cycle x 2 cycles}, {@code x 21 days, 7 days off x 3 cycles}: the number of cycles
     * says how long.
     */
    private void resolveCycles() {
        resolveRepeatedCourse();
        StepDraft.TimedDose only = state.stepCount() == 1 && state.cycles() > 0 ? state.step().onlyDose() : null;
        Schedule schedule = only == null ? null : state.step().course == null ? only.schedule : state.withDaysOff();
        if (schedule != null && (state.step().course != null || schedule.basis() == Schedule.Basis.CYCLE
                || schedule.basis() == Schedule.Basis.DAYS && schedule.weekdays().isEmpty())) {
            only.schedule = schedule;
            state.consumeCyclesIntoCourse(schedule);
        }
    }

    private void resolveRepeatedCourse() {
        Course repeated = state.repeatedCourse();
        StepDraft.TimedDose only = repeated != null && state.stepCount() == 1
                ? state.step().onlyDose() : null;
        if (only == null || only.schedule == null) {
            return;
        }
        // "x 21 days q28d" is prescribed for one cycle; "x 7 days every other week" goes on
        if (state.step().course == null && state.cycles() == 0 && only.schedule.days() >= SHORTEST_CYCLE) {
            state.step().course = repeated;
        }
        boolean several = repeated.days().isAbove(ExactAmount.ONE);
        if (several && only.schedule.often() == null && (state.step().course != null || state.cycles() > 0)) {
            state.doubt(SigDoubt.DAYS_OF_A_PERIOD);                                // "2 tabs x 14 days q3w": or BID?
        }
    }

    /**
     * Compares the lengths of the steps with each other and with the supply. {@code 1 tab BID x 7 days, 2 tabs daily x
     * 7 days} may be a second week or the first one said again, and of {@code x 90 days, dispense 30 days} it is not
     * clear which is the quantity.
     */
    private SigReading.Step readStep(List<StepDraft> steps, int i) {
        StepDraft current = steps.get(i);
        SigReading.Relation relation = i == 0 ? SigReading.Relation.FIRST : current.relationTo(steps.get(i - 1));
        if (relation == SigReading.Relation.POSSIBLE_RESTATEMENT) {
            state.doubt(SigDoubt.LENGTH_OPEN);
        } else if (relation == SigReading.Relation.UNRESOLVED) {
            if (current.boundary == null) {
                state.doubt(SigDoubt.BOUNDARY_UNKNOWN);
            } else {
                state.addDoubt(new SigPhrase.Doubtful(SigDoubt.BOUNDARY_WORDS, current.boundary.words()));
            }
        }
        return current.toReading(relation);
    }

    private void checkSupply(List<StepDraft> steps) {
        Course supply = state.supply();
        if (supply != null && steps.stream().allMatch(each -> each.course != null)) {
            ExactAmount days = steps.stream().map(each -> each.course.days())
                    .reduce(ExactAmount.ZERO, ExactAmount::plus);
            if (!days.sameValue(supply.days())) {
                state.doubt(SigDoubt.LENGTH_OPEN);
            }
        }
    }

    private boolean hasSchedule(List<StepDraft> steps, Predicate<Schedule> what) {
        return steps.stream().flatMap(each -> each.doses.stream())
                .anyMatch(dose -> dose.schedule != null && what.test(dose.schedule));
    }
}
