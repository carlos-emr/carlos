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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Fills in what the steps of a direction leave unsaid: a schedule carried over from the step before,
 * a place that is named once for all doses, and the later steps of an even reduction.
 *
 * @since 2026-12-22
 */
final class ImpliedPartResolver {

    /** An even reduction with more steps than this is taken for a mistake. */
    private static final int MOST_REDUCTIONS = 60;

    private final List<StepDraft> steps;
    private final Consumer<SigDoubt> doubts;

    /**
     * Completes the steps of one direction.
     *
     * @param steps  List of StepDraft the steps, changed in place
     * @param doubts Consumer of SigDoubt receives what stands in the way of a quantity
     */
    ImpliedPartResolver(List<StepDraft> steps, Consumer<SigDoubt> doubts) {
        this.steps = steps;
        this.doubts = doubts;
    }

    /**
     * Gives doses the schedule that is written once for all of them.
     */
    void resolveSharedSchedules() {
        for (StepDraft step : steps) {
            for (int i = step.doses.size() - 2; i >= 0; i--) {
                shareSchedule(step.doses.get(i), step.doses.get(i + 1));
            }
        }
    }

    /**
     * {@code 2 tabs x 4 days, 1 tab x 4 days, all in the morning}: a daily schedule after the last length is that of
     * every step, when no step has one.
     */
    void resolveScheduleOfAllSteps() {
        List<StepDraft.TimedDose> doses = steps.stream().map(StepDraft::onlyDose).toList();
        Schedule last = doses.getLast() == null ? null : doses.getLast().schedule;
        boolean shared = last != null && (last.isOnceADayAtANamedTime() || last.sameRate(Schedule.rate(1, 1)))
                && doses.subList(0, doses.size() - 1).stream().allMatch(dose -> dose != null && dose.isUntimed());
        if (shared) {
            doses.forEach(dose -> dose.schedule = last);
        }
    }

    /**
     * {@code 1/2 tab x 1 week then 1 tab daily x 5 weeks}: once a day from the start. With the same amount in both
     * steps, something is missing in the first one.
     */
    void resolveScheduleOfFirstStep() {
        StepDraft second = steps.size() > 1 ? steps.get(1) : null;
        StepDraft.TimedDose dose = steps.getFirst().onlyDose();
        StepDraft.TimedDose next = second == null ? null : second.onlyDose();
        boolean open = dose != null && dose.isUntimed() && !dose.single && steps.getFirst().course != null
                && next != null && next.schedule != null && next.schedule.isOnceADay();
        if (open && second.opening == SigPhrase.Link.THEN
                && dose.dose != null && next.dose != null
                && dose.dose.unit() == next.dose.unit() && !dose.dose.sameAmount(next.dose)) {
            dose.schedule = next.schedule;
        }
    }

    /** {@code 1 drop in the left eye and 2 drops in the right eye BID}. */
    private static void shareSchedule(StepDraft.TimedDose first, StepDraft.TimedDose second) {
        boolean placed = first.site != null && second.site != null;
        if (first.isUntimed() && placed && second.schedule != null
                && (second.link == SigPhrase.Link.AND || first.site.isOtherSideOf(second.site))) {
            first.schedule = second.schedule;
        }
    }

    /**
     * {@code 500 mg as a single dose x 3 days} is a daily dose. A loading dose is not, so a
     * course leaves its frequency open.
     */
    private static Schedule ofSingleDose(StepDraft.TimedDose dose, Course course) {
        if (course == null || dose.loading && !course.days().isAbove(ExactAmount.ONE)) {
            return Schedule.once();
        }
        return dose.loading ? null : Schedule.rate(1, 1);
    }

    /**
     * Fills in the schedules of a step from its meals, its length or the step before.
     *
     * @param step StepDraft the step
     * @param last StepDraft the step before, or {@code null}
     */
    void resolveSchedules(StepDraft step, StepDraft last) {
        StepDraft.TimedDose only = step.onlyDose();
        boolean timed = step.doses.stream().anyMatch(dose -> dose.schedule != null && dose.schedule.isMoments());
        for (StepDraft.TimedDose dose : step.doses) {
            if (dose.schedule == null && dose.forSleep) {
                dose.schedule = Schedule.at(Set.of(DayMoment.Part.BEDTIME));
            }
            if (dose.schedule == null && dose.daytime && timed) {
                dose.schedule = Schedule.at(Set.of(DayMoment.Part.NOON));          // "1 am, 1 during the day, 1 hs"
            }
            if (dose.schedule == null && dose.isOnce()) {
                dose.schedule = ofSingleDose(dose, step.course);
            }
            if (dose.meals != null && dose.meals.each()) {
                resolveMealSchedule(dose);
            }
            if (dose.schedule == null && step.course != null && step.course.nights()) {
                dose.schedule = Schedule.at(Set.of(DayMoment.Part.BEDTIME));
            }
            if (dose.schedule == null && step.course != null && step.course.eachDay() && only != null) {
                dose.schedule = Schedule.rate(1, 1);
            }
        }
        StepDraft.TimedDose before = last == null ? null : last.onlyDose();
        boolean goesOn = only != null && only.schedule == null && step.course != null && before != null
                && before.schedule != null && (before.schedule.isRate() || before.schedule.isOnceADayAtANamedTime());
        if (goesOn) {
            boolean supply = step.opening != SigPhrase.Link.THEN && only.dose != null && before.dose != null
                    && only.dose.unit() == before.dose.unit() && only.dose.max().isAbove(before.dose.max().times(3));
            if (supply) {
                doubts.accept(SigDoubt.NUMBER_UNCLEAR);                            // "1 tab BID x 10 days. 20 tabs/10 days"
            }
            only.schedule = before.schedule;
        }
    }

    /** “Each meal” supplies the rate on treatment days. A stated rate already counts those meals. */
    private void resolveMealSchedule(StepDraft.TimedDose dose) {
        if (dose.schedule == null) {
            dose.schedule = Schedule.rate(3, 1);
        } else if (dose.schedule.often() == null) {
            dose.schedule = ScheduleCombiner.with(dose.schedule, Schedule.rate(3, 1));
            if (dose.schedule == null) {
                doubts.accept(SigDoubt.SCHEDULES_DIFFER);
            }
        }
    }

    /**
     * Writes out an even reduction: {@code 50 mg daily, decrease by 5 mg every 3 days until off} has
     * one more step for every reduction. If there are several doses a day, nobody knows whether each of them is
     * reduced or one of them: {@code 1 tab TID, decrease by 1 tab every week until off}.
     *
     * @param reduction SigPhrase.StepDown the reduction
     * @param first     StepDraft the step it starts from
     */
    void resolveStepDown(SigPhrase.StepDown reduction, StepDraft first) {
        StepDraft.TimedDose start = first.onlyDose();
        boolean several = start != null && start.schedule != null && !start.schedule.isOnceADay();
        boolean usable = start != null && start.dose != null && start.schedule != null && !several
                && first.doseCount == 0 && start.dose.unit() == reduction.unit() && start.dose.isFixed()
                && !reduction.by().isZero();
        int reductions = usable ? start.dose.max().dividedBy(reduction.by()).wholeValue() : 0;
        if (reductions < 1 || reductions > MOST_REDUCTIONS) {
            doubts.accept(several ? SigDoubt.NUMBER_UNCLEAR : SigDoubt.DOSE_CHANGE);
            return;
        }
        Course each = Course.of(ExactAmount.of(reduction.everyDays()), 1);
        first.course = first.course == null ? each : first.course;
        for (int left = reductions - 1; left > 0; left--) {
            StepDraft step = new StepDraft();
            StepDraft.TimedDose dose = new StepDraft.TimedDose();
            ExactAmount amount = reduction.by().times(left);
            dose.dose = Dose.of(amount, amount, start.dose.unit(), false);
            dose.schedule = start.schedule;
            dose.site = start.site;
            step.course = each;
            step.doses.add(dose);
            steps.add(steps.indexOf(first) + reductions - left, step);
        }
    }

    /**
     * Gives doses without a place the only one that is stated, and checks places that must not be treated.
     *
     * @param excluded List of Site the places that must not be treated
     */
    void resolveSites(List<Site> excluded) {
        resolveRepeatedSites();
        List<StepDraft.TimedDose> doses = steps.stream().flatMap(step -> step.doses.stream()).toList();
        Site firstNamed = doses.stream().map(dose -> dose.site).filter(Objects::nonNull).findFirst().orElse(null);
        boolean contradicted = excluded.stream().anyMatch(place -> doses.stream()
                .anyMatch(dose -> dose.site != null && dose.site.organ() == place.organ()
                        && isExcluded(dose.site.side(), place.side())));
        // "1 drop BID. Do not use in the left eye." leaves one eye, so the count is that of a dose without a place.
        if (contradicted) {
            doubts.accept(SigDoubt.SITES_DIFFER);
        }
        Set<Site> named = new LinkedHashSet<>();                                   // in the last step that names any
        for (StepDraft step : steps) {
            Set<Site> own = new LinkedHashSet<>();
            step.doses.stream().map(dose -> dose.site).filter(Objects::nonNull).forEach(own::add);
            Set<Site> known = own.isEmpty() ? named : own;
            for (StepDraft.TimedDose dose : step.doses) {
                if (dose.site == null && firstNamed != null) {
                    dose.site = placeOf(known, own.isEmpty(), firstNamed);
                }
            }
            named = known;
        }
    }

    /**
     * A new frequency applies to both parts of {@code 1 drop right and 2 drops left BID, then daily}.
     * Wait until each side has its full schedule and restated doses have been removed. Separate
     * schedules or parallel courses leave it unclear which part is to change.
     */
    private void resolveRepeatedSites() {
        Site selectedFromUnequalPair = null;
        for (int i = 1; i < steps.size(); i++) {
            StepDraft step = steps.get(i);
            StepDraft prior = steps.get(i - 1);
            if (!step.hasSameDose || prior.doses.stream().noneMatch(dose ->
                    dose.site != null && dose.site.isDropOrSpraySite())) {
                selectedFromUnequalPair = null;
                continue;
            }
            StepDraft.TimedDose next = step.onlyDose();
            if (i > 1 && prior.runsBeside(steps.get(i - 2))) {
                doubts.accept(SigDoubt.SITES_DIFFER);
            } else if (selectedFromUnequalPair != null && (next == null || !selectedFromUnequalPair.equals(next.site))) {
                // After narrowing to one side, another change of site needs a stated dose.
                // Neither the last written amount nor the selected side defines the new dose.
                doubts.accept(SigDoubt.SITES_DIFFER);
            } else if (prior.doses.size() > 1) {
                selectedFromUnequalPair = repeatPair(prior, step);
            } else if (next != null && next.site != null && next.site.equals(prior.onlyDose().site)) {
                // A side selected from a pair may itself continue at a third frequency.
                next.dose = prior.onlyDose().dose;
            }
        }
    }

    /** Returns the selected site when only one of two different doses continues. */
    private Site repeatPair(StepDraft prior, StepDraft step) {
        StepDraft.TimedDose next = step.onlyDose();
        StepDraft.TimedDose first = prior.doses.getFirst();
        StepDraft.TimedDose second = prior.doses.getLast();
        if (next == null || prior.doses.size() != 2 || first.site == null || second.site == null
                || !first.site.isOtherSideOf(second.site) || first.schedule == null
                || !first.schedule.equals(second.schedule) || first.dose == null || second.dose == null) {
            doubts.accept(SigDoubt.SITES_DIFFER);
            return null;
        }
        if (first.site.equals(next.site) || second.site.equals(next.site)) {
            next.dose = first.site.equals(next.site) ? first.dose : second.dose;
            return first.dose.equals(second.dose) ? null : next.site;
        }
        if (next.site != null && !first.site.and(second.site).isSamePlaces(next.site)) {
            doubts.accept(SigDoubt.SITES_DIFFER);
            return null;
        }
        StepDraft.TimedDose other = new StepDraft.TimedDose();
        other.dose = first.dose;
        other.site = first.site;
        other.schedule = next.schedule;
        step.doses.addFirst(other);
        next.dose = second.dose;
        next.site = second.site;
        next.link = SigPhrase.Link.AND;
        return null;
    }

    /** The place of a dose that names none: the one its step names, or else the one named last before it. */
    private Site placeOf(Set<Site> known, boolean carriedOver, Site firstNamed) {
        // "1 drop BID x 7 days then 1 drop OU daily"
        if (known.isEmpty()) {
            if (firstNamed.places() != 1) {
                doubts.accept(SigDoubt.SITES_UNKNOWN);
            }
            return firstNamed;
        }
        Site place = known.iterator().next();
        boolean several = known.stream().anyMatch(other -> carriedOver
                ? !other.isSamePlaces(place) : other.places() != place.places());
        if (several) {
            doubts.accept(SigDoubt.SITES_UNKNOWN);
        }
        return place;
    }

    /** Compares {@code 2 drops total} with what the single places come to. */
    void checkTotals() {
        for (StepDraft step : steps) {
            if (step.total == null) {
                continue;
            }
            ExactAmount sum = ExactAmount.ZERO;
            for (StepDraft.TimedDose dose : step.doses) {
                sum = sum.plus(dose.dose.max().times(dose.doseMultiplier()));
            }
            if (!sum.sameValue(step.total.max())) {
                doubts.accept(SigDoubt.TOTAL_DIFFERS);
            }
        }
    }

    private static boolean isExcluded(Site.Side side, Site.Side excluded) {
        return excluded == side || side.isPair() || excluded.isPair();
    }
}
