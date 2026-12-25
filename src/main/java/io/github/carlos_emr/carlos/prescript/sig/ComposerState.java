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

import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Doubtful;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Maximum;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared step-draft timeline and whole-direction flags mutated by the focused composition helpers
 * ({@link DoseMerger}, {@link ScheduleMerger}, and {@link CourseStepFinalizer}).
 *
 * @since 2026-12-25
 */
final class ComposerState {

    final List<StepDraft> steps = new ArrayList<>();
    final List<Doubtful> doubts = new ArrayList<>();
    final List<Maximum> maxima = new ArrayList<>();
    final List<String> routes = new ArrayList<>();
    final List<Site> excludedSites = new ArrayList<>();

    StepDraft step = new StepDraft();
    /** The dose that schedules and places belong to now. It joins its step when its amount is read. */
    StepDraft.TimedDose current = new StepDraft.TimedDose();
    /** The step names a schedule after its length: {@code x 7 days, at bedtime}. */
    boolean scheduledAgain;
    /** The step was opened by a header such as {@code Days 2-5:}, so its length is known from the start. */
    boolean underHeader;
    /** Whether a dose count in this direction was dated: {@code at 0, 2 and 6 weeks}. */
    boolean dated;
    /** The place of the dose that follows: the second eye in {@code R eye 1 gtt BID, L eye 1 gtt HS}. */
    Site placeAhead;
    /** Link that introduced {@link #placeAhead}, preserved if {@link CourseStepFinalizer#finish()} merges it. */
    Link placeAheadLink = Link.NONE;
    /** The last step got its schedule after its length, so it may be that of all steps. */
    boolean scheduledAtTheEnd;
    /** The length in {@code x 21 days q28d}: one course, unless more is written. */
    Course repeatedCourse;

    SigPhrase.Method method = SigPhrase.Method.NONE;
    boolean onBody;
    boolean asNeeded;
    /** A condition decides whether the dose is taken. */
    boolean onCondition;
    /** A dose without a schedule is taken each time something happens. */
    boolean onOccasion;
    boolean wakingHours;
    int cycles;
    int daysOff;
    boolean again;
    ExactAmount againAfter;
    SigPhrase.StepDown stepDown;
    /** The step that the reduction starts from. */
    StepDraft reduced;
    SigPhrase.Dispensed dispensed;
    /** How long the pharmacy's supply lasts: {@code dispense 30 days}. */
    Course supply;

    ComposerState() {
        steps.add(step);
    }

    void doubt(SigDoubt why) {
        doubts.add(new Doubtful(why, ""));
    }

    void openStep() {
        scheduledAgain = false;
        step = new StepDraft();
        steps.add(step);
    }

    void addTo(StepDraft target, Dose dose, Link connection) {
        current = new StepDraft.TimedDose();
        current.dose = dose;
        current.link = connection;
        current.site = placeAhead;
        current.odSite = placeAhead != null && placeAhead.fromOd();
        placeAhead = null;
        placeAheadLink = Link.NONE;
        target.doses.add(current);
    }

    void keepScheduleWithoutDose() {
        if (current.dose == null && current.schedule != null && step.doses.isEmpty()) {
            step.doses.add(current);
        }
    }

    /** {@code 1 tab BID x 7 days then daily}: the next step has the same dose. */
    void repeatDose(Schedule schedule, Link opening) {
        StepDraft.TimedDose same = current;
        keepScheduleWithoutDose();                                                 // "apply BID x 2 weeks then daily"
        openStep();
        step.opening = opening == Link.NONE ? Link.COMMA : opening;
        step.hasSameDose = true;
        addTo(step, same.dose, Link.NONE);
        current.site = same.site;
        current.schedule = schedule;
    }

    void openHeader(SigPhrase.DayHeader header) {
        if (!step.doses.isEmpty() || step.course != null) {
            openStep();
        }
        step.course = header.course();
        current = new StepDraft.TimedDose();
        underHeader = true;
    }

    void addDispensed(SigPhrase.Dispensed count) {
        if (dispensed != null && dispensed.countsSameAs(count.unit())
                && !dispensed.amount().sameValue(count.amount())) {
            doubt(SigDoubt.DISPENSED_DIFFERS);
        }
        dispensed = count;
    }

    void addDoseCount(int count) {
        if (count == 1 && current.dose != null && current.schedule == null && step.course == null) {
            current.schedule = Schedule.once();                                    // "4 tabs x 1, repeat on day 8"
        }
        if (step.doseCount > 0 && step.doseCount != count) {
            doubt(SigDoubt.LENGTHS_DIFFER);
        }
        step.doseCount = count;
    }

    void addCycles(int count) {
        if (cycles > 0 && cycles != count) {
            doubt(SigDoubt.LENGTHS_DIFFER);
        }
        cycles = count;
    }

    void addAgain(SigPhrase.Again repeat) {
        if (again) {
            doubt(SigDoubt.MAY_REPEAT);
        }
        again = true;
        if (againAfter == null) {
            againAfter = repeat.after();
        }
    }

    /**
     * {@code 1 tab in the morning then 2 tabs at bedtime x 7 days}: without a length of its own, a dose at one time of
     * day and a dose at a later one are both taken every day.
     */
    boolean isLaterThatDay(Schedule stated) {
        Schedule known = current.schedule;
        boolean open = step.course == null && step.doseCount == 0 && !underHeader && current.dose != null;
        return open && known != null && known.isMoments() && stated.isMoments() && known.isEarlierInTheDay(stated);
    }

    /** The schedule of the only dose, taken for as long as the step says and then left out for the days of rest. */
    Schedule withDaysOff() {
        int on = step.course == null ? 0 : step.course.days().wholeValue();
        boolean cycle = on > 0 && daysOff > 0 && step.onlyDose() != null && step.onlyDose().schedule != null;
        return cycle ? ScheduleCombiner.with(step.onlyDose().schedule, Schedule.cycle(on, on + daysOff)) : null;
    }
}
