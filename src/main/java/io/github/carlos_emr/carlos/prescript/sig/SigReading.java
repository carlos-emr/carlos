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

import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Dispensed;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Doubtful;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Maximum;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Method;

import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a direction says, before the product is looked at.
 *
 * @param steps      List of Step the steps in the order they are taken; at least one
 * @param method     Method what is done with the drug, such as {@code take}, or {@link Method#NONE}
 * @param routes     List of String codes of the routes that are named, such as {@code PO}
 * @param onBody     boolean whether the dose is put on the body: {@code to the affected area}
 * @param asNeeded   boolean whether the dose is taken as needed
 * @param onOccasion boolean whether a dose without a schedule is taken each time something happens
 * @param cycles     int how often the whole course is taken, or 0 when the direction does not say
 * @param daysOff    int days without a dose written after the course
 * @param again      boolean whether the course is repeated once
 * @param againAfter ExactAmount delay in days before the repeat starts, or {@code null} when unspecified
 * @param maxima     List of Maximum the most that may be taken
 * @param dispensed  Dispensed the count written for the pharmacy, or {@code null}
 * @param doubts     List of Doubtful what stands in the way of a quantity; empty when nothing does
 * @param conditions List of conditions and the actions they govern
 * @since 2026-12-22
 */
record SigReading(List<Step> steps, Method method, List<String> routes, boolean onBody, boolean asNeeded,
        boolean onOccasion, int cycles, int daysOff, boolean again, ExactAmount againAfter, List<Maximum> maxima,
        Dispensed dispensed, List<Doubtful> doubts, List<SigPhrase.OnCondition> conditions) {

    SigReading(List<Step> steps, Method method, List<String> routes, boolean onBody, boolean asNeeded,
            boolean onOccasion, int cycles, int daysOff, boolean again, List<Maximum> maxima, Dispensed dispensed,
            List<Doubtful> doubts) {
        this(steps, method, routes, onBody, asNeeded, onOccasion, cycles, daysOff, again, null, maxima, dispensed,
                doubts, List.of());
    }

    /** The reading of a direction that says nothing. */
    static final SigReading EMPTY = new SigReading(List.of(new Step(List.of(), null, 0, null, false, null)),
            Method.NONE, List.of(), false, false, false, 0, 0, false, null, List.of(), null, List.of(), List.of());

    /** How the step starts relative to the preceding one. Within-day slots share one step. */
    enum Relation { FIRST, SUCCESSIVE, CONCURRENT, STAGGERED, ALTERNATIVE, POSSIBLE_RESTATEMENT, UNRESOLVED }

    /**
     * One step of a course.
     *
     * @param doses     List of TimedDose what is taken in this step
     * @param course    Course how long it lasts, or {@code null}
     * @param doseCount int how many doses it has, when the direction counts doses instead of days; otherwise 0
     * @param counted   Dispensed the count written beside it, or {@code null}
     * @param relation  Relation evidence for the boundary with the preceding step
     * @param startDay  DayOfWeek first day named for this step, or {@code null} if none is written
     */
    record Step(List<TimedDose> doses, Course course, int doseCount, Dispensed counted, Relation relation,
            DayOfWeek startDay) {

        Step(List<TimedDose> doses, Course course, int doseCount, Dispensed counted, boolean alongside,
                DayOfWeek startDay) {
            this(doses, course, doseCount, counted, alongside ? Relation.CONCURRENT : Relation.FIRST, startDay);
        }

        boolean alongside() {
            return relation == Relation.CONCURRENT || relation == Relation.ALTERNATIVE;
        }

        /** Whether any dose is restricted to particular days of the week. */
        boolean calendarDependent() {
            return doses.stream().anyMatch(dose -> dose.schedule() != null && dose.schedule().calendarDependent());
        }

        /**
         * Whether every dose of this step has the same amount.
         *
         * @return boolean {@code true} when there is one dose, or all are equal
         */
        boolean hasOneAmount() {
            Dose first = doses.isEmpty() ? null : doses.getFirst().dose();
            return first != null
                    && doses.stream().allMatch(each -> each.dose() != null && each.dose().isAsMany(first));
        }

        /** A later schedule can describe the opening dose only if it goes to the same places in the same amount. */
        private boolean hasSameDoseAs(Step other) {
            if (!hasOneAmount() || !other.hasOneAmount()) {
                return false;
            }
            TimedDose first = doses.getFirst();
            if (!first.dose().isAsMany(other.doses.getFirst().dose())
                    || !sharesAllocation(first) || !other.sharesAllocation(first)) {
                return false;
            }
            return first.site() == null || treatedSites().isSamePlaces(other.treatedSites());
        }

        // A total shared across both eyes and the same number of drops per eye are different doses.
        private boolean sharesAllocation(TimedDose first) {
            return doses.stream().allMatch(each -> each.wholeDose() == first.wholeDose()
                    && (each.site() == null) == (first.site() == null));
        }

        /** Count separately named right and left sites like a single mention of both. */
        private Site treatedSites() {
            return doses.stream().map(TimedDose::site).distinct().reduce(Site::and).orElseThrow();
        }

        /**
         * Whether no dose of this step says how much: {@code apply BID x 2 weeks}.
         *
         * @return boolean {@code true} when every amount is missing
         */
        boolean hasNoAmount() {
            return doses.stream().allMatch(each -> each.dose() == null);
        }

        /**
         * How often the doses of this step are taken: the schedule they share, or the times of day or days
         * of the week of all of them when each time has the same amount.
         *
         * @return Schedule the schedule, or {@code null} when a dose has none or no single one covers them
         */
        Schedule schedule() {
            return combinedSchedule(false);
        }

        /** A morning dose and a bedtime dose are twice daily even when their amounts differ. */
        Schedule administrationSchedule() {
            return combinedSchedule(true);
        }

        private Schedule combinedSchedule(boolean independentOfAmount) {
            Map<Site, Schedule> bySite = new LinkedHashMap<>();
            for (TimedDose dose : doses) {
                Schedule known = bySite.get(dose.site());
                Schedule all = known == null || dose.schedule() == null
                        ? dose.schedule() : together(known, dose.schedule(), independentOfAmount);
                if (all == null) {
                    return null;
                }
                bySite.put(dose.site(), all);
            }
            List<Schedule> all = List.copyOf(bySite.values());
            return all.isEmpty() || all.stream().anyMatch(each -> !each.code().equals(all.getFirst().code()))
                    ? null : all.getFirst();
        }

        private Schedule together(Schedule known, Schedule next, boolean independentOfAmount) {
            boolean same = known.code().equals(next.code()) && known.moments().equals(next.moments())
                    && known.weekdays().equals(next.weekdays());
            if (same) {
                return known;
            }
            return independentOfAmount || hasOneAmount() ? ScheduleCombiner.and(known, next) : null;
        }
    }

    /**
     * An amount with its schedule and place.
     *
     * @param dose      Dose how much, or {@code null}
     * @param schedule  Schedule how often, or {@code null}
     * @param site      Site where, or {@code null}
     * @param wholeDose boolean whether the amount is for all places together
     * @param condition SigText.Span condition on this administration or null
     */
    record TimedDose(Dose dose, Schedule schedule, Site site, boolean wholeDose, SigText.Span condition,
                     ParsedSig.Division division) {
        TimedDose(Dose dose, Schedule schedule, Site site, boolean wholeDose) {
            this(dose, schedule, site, wholeDose, null, null);
        }
    }

    /** Distinguish need, conditions and unresolved scope even though the legacy PRN flag is boolean. */
    ParsedSig.Use use() {
        if (conditions.stream().anyMatch(c -> c.target() == SigPhrase.OnCondition.Target.UNRESOLVED)) {
            return ParsedSig.Use.UNRESOLVED;
        }
        if (asNeeded) {
            return ParsedSig.Use.AS_NEEDED;
        }
        return conditions.isEmpty() ? ParsedSig.Use.SCHEDULED : ParsedSig.Use.CONDITIONAL;
    }

    boolean variableUse() {
        return asNeeded || conditions.stream().anyMatch(c -> c.target() != SigPhrase.OnCondition.Target.INITIATION)
                || steps.stream().flatMap(step -> step.doses().stream())
                .anyMatch(dose -> dose.dose() != null && !dose.dose().isFixed());
    }

    /**
     * What the course opens with: the first step, and the steps that run alongside it, as in
     * {@code 1 drop in the right eye BID for 7 days and 1 drop in the left eye BID for 14 days}.
     *
     * @return Step all doses that are taken from the first day on, with the length of the first step
     */
    Step opening() {
        Step first = steps.getFirst();
        List<TimedDose> together = new ArrayList<>(first.doses());
        for (int i = 1; i < steps.size() && steps.get(i).alongside(); i++) {
            together.addAll(steps.get(i).doses());
        }
        return new Step(List.copyOf(together), first.course(), first.doseCount(), null, false, first.startDay());
    }

    /**
     * The first step in which the first dose is taken more than once: the second one in
     * {@code 1 tab now, then 1 tab BID x 7 days}. A first dose of another size or at another site stays on its own.
     *
     * @return Step the step, or the {@linkplain #opening() opening} when no such step follows a single dose
     */
    Step regular() {
        Step step = opening();
        if (hasDifferentRoutes()) {
            return step;
        }
        for (Step next : steps.subList(1, steps.size())) {
            Schedule often = step.schedule();
            if (often == null || !often.isOnce() || !step.hasSameDoseAs(next)) {
                break;
            }
            step = next;
        }
        return step;
    }

    /** Whether a multi-step course names more than one administration route. */
    boolean hasDifferentRoutes() {
        return steps.size() > 1 && routes.size() > 1
                && routes.stream().anyMatch(code -> !SigText.sameAscii(routes.getFirst(), code));
    }

    /**
     * Whether a written total, of the whole course or of one step, counts a unit.
     *
     * @param unit DoseUnit the unit
     * @return boolean {@code true} for {@code (30 drops total)} and {@link DoseUnit#DROP}
     */
    boolean hasCountOf(DoseUnit unit) {
        return dispensed != null && dispensed.unit() == unit
                || steps.stream().anyMatch(step -> step.counted() != null && step.counted().unit() == unit);
    }

    /**
     * The first dose of the direction, which is the one saved with the prescription.
     *
     * @return TimedDose the dose, or {@code null} when none was read
     */
    TimedDose firstDose() {
        return steps.getFirst().doses().isEmpty() ? null : steps.getFirst().doses().getFirst();
    }
}
