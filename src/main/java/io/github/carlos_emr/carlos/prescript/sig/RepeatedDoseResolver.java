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
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Decides which doses of one step are the same dose said twice, which are separate doses, and which
 * contradict each other. A repeated dose is dropped, never added.
 *
 * @since 2026-12-22
 */
final class RepeatedDoseResolver {

    private RepeatedDoseResolver() {
    }

    /**
     * Resolves the doses of a step.
     *
     * @param step   StepDraft the step, changed in place
     * @param before StepDraft the step before it, or {@code null}
     * @param doubts Consumer of SigDoubt receives what stands in the way of a quantity
     */
    static void resolve(StepDraft step, StepDraft before, Consumer<SigDoubt> doubts) {
        checkLengths(step, doubts);
        nameTimes(step);
        shareUnits(step, before);
        dropRestatedRate(step);
        dropRestatedTimes(step, doubts);
        joinOtherWordings(step, doubts);
        if (hasUnit(step, DoseUnit.UNSTATED)
                && step.doses.stream().anyMatch(dose -> dose.dose != null && dose.dose.unit().isStrength())) {
            doubts.accept(SigDoubt.UNIT_MISSING);
        }
        dropRepeatedDoses(step, doubts);
    }

    private static boolean hasUnit(StepDraft step, DoseUnit unit) {
        return step.doses.stream().anyMatch(dose -> dose.dose != null && dose.dose.unit() == unit);
    }

    /** {@code 1 tab daily in the morning and 1 tab daily at bedtime}: two doses a day, each at its own time. */
    private static void nameTimes(StepDraft step) {
        boolean named = step.doses.size() > 1 && step.doses.stream().allMatch(dose -> dose.schedule != null
                && dose.schedule.isOnceADayAtANamedTime());
        if (named) {
            step.doses.forEach(dose -> dose.schedule = dose.schedule.atItsTime());
        }
    }

    /**
     * {@code 5 mL in the morning, 5 at noon and 10 at bedtime}, {@code 15 mL BID x 7 days, then 10 daily x 7 days}: the
     * bare numbers are millilitres too.
     */
    private static void shareUnits(StepDraft step, StepDraft previous) {
        Dose before = previous == null ? null : previous.doses.stream().map(dose -> dose.dose)
                .filter(Objects::nonNull).reduce((first, last) -> last).orElse(null);
        for (StepDraft.TimedDose dose : step.doses) {
            boolean first = dose == step.doses.getFirst();
            boolean listed = first || (dose.link == Link.AND || dose.link == Link.COMMA || dose.link == Link.NONE)
                    && dose.schedule != null && (dose.schedule.isMoments() || dose.schedule.isOnce());
            if (dose.dose != null && before != null && listed) {
                dose.dose = dose.dose.inUnitOf(before);
            }
            before = dose.dose == null ? before : dose.dose;
        }
    }

    // ---- lengths and named times

    private static void checkLengths(StepDraft step, Consumer<SigDoubt> doubts) {
        for (StepDraft.TimedDose dose : step.doses) {
            Schedule schedule = dose.schedule;
            if (schedule == null) {
                continue;
            }
            // "500 mg BID in 2 divided doses": 500 mg each time or in a day.
            if (dose.divided && !(schedule.isDailyRate() && schedule.times() == 1)) {
                doubts.accept(SigDoubt.SCHEDULES_DIFFER);
            }
            if (schedule.isOnce() && step.course != null && step.course.days().isAbove(ExactAmount.ONE)) {
                doubts.accept(SigDoubt.LENGTHS_DIFFER);
            }
            if (schedule.isDailyRate() && schedule.moments().size() >= 2
                    && schedule.moments().size() != schedule.times()) {
                doubts.accept(SigDoubt.TIMES_DIFFER);
            }
        }
        StepDraft.TimedDose only = step.onlyDose();
        boolean counted = step.doseCount > 0 && step.course != null && only != null && only.schedule != null
                && !only.schedule.isEveryFewMinutes();
        ExactAmount times = counted ? step.course.administrations(only.schedule, step.startDay) : null;
        if (times != null && !times.sameValue(ExactAmount.of(step.doseCount))) {
            doubts.accept(SigDoubt.LENGTHS_DIFFER);
        }
    }

    // ---- a schedule and then the same doses in other words

    /**
     * {@code 1 patch weekly (1/week)}, {@code 2 tabs BID (2 per day)}, {@code 2 tabs BID (4/day)}: how many doses, or
     * how many units, there are in a period.
     */
    private static void dropRestatedRate(StepDraft step) {
        if (step.doses.size() != 2) {
            return;
        }
        StepDraft.TimedDose whole = step.doses.getFirst();
        StepDraft.TimedDose again = step.doses.getLast();
        boolean restated = again.link == Link.BRACKET && again.site == null
                && whole.dose != null && whole.schedule != null && whole.schedule.isRate()
                && again.dose != null && again.dose.unit() == DoseUnit.UNSTATED && again.dose.isFixed()
                && again.schedule != null && again.schedule.isRate() && again.schedule.times() == 1
                && again.schedule.moments().isEmpty();
        if (!restated) {
            return;
        }
        ExactAmount count = again.dose.max().times(whole.schedule.days());
        ExactAmount doses = ExactAmount.of((long) whole.schedule.times() * again.schedule.days());
        boolean units = whole.dose.unit().isCounted() && whole.dose.isFixed()
                && count.sameValue(doses.times(whole.dose.max()));
        if (count.sameValue(doses) || units) {
            step.doses.removeLast();
        }
    }

    /**
     * {@code twice daily (1 in the morning and 1 in the evening)}: doses at named times after a complete
     * dose are checked against it and dropped. {@code 100 mg daily (1 tab in the morning and 1 tab at night)}
     * says how the 100 mg are made up.
     */
    private static void dropRestatedTimes(StepDraft step, Consumer<SigDoubt> doubts) {
        if (step.doses.size() < 2) {
            return;
        }
        StepDraft.TimedDose whole = step.doses.getFirst();
        List<StepDraft.TimedDose> rest = step.doses.subList(1, step.doses.size());
        boolean repeatable = whole.dose != null && whole.schedule != null && whole.schedule.isDailyRate()
                && whole.schedule.moments().isEmpty();
        if (!repeatable || rest.getFirst().link == Link.AND
                || !rest.stream().allMatch(dose -> isAtNamedTimes(dose, rest))) {
            return;
        }
        int times = rest.stream().mapToInt(dose -> dose.schedule.times()).sum();
        // "1 drop BID (1 drop into both eyes every 12 hours)": the place of the explanation is the place of the dose
        if (rest.getFirst().link == Link.BRACKET && times == whole.schedule.times()
                && rest.stream().allMatch(dose -> placeOf(whole, dose) == Place.ADDED
                        && dose.site.isSamePlaces(rest.getFirst().site))) {
            whole.site = rest.getFirst().site;
            whole.wholeDose |= rest.stream().allMatch(dose -> dose.wholeDose);
        }
        if (!rest.stream().allMatch(dose -> placeOf(whole, dose) == Place.SAME)) {
            // "1 drop OD BID (1 drop OS qam and 1 drop OS qhs)" explains the doses, but for the other eye
            if (rest.getFirst().link == Link.BRACKET && times == whole.schedule.times()) {
                doubts.accept(SigDoubt.SITES_DIFFER);
            }
            return;
        }
        DoseUnit unit = rest.getFirst().dose.unit();
        DoseUnit effective = unit == DoseUnit.UNSTATED && whole.dose.unit().isCounted() ? whole.dose.unit() : unit;
        boolean otherMeasure = effective.isStrength() != whole.dose.unit().isStrength();
        // "half a tablet in the morning and half at night", "2 tabs BID, 1 in the morning and 1 at bedtime"
        if (rest.stream().anyMatch(dose -> dose.dose.unit() != effective
                && !(effective.isCounted() && dose.dose.unit() == DoseUnit.UNSTATED))
                || effective != whole.dose.unit() && !otherMeasure) {
            return;
        }
        // "4 capsules daily, 2 am and 2 pm" and "1 tab BID (2 tabs daily)" agree; "1 tab BID,
        // 2 tabs at bedtime" is one more dose; "1 tab TID, 1 am and 1 pm" is a mistake.
        boolean total = whole.schedule.times() == 1 || rest.stream().noneMatch(dose -> dose.schedule.isMoments());
        if (!total && times != whole.schedule.times()) {
            if (rest.size() > 1) {
                doubts.accept(SigDoubt.TIMES_DIFFER);
            }
            return;
        }
        if (rest.size() == 1 && whole.schedule.times() == 1 && rest.getFirst().link != Link.BRACKET
                && (otherMeasure || isSameCount(whole.dose, rest.getFirst().dose))) {
            if (otherMeasure) {
                doubts.accept(SigDoubt.TIMES_UNCLEAR);                             // "1 tab daily, 5 mg at bedtime"
            }
            return;                                                                // "1 tab daily, 1 tab at bedtime"
        }
        ExactAmount sum = rest.stream().map(dose -> dose.dose.max().times(dose.schedule.times()))
                .reduce(ExactAmount.ZERO, ExactAmount::plus);
        ExactAmount daily = whole.dose.max().times(whole.schedule.times());
        if (otherMeasure) {
            // "1 tab BID (20 mg daily)": 20 mg in a day, if the tablet holds 10 mg
            boolean ofDay = unit.isStrength() && rest.getFirst().link == Link.BRACKET && times == 1
                    && whole.schedule.times() > 1 && rest.getFirst().schedule.moments().isEmpty();
            if (rest.size() > 1 || ofDay) {
                joinMeasures(step, sum, daily);
            }
            return;
        }
        if (whole.site != null && whole.site.places() > 1
                && rest.stream().anyMatch(dose -> dose.site != null || dose.wholeDose)) {
            // An explicit amount per eye cannot also be the total for both eyes.
            if (!sameDailyAllocation(whole, rest)) {
                doubts.accept(SigDoubt.TOTAL_DIFFERS);
                return;
            }
            rest.clear();
        } else if (sum.sameValue(daily) || sum.sameValue(daily.times(places(whole)))) {
            rest.clear();
        } else {
            doubts.accept(SigDoubt.TIMES_DIFFER);
        }
    }

    private static int places(StepDraft.TimedDose dose) {
        return dose.wholeDose || dose.site == null ? 1 : Math.max(1, dose.site.places());
    }

    /** For example, one drop per eye twice daily is two drops shared in the morning and two at bedtime. */
    private static boolean sameDailyAllocation(StepDraft.TimedDose whole, List<StepDraft.TimedDose> rest) {
        ExactAmount min = ExactAmount.ZERO;
        ExactAmount max = ExactAmount.ZERO;
        for (StepDraft.TimedDose dose : rest) {
            int sites = dose.site == null && !dose.wholeDose ? places(whole) : places(dose);
            min = min.plus(dose.dose.min().times(sites).times(dose.schedule.times()));
            max = max.plus(dose.dose.max().times(sites).times(dose.schedule.times()));
        }
        return min.sameValue(whole.dose.min().times(places(whole)).times(whole.schedule.times()))
                && max.sameValue(whole.dose.max().times(places(whole)).times(whole.schedule.times()));
    }

    /**
     * Gives the count of units in a day the amount of drug in a day as its strength, so that the product's strength
     * decides whether the two agree.
     */
    private static void joinMeasures(StepDraft step, ExactAmount sum, ExactAmount daily) {
        StepDraft.TimedDose whole = step.doses.getFirst();
        List<StepDraft.TimedDose> rest = step.doses.subList(1, step.doses.size());
        Dose first = rest.getFirst().dose;
        if (whole.dose.strength() != null || rest.stream().anyMatch(dose -> dose.dose.strength() != null)
                || sum.isZero()) {
            return;
        }
        if (first.unit().isStrength()) {
            // "2 tabs daily (50 mg in the morning and 50 mg at bedtime)", "1 tab daily split into 50 mg in the morning"
            int occasions = rest.stream().mapToInt(dose -> dose.schedule.times()).sum();
            boolean explained = rest.size() > 1 && rest.getFirst().link == Link.BRACKET || whole.wholeDose
                    || daily.sameValue(ExactAmount.of(occasions));
            whole.dose = whole.dose.withStrength(sum.dividedBy(ExactAmount.of(whole.schedule.times())), first.unit(),
                    explained ? Dose.Scope.TOTAL : Dose.Scope.RESTATED);
            rest.clear();
            return;
        }
        for (StepDraft.TimedDose dose : rest) {
            dose.dose = dose.dose.withStrength(daily.times(dose.dose.max()).dividedBy(sum), whole.dose.unit(),
                    Dose.Scope.TOTAL);
        }
        rest.getFirst().link = whole.link;
        if (whole.site != null) {
            rest.forEach(dose -> dose.site = whole.site);
        }
        step.doses.removeFirst();
    }

    /** What the place of a dose says about an earlier one. */
    private enum Place {
        /** It is the same, or the later dose names none. */
        SAME,
        /** Only the later dose names it: {@code 1 drop BID (1 drop each eye)}. */
        ADDED,
        /** Both doses can be given, as for the left and the right eye. */
        APART,
        /** One is a part of the other: {@code OU} and {@code OD}. */
        OVERLAPPING
    }

    private static Place placeOf(StepDraft.TimedDose first, StepDraft.TimedDose dose) {
        if (dose.site == null || first.site != null && first.site.isSamePlaces(dose.site)) {
            return Place.SAME;
        }
        if (first.site == null) {
            return Place.ADDED;
        }
        return first.site.isPartOf(dose.site) ? Place.OVERLAPPING : Place.APART;
    }

    private static boolean isAtNamedTimes(StepDraft.TimedDose dose, List<StepDraft.TimedDose> rest) {
        if (dose.dose == null || dose.schedule == null) {
            return false;
        }
        return dose.schedule.isMoments() || rest.size() == 1 && dose.link == Link.BRACKET
                && dose.schedule.isDailyRate();
    }

    private static boolean isOneWithoutUnit(StepDraft.TimedDose dose) {
        return dose.dose.unit() == DoseUnit.UNSTATED && dose.dose.isFixed()
                && dose.dose.max().sameValue(ExactAmount.ONE);
    }

    // ---- one dose in two wordings

    /**
     * {@code 1 tab BID (500 mg)}, {@code 100/50 mg daily (1 tablet once daily)}: the second
     * wording completes the first.
     */
    private static void joinOtherWordings(StepDraft step, Consumer<SigDoubt> doubts) {
        StepDraft.TimedDose before = null;
        for (Iterator<StepDraft.TimedDose> doses = step.doses.iterator(); doses.hasNext();) {
            StepDraft.TimedDose dose = doses.next();
            // "1 tab daily, 50 mg in the morning and 50 mg in the evening": the 50 mg are a part of the tablet.
            boolean part = step.doses.size() > 2 && before != null && before.schedule != null
                    && before.schedule.isRate() && dose.schedule != null && dose.schedule.isMoments();
            if (before != null && !part && isOtherWording(before, dose, doubts)) {
                doses.remove();
            } else {
                before = dose;
            }
        }
    }

    /** Whether a dose says the one before it again. The dose before it then gets what the second wording adds. */
    private static boolean isOtherWording(StepDraft.TimedDose before, StepDraft.TimedDose dose,
            Consumer<SigDoubt> doubts) {
        boolean complete = before.dose != null && dose.dose != null && before.schedule != null;
        if (!complete || dose.link == Link.AND || dose.link == Link.OR
                || !isSameSchedule(before.schedule, dose.schedule)) {
            return false;
        }
        // "15 mg BID and on Fridays 15 mg": the weekday may introduce the second dose.
        // Only parentheses clearly mark an unscheduled amount here as a restatement.
        if (dose.schedule == null && !before.schedule.weekdays().isEmpty() && dose.link != Link.BRACKET) {
            doubts.accept(SigDoubt.SCHEDULES_DIFFER);
            return false;
        }
        if (before.dose.unit().isStrength() != dose.dose.unit().isStrength()) {
            return joinsStrength(before, dose.dose, isOneWithoutUnit(dose) ? Link.BRACKET : dose.link);
        }
        // "120 mg daily as 2 x 60 mg"
        boolean sameStrength = dose.schedule == null && dose.dose.unit().isStrength()
                && isSameAmount(before.dose, dose.dose);
        if (sameStrength) {
            return true;
        }
        if (dose.link != Link.BRACKET || before.dose.unit() != dose.dose.unit()) {
            return false;
        }
        if (isSameAmount(before.dose, dose.dose)) {
            sayAgain(before, dose, doubts);
            return true;
        }
        // "2 sprays daily (1 spray in each nostril)": the smaller amount goes into each place.
        boolean shared = before.site == null && dose.site != null && dose.site.places() > 0
                && dose.dose.max().times(dose.site.places()).sameValue(before.dose.max());
        if (shared) {
            before.dose = dose.dose;
            before.site = dose.site;
        }
        return shared;
    }

    /** The dose before gets the place of the same dose in other words, and a doubt when it has another one. */
    private static void sayAgain(StepDraft.TimedDose before, StepDraft.TimedDose dose, Consumer<SigDoubt> doubts) {
        switch (placeOf(before, dose)) {
            case ADDED -> {
                before.site = dose.site;
                before.wholeDose |= dose.wholeDose;
            }
            case APART, OVERLAPPING -> {
                doubts.accept(SigDoubt.SITES_DIFFER);
                return;
            }
            default -> {
                // Same or compatible site: keep the existing site without adding a doubt.
            }
        }
        if ((dose.site != null || dose.wholeDose) && places(before) != places(dose)) {
            doubts.accept(SigDoubt.TOTAL_DIFFERS);
        }
    }

    private static boolean isSameSchedule(Schedule first, Schedule second) {
        Schedule both = second == null ? first : ScheduleCombiner.with(first, second);
        return both != null && both.sameRate(first) && (second == null || both.sameRate(second));
    }

    private static boolean joinsStrength(StepDraft.TimedDose before, Dose second, Link link) {
        boolean strengthFirst = before.dose.unit().isStrength();
        if (strengthFirst && link != Link.BRACKET && link != Link.NONE) {
            return false;                                                          // "500 mg BID, 14 caps"
        }
        Dose count = strengthFirst ? second : before.dose;
        Dose strength = strengthFirst ? before.dose : second;
        if (count.strength() != null || !strength.awaitsCount() || !strength.isFixed() && count.isFixed()) {
            return false;
        }
        // "50 mg BID (half a tablet)" is 50 mg in all; "1 tab BID (500 mg)" may name the tablet or the dose.
        before.dose = count.withStrengthOf(strength, strengthFirst ? Dose.Scope.TOTAL : Dose.Scope.UNSAID);
        return true;
    }

    // ---- two doses side by side

    private static void dropRepeatedDoses(StepDraft step, Consumer<SigDoubt> doubts) {
        List<StepDraft.TimedDose> kept = new ArrayList<>();
        for (StepDraft.TimedDose dose : step.doses) {
            if (kept.stream().anyMatch(before -> isRepeated(before, dose, doubts))) {
                continue;
            }
            boolean unrelated = dose.link == Link.NONE || dose.link == Link.BRACKET || dose.link == Link.STOP;
            if (!kept.isEmpty() && unrelated
                    && !kept.stream().allMatch(before -> isAtAnotherTime(before, dose)
                            || isOnTheOtherSide(before, dose))) {
                doubts.accept(SigDoubt.TWO_DOSES);                                 // nothing says how they relate
            }
            kept.add(dose);
        }
        step.doses.clear();
        step.doses.addAll(kept);
    }

    /** {@code 1 tab at bedtime. Take 2 tabs in the morning}, {@code 1 tab on Monday; 2 tabs on all other days}. */
    private static boolean isAtAnotherTime(StepDraft.TimedDose before, StepDraft.TimedDose dose) {
        Schedule first = before.schedule;
        Schedule second = dose.schedule;
        if (first == null || second == null) {
            return false;
        }
        return first.isMoments() && second.isMoments() && Collections.disjoint(first.moments(), second.moments())
                || !first.weekdays().isEmpty() && !second.weekdays().isEmpty()
                && Collections.disjoint(first.weekdays(), second.weekdays());
    }

    /** {@code 1 drop in the left eye BID. 1 drop in the right eye daily}. */
    private static boolean isOnTheOtherSide(StepDraft.TimedDose before, StepDraft.TimedDose dose) {
        return before.site != null && dose.site != null && before.site.isOtherSideOf(dose.site);
    }

    /** Whether a dose repeats an earlier one. Two that differ are checked for an overlap. */
    private static boolean isRepeated(StepDraft.TimedDose before, StepDraft.TimedDose dose, Consumer<SigDoubt> doubts) {
        boolean complete = before.dose != null && dose.dose != null && before.schedule != null && dose.schedule != null;
        Place place = placeOf(before, dose);
        if (!complete || place == Place.APART) {
            return false;
        }
        boolean sameDose = isSameAmount(before.dose, dose.dose);
        boolean sameSchedule = before.schedule.sameRate(dose.schedule)
                && before.schedule.moments().equals(dose.schedule.moments())
                && before.schedule.weekdays().equals(dose.schedule.weekdays());
        if (place == Place.OVERLAPPING) {
            if (sameSchedule) {
                doubts.accept(SigDoubt.SITES_DIFFER);                              // "1 drop OU and 1 drop OD BID"
            }
            return false;
        }
        if (sameDose && sameSchedule) {
            // "1 drop left eye BID and 1 drop left eye BID"
            if (dose.link == Link.AND) {
                doubts.accept(before.site == null ? SigDoubt.TWO_DOSES : SigDoubt.SITES_DIFFER);
            } else {
                sayAgain(before, dose, doubts);                                    // "1 drop BID. 1 drop each eye BID"
            }
            return true;
        }
        SigDoubt overlap = overlap(before.schedule, dose.schedule, dose.link,
                sameDose || isSameCount(before.dose, dose.dose));
        if (overlap != null) {
            doubts.accept(overlap);
        }
        return false;
    }

    /** {@code 1 tab BID, one at bedtime}. */
    private static boolean isSameCount(Dose first, Dose second) {
        boolean counts = first.unit() == second.unit()
                || first.unit().isCounted() && second.unit() == DoseUnit.UNSTATED;
        return counts && first.max().sameValue(second.max()) && first.min().sameValue(second.min());
    }

    private static boolean isSameAmount(Dose first, Dose second) {
        Dose.Strength strength = first.strength();
        if (first.isNamedBy(second) || second.isNamedBy(first)) {
            return true;                                                           // "49 mg BID (49/51 mg)"
        }
        if (first.sameAmount(second)) {
            // "23.75/95 mg one capsule and 61.25/245 mg one capsule" are two products.
            return strength == null || second.strength() == null || strength.unit() != second.strength().unit()
                    || strength.amount().sameValue(second.strength().amount());
        }
        return strength != null && strength.unit() == second.unit() && second.isFixed()
                && strength.amount().sameValue(second.max());
    }

    /** Why two doses with these schedules cannot simply be added, or {@code null} when they can. */
    private static SigDoubt overlap(Schedule first, Schedule second, Link link, boolean sameDose) {
        if (first.sharesDaysWith(second) || second.sharesDaysWith(first)) {
            return null;                                                        // "6 days a week and 2 tabs on Sundays"
        }
        if (first.isRate() && second.isRate()) {
            return SigDoubt.TWO_SCHEDULES;
        }
        if (first.isMoments() && second.isMoments()) {
            boolean twice = !Collections.disjoint(first.moments(), second.moments())
                    || sameDose && link != Link.AND && ScheduleCombiner.namesTimesOf(first, second);
            return twice ? SigDoubt.SAME_TIME_TWICE : null;
        }
        if (first.isDayPattern() && second.isDayPattern()) {
            Set<DayOfWeek> days = first.weekdays();
            boolean otherTimes = days.equals(second.weekdays()) && first.isAtOtherTimesThan(second);
            boolean unclear = days.isEmpty() || second.weekdays().isEmpty()
                    || !Collections.disjoint(days, second.weekdays()) && !otherTimes;
            return unclear ? SigDoubt.SAME_DAY_TWICE : null;
        }
        boolean everyDay = first.days() == 1 && second.days() == 1;
        if (everyDay && sameDose && link != Link.AND && first.isMoments() != second.isMoments()) {
            return SigDoubt.TWO_SCHEDULES;                                         // "1 tab BID, 1 tab at bedtime"
        }
        boolean onceDaily = first.isRate() && first.times() == 1 || second.isRate() && second.times() == 1;
        boolean differentDays = first.isDayPattern() || second.isDayPattern();
        // "1 tab BID and 2 tabs at bedtime" are two doses; "1 tab daily, 2 tabs at bedtime" may be one.
        return differentDays || !everyDay && (first.isRate() || second.isRate()) || onceDaily && link != Link.AND
                ? SigDoubt.TWO_SCHEDULES : null;
    }
}
