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
import java.util.ArrayList;
import java.util.List;

/**
 * A step of a direction while {@link SigStepComposer} puts it together. The fields are filled in as
 * the phrases are read and completed by {@link ImpliedPartResolver} and {@link RepeatedDoseResolver}.
 *
 * @since 2026-12-22
 */
final class StepDraft {

    /** An amount, its schedule and its place, any of which may still be missing. */
    static final class TimedDose {
        Dose dose;
        Schedule schedule;
        Site site;
        SigPhrase.WithMeals meals;
        /** What stands between this dose and the one before it. */
        Link link = Link.NONE;
        /** The amount is for all places together. */
        boolean wholeDose;
        /** The amount is for the whole day: {@code in 2 divided doses}. */
        ParsedSig.Division division;
        SigText.Span condition;
        /** The amount is taken at one time: {@code as a single dose}. */
        boolean single;
        /** The amount is a loading dose. */
        boolean loading;
        /** The dose is taken {@code during the day}, which is a time of its own beside a morning or a bedtime dose. */
        boolean daytime;
        /** The dose is {@code for sleep}, which says when it is taken if nothing else does. */
        boolean forSleep;
        /** Whether any site attached to this dose came from the abbreviation {@code OD}. */
        boolean odSite;

        /** Multiplier for a per-site amount. A shared total already includes all places. */
        int doseMultiplier() {
            return wholeDose || site == null ? 1 : Math.max(1, site.places());
        }

        /** Nothing is known about when the dose is taken. */
        boolean isUntimed() {
            return schedule == null && meals == null && !daytime && !forSleep;
        }

        /** The dose is given once only. */
        boolean isOnce() {
            return schedule == null ? single && meals == null : schedule.isOnce();
        }

        /** Both doses can be taken on one day: they go to other places, or are taken at other times. */
        private boolean isBeside(TimedDose other, boolean joined) {
            boolean elsewhere = site != null && other.site != null && site.isApartFrom(other.site);
            return elsewhere || schedule != null && other.schedule != null && schedule.isBeside(other.schedule, joined);
        }

        SigReading.TimedDose toReading() {
            return new SigReading.TimedDose(dose, schedule, site, wholeDose, condition, division);
        }
    }

    final List<TimedDose> doses = new ArrayList<>();
    Course course;
    DayOfWeek startDay;
    int doseCount;
    /**
     * What goes into all places together, when the direction says it beside the amount for each: {@code 2 drops total}.
     */
    Dose total;
    /** A count that stands beside the step: {@code x 3 days (6 drops total)}. */
    SigPhrase.Dispensed counted;
    /** The step names no dose, so it has the one of the step before: {@code BID x 7 days, then daily x 7 days}. */
    boolean hasSameDose;
    /** What connects this step to the one before. After anything but {@code then} it may run beside that one. */
    Link opening = Link.THEN;
    SigText.Span boundary;
    boolean directlyAfterCourse;

    /** A bare conjunction cannot decide whether overlapping doses replace or add to each other. */
    SigReading.Relation relationTo(StepDraft before) {
        if (course != null && course.offset() > 0) {
            return SigReading.Relation.STAGGERED;
        }
        if (opening == Link.THEN) {
            return SigReading.Relation.SUCCESSIVE;
        }
        if (opening == Link.OR) {
            return SigReading.Relation.ALTERNATIVE;
        }
        if (runsBeside(before)) {
            return SigReading.Relation.CONCURRENT;
        }
        if (opening != Link.AND && maySayAgain(before)) {
            return SigReading.Relation.POSSIBLE_RESTATEMENT;
        }
        if ((opening == Link.AND || opening == Link.NONE) && course != null && before.course != null
                && course.counted() == Course.Counted.TIME && before.course.counted() == Course.Counted.TIME
                && (directlyAfterCourse && !hasSameDose || hasNamedTimes() && before.hasNamedTimes())) {
            return SigReading.Relation.UNRESOLVED;
        }
        return SigReading.Relation.SUCCESSIVE;
    }

    private boolean hasNamedTimes() {
        return doses.stream().anyMatch(dose -> dose.schedule != null && dose.schedule.isMoments());
    }

    /**
     * Whether the step says when it ends, so that a further dose belongs to the next one.
     *
     * @return boolean {@code true} when it has a length, a number of doses or a single administration
     */
    boolean isComplete() {
        return course != null || doseCount > 0 || doses.stream().anyMatch(TimedDose::isOnce);
    }

    /**
     * Whether the step may only say again what the one before it says: it is as long and comes to as much, as in
     * {@code 1 tab BID x 7 days, 2 tabs daily x 7 days}, or it says the dose in another measure, as in
     * {@code 500 mg BID x 7 days, 1 tab BID x 7 days}. Two tablets at bedtime are not one tablet twice a day.
     *
     * @param last StepDraft the step before
     * @return boolean {@code true} when it may be the same week and not the next one
     */
    boolean maySayAgain(StepDraft last) {
        boolean asLong = course != null && last.course != null && course.days().sameValue(last.course.days());
        ExactAmount own = asLong && !runsBeside(last) && isAtPlacesOf(last) ? total() : null;
        ExactAmount other = own == null ? null : last.total();
        if (other == null) {
            return false;
        }
        DoseUnit unit = doses.getFirst().dose.unit();
        DoseUnit before = last.doses.getFirst().dose.unit();
        boolean comparable = saysWholeDay() || last.saysWholeDay() || isOfOneSize(last.doses.getFirst().dose)
                && last.isOfOneSize(doses.getFirst().dose);
        return unit.isStrength() != before.isStrength() || unit == before && own.sameValue(other) && comparable;
    }

    /** {@code 2 tabs daily} may be what is taken in the whole day. */
    private boolean saysWholeDay() {
        TimedDose only = onlyDose();
        Schedule often = only == null ? null : only.schedule;
        return often != null && often.isDailyRate() && often.times() == 1 && often.moments().isEmpty();
    }

    private boolean isOfOneSize(Dose size) {
        return doses.stream().allMatch(each -> each.dose.max().sameValue(size.max()));
    }

    /** What the doses of the step come to, or {@code null} when they cannot be added up. */
    private ExactAmount total() {
        ExactAmount sum = ExactAmount.ZERO;
        for (TimedDose each : doses) {
            boolean adds = each.dose != null && each.schedule != null && !each.schedule.isOnce()
                    && each.dose.unit() == doses.getFirst().dose.unit();
            if (!adds) {
                return null;
            }
            ExactAmount times = course.administrations(each.schedule, startDay);
            if (times == null) {
                return null;
            }
            sum = sum.plus(times.times(each.dose.max()));
        }
        return doses.isEmpty() ? null : sum;
    }

    private boolean isAtPlacesOf(StepDraft other) {
        return doses.stream().allMatch(mine -> other.doses.stream().allMatch(each -> mine.site == null
                || each.site == null || mine.site.isSamePlaces(each.site)));
    }

    /** Whether the doses of both steps are taken on the same days, at other times or in other places. */
    boolean runsBeside(StepDraft before) {
        return opening != Link.THEN && !doses.isEmpty() && doses.stream()
                .allMatch(mine -> before.doses.stream().allMatch(other -> mine.isBeside(other, opening == Link.AND)));
    }

    /**
     * The only dose of the step.
     *
     * @return TimedDose the dose, or {@code null} when the step has none or several
     */
    TimedDose onlyDose() {
        return doses.size() == 1 ? doses.getFirst() : null;
    }

    /**
     * The finished step.
     *
     * @param relation SigReading.Relation the resolved boundary
     * @return SigReading.Step what the step says
     */
    SigReading.Step toReading(SigReading.Relation relation) {
        return new SigReading.Step(doses.stream().map(TimedDose::toReading).toList(), course,
                doseCount, counted, relation, startDay);
    }
}
