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

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Encapsulated step-draft timeline and whole-direction state coordinated across
 * {@link SigStepComposer}, {@link DoseMerger}, {@link ScheduleMerger}, and
 * {@link CourseStepFinalizer}.
 *
 * @since 2026-12-25
 */
final class ComposerState {

    private final List<StepDraft> steps = new ArrayList<>();
    private final List<Doubtful> doubts = new ArrayList<>();
    private final List<Maximum> maxima = new ArrayList<>();
    private final List<String> routes = new ArrayList<>();
    private final Set<SigPhrase.ExcludedFrequency> excludedFrequencies = new HashSet<>();
    private final List<Site> excludedSites = new ArrayList<>();

    private StepDraft step = new StepDraft();
    /** The dose that schedules and places belong to now. It joins its step when its amount is read. */
    private StepDraft.TimedDose current = new StepDraft.TimedDose();
    /** The step names a schedule after its length: {@code x 7 days, at bedtime}. */
    private boolean scheduledAgain;
    /** The step was opened by a header such as {@code Days 2-5:}, so its length is known from the start. */
    private boolean underHeader;
    /** Whether a dose count in this direction was dated: {@code at 0, 2 and 6 weeks}. */
    private boolean dated;
    /** The place of the dose that follows: the second eye in {@code R eye 1 gtt BID, L eye 1 gtt HS}. */
    private Site placeAhead;
    /** Link that introduced {@link #placeAhead}, preserved if {@link CourseStepFinalizer#finish()} merges it. */
    private Link placeAheadLink = Link.NONE;
    /** The last step got its schedule after its length, so it may be that of all steps. */
    private boolean scheduledAtTheEnd;
    /** The length in {@code x 21 days q28d}: one course, unless more is written. */
    private Course repeatedCourse;

    private SigPhrase.Method method = SigPhrase.Method.NONE;
    private boolean onBody;
    private boolean asNeeded;
    /** A condition decides whether the dose is taken. */
    private boolean onCondition;
    private final List<SigPhrase.OnCondition> conditions = new ArrayList<>();
    /** A dose without a schedule is taken each time something happens. */
    private boolean onOccasion;
    private boolean wakingHours;
    private int cycles;
    private int daysOff;
    private boolean again;
    private ExactAmount againAfter;
    private SigPhrase.StepDown stepDown;
    /** The step that the reduction starts from. */
    private StepDraft reduced;
    private SigPhrase.Dispensed dispensed;
    /** How long the pharmacy's supply lasts: {@code dispense 30 days}. */
    private Course supply;

    ComposerState() {
        steps.add(step);
    }

    // ---- accessors

    List<StepDraft> steps() {
        return Collections.unmodifiableList(steps);
    }

    int stepCount() {
        return steps.size();
    }

    StepDraft step() {
        return step;
    }

    StepDraft.TimedDose current() {
        return current;
    }

    boolean isScheduledAgain() {
        return scheduledAgain;
    }

    boolean isUnderHeader() {
        return underHeader;
    }

    boolean isDated() {
        return dated;
    }

    boolean isScheduledAtTheEnd() {
        return scheduledAtTheEnd;
    }

    Course repeatedCourse() {
        return repeatedCourse;
    }

    int cycles() {
        return cycles;
    }

    SigPhrase.StepDown stepDown() {
        return stepDown;
    }

    StepDraft reducedStep() {
        return reduced;
    }

    List<Site> excludedSites() {
        return Collections.unmodifiableList(excludedSites);
    }

    Course supply() {
        return supply;
    }

    boolean isWakingHours() {
        return wakingHours;
    }

    boolean isAsNeededOrConditional() {
        return asNeeded || onCondition;
    }

    /** Only a shared period cap needs a separate review of parallel steps. */
    boolean hasPeriodMaximum() {
        return maxima.stream().anyMatch(maximum -> maximum.days() != Maximum.ONE_DOSE && maximum.perSite() == null);
    }

    // ---- mutations

    void doubt(SigDoubt why) {
        doubts.add(new Doubtful(why, ""));
    }

    void addDoubt(Doubtful doubtful) {
        doubts.add(doubtful);
    }

    void openStep() {
        scheduledAgain = false;
        step = new StepDraft();
        steps.add(step);
    }

    void openStep(Link opening) {
        openStep();
        step.opening = opening;
    }

    void addDose(Dose dose, Link connection) {
        current = new StepDraft.TimedDose();
        current.dose = dose;
        current.link = connection;
        current.site = placeAhead;
        current.odSite = placeAhead != null && placeAhead.fromOd();
        placeAhead = null;
        placeAheadLink = Link.NONE;
        step.doses.add(current);
    }

    void openStepWithDose(Link opening, Dose dose) {
        openStep(opening);
        addDose(dose, Link.NONE);
    }

    void openStepForSite(Link opening, Site site) {
        // A shared amount gives no dose for a single eye after a change of site.
        if (current.wholeDose && current.site != null && !current.site.isSamePlaces(site)) {
            doubt(SigDoubt.SITES_DIFFER);
        }
        repeatDoseAt(opening, site);
        current.odSite = site.fromOd();
    }

    private void repeatDoseAt(Link opening, Site site) {
        StepDraft.TimedDose same = current;
        openStep(opening == Link.NONE ? Link.COMMA : opening);
        step.hasSameDose = true;
        addDose(same.dose, Link.NONE);
        current.site = site;
        current.wholeDose = same.wholeDose;
    }

    void attachFirstDose(Dose dose) {
        current.dose = dose;
        step.doses.add(current);
    }

    void holdPlaceAhead(Site site, Link link) {
        placeAhead = site;
        placeAheadLink = link;
    }

    void flushPlaceAhead() {
        if (placeAhead == null) {
            return;
        }
        current.odSite |= placeAhead.fromOd();
        if (current.site == null) {
            current.site = placeAhead;
        } else if (placeAheadLink == Link.OR) {
            current.site = current.site.or(placeAhead);
        } else {
            current.site = current.site.and(placeAhead);
        }
        placeAhead = null;
        placeAheadLink = Link.NONE;
    }

    void keepScheduleWithoutDose() {
        if (current.dose == null && current.schedule != null && step.doses.isEmpty()) {
            step.doses.add(current);
        }
    }

    /** {@code 1 tab BID x 7 days then daily}: the next step has the same dose. */
    void repeatDose(Schedule schedule, Link opening) {
        keepScheduleWithoutDose();                                                 // "apply BID x 2 weeks then daily"
        // With separate right and left doses, wait for both schedules and any new site before allocating the dose.
        boolean separate = step.doses.size() > 1 && current.site != null && current.site.isDropOrSpraySite();
        repeatDoseAt(opening, separate ? null : current.site);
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

    void recordMethod(SigPhrase.Method verb, boolean ofNextDose) {
        if (method == SigPhrase.Method.NONE && !ofNextDose) {
            method = verb;
        }
    }

    void recordStartDay(DayOfWeek day, boolean afterThen) {
        if (step.startDay != null && step.startDay != day || afterThen) {
            doubt(SigDoubt.CALENDAR_UNRESOLVED);
        }
        step.startDay = day;
    }

    void markDivided(SigPhrase.Divided divided) {
        current.division = divided.division();
    }

    void markSingleDose(boolean loading) {
        current.single = true;
        current.loading = loading;
    }

    void addExcludedSite(Site site) {
        excludedSites.add(site);
    }

    void markOnBody() {
        onBody = true;
    }

    void markForSleep() {
        current.forSleep = true;
    }

    void addRoute(String code) {
        routes.add(code);
    }

    void recordDoseCount(SigPhrase.DoseCount count) {
        dated |= count.dated();
        addDoseCount(count.count());
    }

    void markAsNeeded() {
        asNeeded = true;
    }

    void markOnCondition(SigPhrase.OnCondition condition) {
        conditions.add(condition);
        switch (condition.target()) {
            case ADMINISTRATION -> {
                onCondition = true;
                onOccasion |= current.isUntimed();
                current.condition = condition.source();
            }
            case OMISSION, INITIATION -> { /* Neither changes the amount per administration. */ }
            default -> addDoubt(new Doubtful(SigDoubt.CONDITION_SCOPE, condition.source().words()));
        }
    }

    void markOnOccasion() {
        onOccasion |= current.isUntimed();
    }

    void addMaximum(Maximum maximum) {
        maxima.add(maximum);
    }

    void recordDispensed(SigPhrase.Dispensed count) {
        if (count.beside() && step.counted == null) {
            step.counted = count;
        } else {
            addDispensed(count);
        }
    }

    void promoteSingleStepCounted() {
        if (steps.size() == 1 && step.counted != null) {
            addDispensed(step.counted);
        }
    }

    void recordSupply(Course course) {
        supply = course;
    }

    void recordRepeatedCourse(Course course) {
        repeatedCourse = course;
    }

    void addDaysOff(int days) {
        daysOff += days;
    }

    void clearDaysOff() {
        daysOff = 0;
    }

    void recordMeals(SigPhrase.WithMeals meals) {
        current.meals = meals;
    }

    void recordStepDown(SigPhrase.StepDown reduction) {
        stepDown = reduction;
        reduced = step;
    }

    void markWakingHours(boolean afterDose) {
        wakingHours = true;
        current.daytime |= afterDose;
    }

    void noteScheduledAgain(boolean scheduled) {
        scheduledAgain |= scheduled;
    }

    void noteScheduledAtTheEnd() {
        scheduledAtTheEnd = step.course != null && steps.size() > 1;
    }

    void consumeCyclesIntoCourse(Schedule schedule) {
        step.course = Course.of(ExactAmount.of((long) cycles * schedule.days()), 1);
        cycles = 0;
        daysOff = 0;
    }

    private void addDispensed(SigPhrase.Dispensed count) {
        if (dispensed != null && dispensed.countsSameAs(count.unit())
                && !dispensed.amount().sameValue(count.amount())) {
            doubt(SigDoubt.DISPENSED_DIFFERS);
        }
        dispensed = count;
    }

    private void addDoseCount(int count) {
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

    void excludeFrequency(SigPhrase.ExcludedFrequency excluded) {
        excludedFrequencies.add(excluded);
    }

    /** Check the final schedule so that "daily on Mondays" is weekly, and NOT DAILY is consistent. */
    private boolean contradictsWarning(SigReading.Step step) {
        Schedule combined = step.administrationSchedule();
        return combined != null ? contradictsWarning(combined)
                : step.doses().stream().anyMatch(dose -> contradictsWarning(dose.schedule()));
    }

    private boolean contradictsWarning(Schedule schedule) {
        return schedule != null && !schedule.isOnce()
                && excludedFrequencies.stream().anyMatch(warning -> contradicts(warning, schedule));
    }

    private static boolean contradicts(SigPhrase.ExcludedFrequency warning, Schedule schedule) {
        if (!warning.moments().isEmpty()) {
            return !Collections.disjoint(warning.moments(), schedule.moments());
        }
        if (!warning.everyDay()) {
            // “BID on Mondays” is still twice on each treatment day.
            Schedule rate = warning.days() == 1 && warning.times() > 1 && schedule.parts() != null
                    ? schedule.parts().often() : schedule;
            return rate.times() == warning.times() && rate.days() == warning.days();
        }
        // Intervals of up to 24 hours cover every day. BID every other day does not.
        return schedule.isHourly() ? schedule.times() >= schedule.days()
                : schedule.days() == 1 || (long) schedule.days() * schedule.timesADay() == schedule.times();
    }

    /** A cap cannot establish an allocation, a time window or a phase break missing from the dose. */
    private boolean hasScope(Maximum maximum, List<SigReading.Step> read) {
        if (maximum.perPhase()) {
            if (cycles > 1 || again || read.stream().anyMatch(s -> s.course() == null)) {
                return false;
            }
            for (int i = 1; i < read.size(); i++) {
                if (steps.get(i).opening != Link.THEN || read.get(i).relation() != SigReading.Relation.SUCCESSIVE) {
                    return false;
                }
            }
        }
        if (maximum.perSite() == null) {
            return true;
        }
        if (maximum.days() == 0 && !maximum.perPhase() && !maximum.perCourse()) {
            return false;
        }
        for (SigReading.Step part : read) {
            for (SigReading.TimedDose dose : part.doses()) {
                Site site = dose.site();
                if (site == null || site.organ() != maximum.perSite() || site.places() == Site.UNKNOWN
                        || dose.wholeDose() && site.places() > 1
                        || site.places() == 1 && !site.side().isCertain()
                        && (read.size() > 1 || part.doses().size() > 1)) {
                    return false;
                }
            }
        }
        return true;
    }

    SigReading toReading(List<SigReading.Step> read) {
        List<Maximum> applicable = new ArrayList<>(maxima.size());
        for (Maximum maximum : maxima) {
            if (maximum.scope() != null && !hasScope(maximum, read)) {
                addDoubt(new Doubtful(SigDoubt.UNCONFIRMED_AMOUNT, maximum.scope().source().words()));
            } else {
                applicable.add(maximum);
            }
        }
        if (!excludedFrequencies.isEmpty() && read.stream().anyMatch(this::contradictsWarning)) {
            doubt(SigDoubt.CONFLICTING_FREQUENCIES);
        }
        return new SigReading(read, method, List.copyOf(routes), onBody, asNeeded,
                onOccasion, cycles, daysOff, again, againAfter,
                List.copyOf(applicable), dispensed, List.copyOf(doubts), List.copyOf(conditions));
    }
}
