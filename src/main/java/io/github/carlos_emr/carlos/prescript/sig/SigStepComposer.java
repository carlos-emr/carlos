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
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;

/**
 * Puts the phrases of a direction together: which schedule, place and length belong to which dose,
 * and where one step ends and the next begins.
 *
 * <p>The phrases are taken in written order. A dose opens a new step after {@code then} and after a
 * step that already has its length; a schedule belongs to the dose before it. Two statements about
 * one dose have to agree. Where they do not, the reading keeps the first and gets a {@link SigDoubt}.
 *
 * @since 2026-12-22
 */
final class SigStepComposer {

    /** Treatment that comes back after three weeks or more is prescribed one cycle at a time. */
    private static final int SHORTEST_CYCLE = 21;

    private final List<StepDraft> steps = new ArrayList<>();
    private final List<Doubtful> doubts = new ArrayList<>();
    private final List<Maximum> maxima = new ArrayList<>();

    private StepDraft step = new StepDraft();
    /** The dose that schedules and places belong to now. It joins its step when its amount is read. */
    private StepDraft.TimedDose current = new StepDraft.TimedDose();
    /** What stands before the phrase being read. */
    private Link link = Link.NONE;
    /** A verb such as {@code take} stands before the phrase being read. */
    private boolean afterVerb;
    private SigPhrase before;
    private SigPhrase next;
    /** The phrases after the one being read. */
    private List<SigPhrase> following = List.of();
    /** The step names a schedule after its length: {@code x 7 days, at bedtime}. */
    private boolean scheduledAgain;
    /** The step was opened by a header such as {@code Days 2-5:}, so its length is known from the start. */
    private boolean underHeader;

    private SigPhrase.Method method = SigPhrase.Method.NONE;
    private final List<String> routes = new ArrayList<>();
    private boolean onBody;
    private boolean asNeeded;
    /** A condition decides whether the dose is taken. */
    private boolean onCondition;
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
    /** The amount that follows is for all places together: {@code a total of}. */
    private boolean totalAhead;
    /** The place of the dose that follows: the second eye in {@code R eye 1 gtt BID, L eye 1 gtt HS}. */
    private Site placeAhead;
    /** The last step got its schedule after its length, so it may be that of all steps. */
    private boolean scheduledAtTheEnd;
    private final List<Site> excludedSites = new ArrayList<>();

    /** The length in {@code x 21 days q28d}: one course, unless more is written. */
    private Course repeatedCourse;

    private SigStepComposer() {
        steps.add(step);
    }

    /**
     * Puts phrases together.
     *
     * @param phrases List of SigPhrase the phrases in written order
     * @return SigReading what they say
     */
    static SigReading compose(List<SigPhrase> phrases) {
        SigStepComposer composer = new SigStepComposer();
        for (int i = 0; i < phrases.size(); i++) {
            composer.following = phrases.subList(i + 1, phrases.size());
            composer.next = composer.following.isEmpty() ? null : composer.following.getFirst();
            composer.add(phrases.get(i));
        }
        return composer.finish();
    }

    private void add(SigPhrase phrase) {
        switch (phrase) {
            case SigPhrase.Joint joint -> {
                link = link.and(joint.link());
                return;
            }
            // "and take 2 tabs": still "and"
            case SigPhrase.Method verb -> {
                // "1 tab BID x 7 days. Use 2 puffs before exercise": the verb of another dose
                boolean ofNextDose = current.dose != null && current.schedule != null && next instanceof Dose;
                if (before instanceof Dose size && current.isUntimed() && size.isPackFor(verb.verb())) {
                    doubt(SigDoubt.PACKAGE_SIZE);                                  // "30 g. Apply BID"
                }
                method = method == SigPhrase.Method.NONE && !ofNextDose ? verb : method;
                afterVerb = true;
                return;
            }
            case SigPhrase.StartDay start -> {
                if (step.startDay != null && step.startDay != start.day() || link == Link.THEN) {
                    doubt(SigDoubt.CALENDAR_UNRESOLVED);
                }
                step.startDay = start.day();
                return;
            }
            case SigPhrase.Divided _ -> {
                current.divided = true;
                return;
            }
            case SigPhrase.SingleDose single -> {
                current.single = true;
                current.loading = single.loading();
                return;
            }
            case SigPhrase.ExcludedSite excluded -> {
                excludedSites.add(excluded.site());
                return;
            }
            case SigPhrase.WholeDose whole -> {
                totalAhead = whole.ofNext() && current.dose != null;
                current.wholeDose |= !totalAhead && step.total == null;
                return;
            }
            case SigPhrase.OnBody _ -> {
                onBody = true;
                return;
            }
            case SigPhrase.ForSleep _ -> {
                current.forSleep = true;
                return;
            }
            case Dose dose -> add(dose);
            case Schedule schedule -> {
                if (isRateOfNextTime(schedule)) {
                    return;
                }
                add(schedule);
            }
            case Site site -> add(site);
            case Course course -> add(course);
            case Doubtful doubtful -> doubts.add(doubtful);
            case SigPhrase.DayHeader header -> open(header);
            case SigPhrase.Route way -> routes.add(way.code());
            case SigPhrase.DoseCount count -> {
                dated |= count.dated();
                addDoseCount(count.count());
            }
            case SigPhrase.AsNeeded needed -> {
                asNeeded = true;
                if (needed.besides() && next instanceof Schedule) {
                    return;                                                        // "BID and if needed at bedtime"
                }
                if (needed.besides()) {
                    doubt(SigDoubt.MAY_REPEAT);
                }
            }
            case SigPhrase.OnCondition _ -> {
                onCondition = true;
                onOccasion |= current.isUntimed();
            }
            case SigPhrase.OnOccasion _ -> onOccasion |= current.isUntimed();
            case Maximum maximum -> maxima.add(maximum);
            case SigPhrase.Dispensed count -> {
                if (count.beside() && step.counted == null) {
                    step.counted = count;
                } else {
                    addDispensed(count);
                }
            }
            case SigPhrase.Supply handedOut -> {
                supply = handedOut.course();
                return;
            }
            case SigPhrase.RepeatedCourse repeated -> repeatedCourse = repeated.course();
            case SigPhrase.Cycles count -> addCycles(count.count());
            case SigPhrase.DaysOff off -> {
                boolean last = following.stream().allMatch(SigPhrase.Joint.class::isInstance);
                // "daily x 21 days, 7 days off": one course, and nothing says that it is taken again
                daysOff += last && before instanceof Course ? 0 : off.days();
            }
            case SigPhrase.Again repeat -> addAgain(repeat);
            case SigPhrase.WithMeals meals -> current.meals = meals;
            case SigPhrase.StepDown reduction -> {
                stepDown = reduction;
                reduced = step;
            }
            case SigPhrase.WakingHours _ -> {
                wakingHours = true;
                current.daytime |= before instanceof Dose;
            }
            case SigPhrase.Stop _ -> {
                // "then stop" adds nothing: a step without a length is missing one either way.
            }
        }
        link = Link.NONE;
        afterVerb = false;
        before = phrase;
    }

    // ---- doses

    private void add(Dose stated) {
        if (stated.reversed() && !stated.isPairOrRange()) {
            doubt(SigDoubt.REVERSED_RANGE);
        }
        Dose known = current.dose;
        if (known != null && isAmountForAllPlaces(known, stated)) {
            return;
        }
        // "1 tab for sleep (5 mg)"
        boolean untimed = current.isUntimed() || current.forSleep && current.schedule == null && link == Link.BRACKET;
        if (known == null) {
            if (maySayTotal(stated)) {
                doubt(SigDoubt.NUMBER_UNCLEAR);
                return;                                                            // "BID x 2 weeks, 60 mL": the bottle
            }
            if (current.schedule != null && link == Link.STOP
                    && beforeNextDose(Schedule.class) instanceof Schedule later
                    && !current.schedule.namesTimesOf(later)) {
                doubt(SigDoubt.TIMES_UNCLEAR);                                     // "30 min before breakfast. 2 tabs QHS"
            }
            current.dose = stated;
            step.doses.add(current);
        } else if (link == Link.OR) {
            doubt(SigDoubt.ALTERNATIVE_DOSE);
            if (step.isComplete()) {                                               // "... or 1 tab TID x 5 days"
                openStep();
                step.opening = Link.OR;
                addTo(step, stated, Link.NONE);
            }
        } else if (link == Link.BRACKET && current.schedule != null && known.unit().isCounted()
                && stated.unit().isStrength() && !(next instanceof Schedule)) {
            current.dose = together(known, stated);                                // "1 tab in the morning (50 mg)"
        } else if (link == Link.BRACKET && current.schedule != null) {
            addTo(step, stated, Link.BRACKET);
        } else if (link == Link.THEN && beforeNextDose(Schedule.class) instanceof Schedule later
                && isLaterThatDay(later)) {
            addTo(step, stated, Link.AND);
        } else if (link == Link.THEN) {
            openStep();
            addTo(step, stated, Link.NONE);
        } else if (untimed && current.site == null
                && (underHeader || !step.isComplete() || link == Link.BRACKET
                || link == Link.COMMA && known.unit().isCounted() && stated.unit().isStrength())) {
            current.dose = together(known, stated);                                // "1 tab x 5 days (500 mg)"
        } else if (step.isComplete() && !underHeader) {
            Link opening = link;
            openStep();
            step.opening = opening;
            addTo(step, stated, Link.NONE);
        } else {
            addTo(step, stated, link);
        }
    }

    /**
     * {@code Apply BID x 28 days, 60 g}, {@code BID x 7 days, 14 tabs}: an amount after the schedule and its length may
     * be what is handed out. {@code TID x 10 days, 500 mg} and {@code BID x 7 days, 1 tab} can only be the dose.
     */
    private boolean maySayTotal(Dose stated) {
        boolean late = current.schedule != null && step.course != null && !afterVerb && !underHeader
                && !(beforeNextDose(Schedule.class) instanceof Schedule);
        if (!late) {
            return false;
        }
        boolean bulk = (stated.unit() == DoseUnit.GRAM || stated.unit() == DoseUnit.MILLILITRE)
                && stated.max().isAbove(ExactAmount.of(2));
        ExactAmount times = step.course.administrations(current.schedule, step.startDay);
        return bulk || stated.unit().isCounted() && times != null && !times.isAbove(stated.max());
    }

    /**
     * {@code 2 drops total, 1 drop each eye} and {@code 1 drop each eye, 2 drops total}: the amount for all places is
     * checked against the amount for each. {@code 2 drops each eye, 2 drops OU} says the same dose again.
     */
    private boolean isAmountForAllPlaces(Dose known, Dose stated) {
        boolean ofAll = totalAhead || next instanceof SigPhrase.WholeDose && current.site != null;
        totalAhead = false;
        if (!known.unit().isCounted()) {
            return false;
        }
        if (isShareOf(known, stated)) {
            step.total = known;
            current.wholeDose = false;
            current.dose = Dose.of(stated.min(), stated.max(), known.unit(), stated.reversed());
            return true;
        }
        if (!current.isUntimed() || known.unit() != stated.unit()) {
            return false;
        }
        if (current.wholeDose && current.site == null) {
            step.total = known;
            current.wholeDose = false;
            current.dose = stated;
            return true;
        }
        if (ofAll) {
            boolean same = step.total == null || step.total.sameAmount(stated);
            step.total = same ? stated : step.total;
            if (!same) {
                doubt(SigDoubt.TOTAL_DIFFERS);
            }
            return true;
        }
        if (step.total != null && link != Link.AND && next instanceof Schedule
                && (stated.sameAmount(step.total) || stated.sameAmount(known))) {
            return true;                                                           // "2 drops total, 1 each eye, 2 BID"
        }
        return current.site != null && link != Link.AND && link != Link.THEN && step.course == null
                && known.sameAmount(stated) && next instanceof Site again && again.isSamePlaces(current.site);
    }

    /**
     * {@code 2 drops (1 per eye)}, {@code 2 drops, one in each eye}: the second amount is what
     * each place gets of the first.
     */
    private boolean isShareOf(Dose known, Dose stated) {
        boolean unit = stated.unit() == DoseUnit.UNSTATED || stated.unit() == known.unit();
        // "2 drops BID, 1 in each eye", but not "2 drops BID, 1 in each eye at bedtime".
        boolean timed = following.size() > 1 && following.get(1) instanceof Schedule;
        boolean restated = (link == Link.COMMA || link == Link.STOP) && !timed;
        boolean beside = link == Link.BRACKET || current.isUntimed() && link != Link.AND && link != Link.OR
                && link != Link.THEN || restated;
        if (!unit || !beside || !(next instanceof Site each) || each.places() < 2) {
            return false;
        }
        boolean samePlace = current.site == null || current.site.isSamePlaces(each)
                && (link == Link.BRACKET || each.side() == Site.Side.EACH);
        return samePlace && stated.max().times(each.places()).sameValue(known.max())
                && stated.min().times(each.places()).sameValue(known.min());
    }

    /**
     * {@code 1 tab in the morning then 2 tabs at bedtime x 7 days}: without a length of its own, a dose at one time of
     * day and a dose at a later one are both taken every day.
     */
    private boolean isLaterThatDay(Schedule stated) {
        Schedule known = current.schedule;
        boolean open = step.course == null && step.doseCount == 0 && !underHeader && current.dose != null;
        return open && known != null && known.isMoments() && stated.isMoments() && known.isEarlierInTheDay(stated);
    }

    private void addTo(StepDraft target, Dose dose, Link connection) {
        current = new StepDraft.TimedDose();
        current.dose = dose;
        current.link = connection;
        current.site = placeAhead;
        placeAhead = null;
        target.doses.add(current);
    }

    private void keepScheduleWithoutDose() {
        if (current.dose == null && current.schedule != null && step.doses.isEmpty()) {
            step.doses.add(current);
        }
    }

    private void openStep() {
        scheduledAgain = false;
        step = new StepDraft();
        steps.add(step);
    }

    /** Two amounts before any schedule: {@code 500 mg, 2 tabs BID} is one dose said twice. */
    private Dose together(Dose first, Dose second) {
        boolean strengthFirst = first.unit().isStrength();
        if (strengthFirst && second.unit() == DoseUnit.UNSTATED && !afterVerb) {   // "10 mg, 1 BID"
            doubt(SigDoubt.UNIT_MISSING);
            return first;
        }
        if (first.holdsAsMuchAs(second)) {
            return first.strength() == null ? second : first;                      // "1000 mg PO (2 x 500 mg)"
        }
        if (second.isSplitOf(first) || first.isSplitOf(second)) {
            return second.isSplitOf(first) ? first : second;                       // "100 mg, (49/51 mg)"
        }
        if (second.isNamedBy(first) || first.isNamedBy(second)) {
            return second.isNamedBy(first) ? second : first;                       // "49 mg (49/51 mg)"
        }
        if (!first.awaitsCount() && first.strength() != null || strengthFirst == second.unit().isStrength()) {
            doubt(SigDoubt.TWO_AMOUNTS);
            return first;
        }
        Dose count = strengthFirst ? second : first;
        Dose strength = strengthFirst ? first : second;
        if (strength.unit() == DoseUnit.GRAM && count.unit() == DoseUnit.PUMP) {
            doubt(SigDoubt.TWO_AMOUNTS);                                           // "Apply 15 g (2 pumps BID)"
            return first;
        }
        boolean whole = strengthFirst && link == Link.BRACKET;                     // "500 mg (1 BID)"
        return count.withStrengthOf(strength, whole ? Dose.Scope.TOTAL : Dose.Scope.UNSAID);
    }

    // ---- schedules

    private void add(Schedule stated) {
        if (stated.doubt() != null) {
            doubt(stated.doubt());
        }
        if (areDaysOfAllDoses(stated)) {
            step.doses.forEach(dose -> dose.schedule = dose.schedule.with(stated));
            return;
        }
        Schedule known = current.schedule;
        scheduledAgain |= known != null && step.course != null && !underHeader && !saysTimesOf(known, stated);
        if (isScheduleOfNextStep(stated)) {
            if (!known.isMoments() && stated.moments().size() > 1 && link != Link.THEN) {
                doubt(SigDoubt.TIMES_DIFFER);                                      // "TID x 7 days, at 8 am and 8 pm"
            } else {
                repeatDose(stated);
            }
            return;
        }
        if (known != null && link == Link.OR && known.isOnceADayAtANamedTime() && stated.isOnceADayAtANamedTime()) {
            current.schedule = Schedule.rate(1, 1);                                // "in the morning or at bedtime"
            return;
        }
        if (known != null && isTimeWithoutDose(known, stated)) {
            doubt(SigDoubt.TIMES_UNCLEAR);
            return;
        }
        Schedule often = known == null ? null : known.often();
        boolean timed = often != null && (often.isMoments() || often.isOnceADayAtANamedTime());
        if (timed && stated.isMoments() && isDecidedByTimes(often, stated)
                || isDailyCount(stated) || isPeriodOfCourse(stated)) {
            return;
        }
        boolean several = known != null && known.isMoments() && known.times() > 1;  // "am, noon or hs"
        if (known != null && link == Link.OR && (several || known.with(stated) == null)) {
            doubt(SigDoubt.ALTERNATIVE_SCHEDULE);
            return;
        }
        if (known == null && link == Link.OR && before instanceof Dose) {
            doubt(SigDoubt.ALTERNATIVE_DOSE);                                      // "1 or BID": something is missing
        }
        boolean besides = before instanceof SigPhrase.AsNeeded || before instanceof SigPhrase.OnOccasion
                || before instanceof Dose && !afterVerb;
        // "1 tab prn and at bedtime", "before exercise and at bedtime", "1 tab prn or BID"
        if (known == null && (link == Link.AND && besides || link == Link.OR && before instanceof SigPhrase.AsNeeded)) {
            doubt(SigDoubt.MAY_REPEAT);
        }
        Schedule schedule = stated.basis() == Schedule.Basis.OTHER_DAYS ? remainingDays(stated) : stated;
        if (addsBedtimeToMeals(schedule) || addsTimeOfDay(known, schedule)) {
            return;
        }
        if (known == null) {
            if (dated) {
                doubt(SigDoubt.LAST_STEP_OPEN);                                    // "at 0, 2 and 6 weeks, then every 8 weeks"
            } else if (step.doseCount > 0 && current.dose != null && link == Link.THEN) {
                repeatDose(schedule);                                              // "x 3 doses, then daily x 7 days"
                return;
            }
            current.schedule = schedule;
            scheduledAtTheEnd = step.course != null && steps.size() > 1;
        } else {
            combine(known, schedule);
        }
    }

    /**
     * {@code AM 1 tab, PM x 30 days}: the times stand in front of the doses, and the dose of the second time is
     * missing. {@code Every morning 1 tab and at bedtime} is one dose taken at both times.
     */
    private boolean isTimeWithoutDose(Schedule known, Schedule stated) {
        return link == Link.COMMA && before instanceof Dose && known.isMoments() && stated.isMoments()
                && !(known.times() == 1 && known.namesTimesOf(stated));
    }

    /**
     * {@code once daily in the morning and once daily at night}: each time has a rate of its own, which adds nothing.
     */
    private boolean isRateOfNextTime(Schedule stated) {
        Schedule known = current.schedule;
        boolean named = known != null && (known.isMoments() || known.isOnceADayAtANamedTime());
        boolean ofNext = named && (link == Link.AND || link == Link.COMMA) && stated.sameRate(Schedule.rate(1, 1))
                && stated.moments().isEmpty() && next instanceof Schedule time && time.isMoments() && time.times() == 1
                && !known.namesTimesOf(time);
        if (ofNext) {
            current.schedule = known.atItsTime();
        }
        return ofNext;
    }

    /**
     * {@code 1 tab BID x 7 days, at bedtime x 7 days}: after a complete step, another number of doses a day with a
     * length of its own is the next step.
     */
    private boolean isScheduleOfNextStep(Schedule stated) {
        Schedule known = current.schedule;
        boolean ended = step.course != null && step.onlyDose() != null && known != null && !underHeader;
        if (!ended || link == Link.OR || link == Link.BRACKET || stated.isOnce()
                || beforeNextDose(Course.class) == null) {
            return false;
        }
        if (stated.days() != 1 || known.days() != 1) {
            // "nightly x 4 weeks, every other night x 4 weeks"; "x 7 days, every 2 weeks x 8 weeks" may be a cycle
            return link != Link.NONE && !known.sameRate(stated)
                    && !ExactAmount.of(stated.days()).isAbove(step.course.days());
        }
        // "in the morning and in the evening": the second of the listed times
        boolean listed = stated.isMoments() && before instanceof Schedule last && last.isMoments();
        return !listed && !(stated.isMoments() ? listsTimesOf(known, stated) : known.sameRate(stated));
    }

    /** {@code 1 tab at breakfast, 1 at lunch, Mon-Fri only}: the days are those of every dose before the comma. */
    private boolean areDaysOfAllDoses(Schedule stated) {
        return link == Link.COMMA && !stated.weekdays().isEmpty() && step.doses.size() > 1
                && step.doses.stream().allMatch(dose -> dose.schedule != null && dose.schedule.isMoments());
    }

    /** {@code TID x 7 days, at 8 am, 2 pm and 8 pm}, {@code QPM x 7 days, at night}: nothing new is said. */
    private boolean saysTimesOf(Schedule known, Schedule stated) {
        return stated.isMoments() && (known.isMoments() ? known.namesTimesOf(stated)
                : known.isDailyRate() && known.times() > 1 && listsTimesOf(known, stated));
    }

    /**
     * {@code TID x 28 days before breakfast, lunch and dinner}: the times listed from here on are the times of the
     * schedule before the length.
     */
    private boolean listsTimesOf(Schedule known, Schedule stated) {
        Set<DayMoment> listed = stated.moments();
        for (SigPhrase phrase : following) {
            if (phrase instanceof Schedule more && more.isMoments()) {
                listed = Schedule.union(listed, more.moments());
            } else if (!(phrase instanceof SigPhrase.Joint)) {
                break;
            }
            if (listed == null) {
                return false;
            }
        }
        Set<DayMoment> all = Schedule.union(known.moments(), listed);
        boolean complete = known.moments().size() == known.times();
        if (complete && known.times() == 1 && listed.size() == 1) {
            // "nightly x 7 days, with supper x 7 days"
            return known.namesTimesOf(stated);
        }
        return all != null && all.size() == known.times() && (!complete || listed.size() == known.times());
    }

    /**
     * {@code x 14 days q3w}, {@code on days 1 to 5, monthly}: a length and then the longer period that it is repeated
     * in are one cycle. After a comma it may also be the next step.
     */
    private boolean isPeriodOfCourse(Schedule stated) {
        boolean longer = step.course != null && !underHeader && link != Link.THEN && link != Link.OR
                && current.dose != null && stated.isEveryFewDays()
                && ExactAmount.of(stated.days()).isAbove(step.course.days());
        if (!longer) {
            return false;
        }
        int on = step.course.days().wholeValue();
        Schedule days = link == Link.NONE && on > 0 ? Schedule.daysOf(on, stated.days()) : null;
        Schedule both = days == null || current.schedule == null ? days : current.schedule.with(days);
        if (both == null) {
            doubt(SigDoubt.DAYS_OF_A_PERIOD);
            return true;
        }
        current.schedule = both;
        repeatedCourse = step.course.eachDay() ? null : step.course;
        step.course = null;
        return true;
    }

    /** Two schedules for one dose: they say the same, complete each other, open a new step, or differ. */
    private void combine(Schedule known, Schedule stated) {
        Schedule both = known.with(stated);
        boolean ended = step.isComplete() && current.dose != null;
        if (link == Link.THEN && (current.dose != null || step.course != null) && !isLaterThatDay(stated)) {
            // "daily x 5 days then daily prn x 5 days" goes on, "BID x 7 days then BID x 7 days" may be a slip
            boolean goesOn = beforeNextDose(Course.class) != null && beforeNextDose(SigPhrase.AsNeeded.class) != null;
            if (step.course != null && known.sameRate(stated) && !goesOn) {
                doubt(SigDoubt.STEP_INCOMPLETE);                                   // "2 tabs daily x 7 days then daily"
            }
            repeatDose(stated);
        } else if (both != null) {
            current.schedule = both;
            if (link == Link.AND && known.isOnce()) {
                doubt(SigDoubt.MAY_REPEAT);                                        // "now and stat"
            }
            if (both.doubt() != null && known.doubt() == null && stated.doubt() == null) {
                doubt(both.doubt());
            }
            if (link == Link.AND && !afterVerb && known.isDailyRate() && known.sameRate(stated)) {
                doubt(SigDoubt.TIMES_UNCLEAR);                                     // "daily and daily at bedtime"
            }
        } else if ((link == Link.NONE || link == Link.COMMA) && !ended && known.isOnSomeDays(stated)) {
            current.schedule = stated;
        } else if (!ended && (link == Link.AND || link == Link.COMMA && stated.times() > 1)
                && known.isMoments() && stated.isMoments() && known.and(stated) != null) {
            current.schedule = known.and(stated);                                  // "in the morning and 2 pm"
        } else if (link == Link.STOP && ended) {
            doubt(SigDoubt.SCHEDULE_WITHOUT_DOSE);
        } else if (ended && !underHeader && (step.course != null || step.doseCount > 0 || link == Link.AND)) {
            repeatDose(stated);
        } else {
            // "daily, in the morning and evening" may be one dose a day or two; "BID TID" is a contradiction
            doubt(known.isMoments() || stated.isMoments() ? SigDoubt.TIMES_UNCLEAR : SigDoubt.SCHEDULES_DIFFER);
        }
    }

    /** {@code 1 tab BID x 7 days then daily}: the next step has the same dose. */
    private void repeatDose(Schedule schedule) {
        StepDraft.TimedDose same = current;
        Link opening = link;
        keepScheduleWithoutDose();                                                 // "apply BID x 2 weeks then daily"
        openStep();
        step.opening = opening == Link.NONE ? Link.COMMA : opening;
        step.hasSameDose = true;
        addTo(step, same.dose, Link.NONE);
        current.site = same.site;
        current.schedule = schedule;
    }

    /**
     * Times of day after times of day: {@code nightly with supper} and {@code QPM; taken at night} name one time. In a
     * new sentence, {@code 1 tab in the morning. Take at bedtime}, another time may add a dose or correct the first.
     */
    private boolean isDecidedByTimes(Schedule known, Schedule stated) {
        Schedule both = link == Link.AND ? known.with(stated) : null;
        if (both != null && both.times() == known.times()) {
            doubt(SigDoubt.TIMES_UNCLEAR);                                         // "at bedtime and at bedtime"
            return true;
        }
        if (known.namesTimesOf(stated)) {
            return link != Link.AND && link != Link.OR && link != Link.THEN;
        }
        // "at 8 am. 2 pm. 8 pm" can only be a list
        boolean onClock = stated.moments().stream().allMatch(DayMoment.Clock.class::isInstance);
        boolean saidAgain = link == Link.BRACKET || link == Link.STOP && (afterVerb || !onClock)
                || link == Link.NONE && afterVerb && before instanceof Dose && known.times() == 1 && stated.times() == 1
                || link == Link.COMMA && step.course != null && known.times() == 1 && stated.times() == 1
                        && !(next instanceof Schedule);
        Schedule all = saidAgain ? known.with(stated) : null;
        boolean adds = all != null && all.moments().size() > known.moments().size();
        if (adds) {
            doubt(SigDoubt.TIMES_UNCLEAR);                                         // "in the morning; at bedtime"
        }
        return adds;
    }

    /** {@code 1 in the morning and 2 at bedtime, BID}: a daily count after timed doses is checked against them. */
    private boolean isDailyCount(Schedule stated) {
        boolean timed = step.doses.size() >= 2
                && step.doses.stream().allMatch(dose -> dose.schedule != null && dose.schedule.isMoments());
        if (!timed || !stated.isDailyRate() || stated.times() < 2 || link == Link.THEN) {
            return false;
        }
        if (step.doses.stream().mapToInt(dose -> dose.schedule.times()).sum() != stated.times()) {
            doubt(SigDoubt.SCHEDULES_DIFFER);
        }
        return true;
    }

    /**
     * {@code with meals and at bedtime} is four times a day, whether or not {@code TID} or
     * {@code QID} stands before it.
     */
    private boolean addsBedtimeToMeals(Schedule stated) {
        boolean bedtime = stated.isMoments() && stated.moments().equals(Set.of(DayMoment.Part.BEDTIME));
        boolean joined = link == Link.AND || link == Link.COMMA || link == Link.NONE;
        if (!bedtime || !joined || !(before instanceof SigPhrase.WithMeals)) {
            return false;
        }
        Schedule known = current.schedule;
        if (known == null || known.isDailyRate() && known.moments().isEmpty() && known.times() == 3) {
            current.schedule = Schedule.rate(4, 1);
            return true;
        }
        return known.isDailyRate() && known.moments().isEmpty() && known.times() == 4;
    }

    /**
     * {@code TID and at bedtime}, {@code BID & HS}, {@code BID and at noon}: a dose on top of the others. After
     * {@code daily}, {@code QID} and {@code weekly} it may be one of those that are counted already.
     */
    private boolean addsTimeOfDay(Schedule known, Schedule stated) {
        if (link != Link.AND || afterVerb || known == null) {
            return false;
        }
        Schedule often = known.isMoments() ? stated : known;
        Schedule time = known.isMoments() ? known : stated;
        if (!time.isMoments() || time.times() != 1 || !often.moments().isEmpty()) {
            return false;
        }
        DayMoment moment = time.moments().iterator().next();
        boolean late = moment == DayMoment.Part.BEDTIME
                || moment instanceof DayMoment.Clock clock && DayMoment.Part.BEDTIME.admits(clock);
        boolean more = often.isDailyRate()
                && (often.times() == 3 && late || often.times() == 2 && (late || moment == DayMoment.Part.NOON));
        // "TID and at bedtime Mon and Fri": the days may be those of the last dose alone.
        boolean onSomeDays = next instanceof Schedule days && days.isDayPattern();
        if (more && !onSomeDays && !(before instanceof SigPhrase.WithMeals) && !(before instanceof Course)) {
            current.schedule = Schedule.rate(often.times() + 1, 1);
        } else {
            doubt(SigDoubt.TIMES_UNCLEAR);
        }
        return true;
    }

    /** {@code 1 tab on Mon and Fri, 2 tabs on all other days}. */
    private Schedule remainingDays(Schedule stated) {
        Set<DayOfWeek> taken = EnumSet.noneOf(DayOfWeek.class);
        for (StepDraft.TimedDose other : step.doses) {
            if (other != current && other.schedule != null) {
                taken.addAll(other.schedule.weekdays());
            }
        }
        Schedule rest = stated.remainingDays(taken);
        if (rest.doubt() != null) {
            doubt(rest.doubt());
        }
        return rest;
    }

    // ---- places, lengths and the rest

    private void add(Site stated) {
        if (next instanceof Dose && link != Link.NONE && current.dose != null && current.schedule != null) {
            placeAhead = stated;                                                   // "R eye 1 gtt BID, L eye 1 gtt HS"
            return;
        }
        Site known = current.site;
        if (known != null && known.isSamePlaces(stated)) {
            return;                                                                // "1 drop OU in each eye"
        }
        if (isPlaceOfNextStep(known)) {
            Dose same = current.dose;
            Link opening = link;
            openStep();
            step.opening = opening == Link.NONE ? Link.COMMA : opening;
            addTo(step, same, Link.NONE);
            current.site = stated;
            return;
        }
        if (known != null && link == Link.NONE && !known.equals(stated) && known.organ() == stated.organ()) {
            doubt(SigDoubt.SITES_DIFFER);
        }
        current.site = known == null ? stated : known.and(stated);
    }

    /**
     * {@code 1 drop OS BID x 7 days, OD TID x 7 days}: after a complete step, a place with a schedule and a length of
     * its own opens the next one, which has the same dose.
     */
    private boolean isPlaceOfNextStep(Site known) {
        boolean ended = step.course != null && current.dose != null && current.schedule != null && !underHeader;
        if (!ended || link == Link.BRACKET || !(beforeNextDose(Course.class) instanceof Course)) {
            return false;
        }
        return beforeNextDose(Schedule.class) instanceof Schedule schedule
                ? known != null || current.schedule.with(schedule) == null : link == Link.THEN;
    }

    /** The next phrase of a kind, or {@code null} when another dose or step comes first. */
    private SigPhrase beforeNextDose(Class<? extends SigPhrase> kind) {
        for (SigPhrase phrase : following) {
            boolean then = phrase instanceof SigPhrase.Joint joint && joint.link() == Link.THEN;
            if (kind.isInstance(phrase) || then || phrase instanceof Dose || phrase instanceof SigPhrase.DayHeader) {
                return kind.isInstance(phrase) ? phrase : null;
            }
        }
        return null;
    }

    private void add(Course stated) {
        if (isInPeriodOfSchedule(stated)) {
            return;
        }
        if (step.course != null && link == Link.THEN && step.isComplete()) {
            doubt(SigDoubt.STEP_INCOMPLETE);                                      // "x 7 days then continue for 7 days"
        }
        if (step.course == null) {
            step.course = stated;
        } else if (link == Link.AND && step.course.eachDay() && stated.eachDay()) {
            step.course = Course.of(step.course.days().plus(stated.days()), 1).everyDay();
        } else if (link == Link.OR && before instanceof Course
                || step.course.days().sameValue(stated.days()) && scheduledAgain) {
            // "for 7 days or 14 days", "1 tab daily x 7 days, at bedtime x 7 days"
            doubt(SigDoubt.LENGTH_OPEN);
        } else if (!step.course.days().sameValue(stated.days()) && !isLengthOfCycles(stated)) {
            doubt(SigDoubt.LENGTHS_DIFFER);
        }
    }

    /**
     * {@code every 3 weeks on days 1 to 5}, {@code monthly on day 1}: numbered days after the period they are part of.
     */
    private boolean isInPeriodOfSchedule(Course stated) {
        Schedule known = current.schedule;
        boolean beforeThen = next instanceof SigPhrase.Joint joint && joint.link() == Link.THEN;
        boolean ofStep = underHeader || step.course != null || beforeThen;
        if (ofStep || !stated.eachDay() || known == null || !known.isEveryFewDays()
                || !ExactAmount.of(known.days()).isAbove(stated.days())) {
            return false;
        }
        int on = stated.days().wholeValue();
        if (on > 1 && known.days() == 7) {
            doubt(SigDoubt.TIMES_UNCLEAR);                                         // "2 tabs weekly on days 1 and 2"
        }
        current.schedule = on == 1 ? known : Schedule.daysOf(on, known.days());
        return true;
    }

    /**
     * {@code daily for 21 days, 7 days off, x 84 days}: the first length and the rest are
     * one cycle of the whole course.
     */
    private boolean isLengthOfCycles(Course stated) {
        Schedule both = before instanceof SigPhrase.DaysOff ? withDaysOff() : null;
        if (both == null || ExactAmount.of(both.days()).isAbove(stated.days())) {
            return false;
        }
        current.schedule = both;
        step.course = stated;
        daysOff = 0;
        return true;
    }

    /** The schedule of the only dose, taken for as long as the step says and then left out for the days of rest. */
    private Schedule withDaysOff() {
        int on = step.course == null ? 0 : step.course.days().wholeValue();
        boolean cycle = on > 0 && daysOff > 0 && step.onlyDose() != null && step.onlyDose().schedule != null;
        return cycle ? step.onlyDose().schedule.with(Schedule.cycle(on, on + daysOff)) : null;
    }

    private void open(SigPhrase.DayHeader header) {
        if (!step.doses.isEmpty() || step.course != null) {
            openStep();
        }
        step.course = header.course();
        current = new StepDraft.TimedDose();
        underHeader = true;
    }

    private void addDispensed(SigPhrase.Dispensed count) {
        if (dispensed != null && dispensed.countsSameAs(count.unit())
                && !dispensed.amount().sameValue(count.amount())) {
            doubt(SigDoubt.DISPENSED_DIFFERS);
        }
        dispensed = count;
    }

    private boolean dated;

    private void addDoseCount(int count) {
        if (count == 1 && current.dose != null && current.schedule == null && step.course == null) {
            current.schedule = Schedule.once();                                    // "4 tabs x 1, repeat on day 8"
        }
        if (step.doseCount > 0 && step.doseCount != count) {
            doubt(SigDoubt.LENGTHS_DIFFER);
        }
        step.doseCount = count;
    }

    private void addCycles(int count) {
        if (cycles > 0 && cycles != count) {
            doubt(SigDoubt.LENGTHS_DIFFER);
        }
        cycles = count;
    }

    private void addAgain(SigPhrase.Again repeat) {
        if (again) {
            doubt(SigDoubt.MAY_REPEAT);
        }
        again = true;
        if (againAfter == null) {
            againAfter = repeat.after();
        }
    }

    private void doubt(SigDoubt why) {
        doubts.add(new Doubtful(why, ""));
    }

    /**
     * {@code days 1 to 14 of a 21-day cycle x 2 cycles}, {@code x 21 days, 7 days off x 3 cycles}: the number of cycles
     * says how long.
     */
    private void resolveCycles() {
        resolveRepeatedCourse();
        StepDraft.TimedDose only = steps.size() == 1 && cycles > 0 ? step.onlyDose() : null;
        Schedule schedule = only == null ? null : step.course == null ? only.schedule : withDaysOff();
        if (schedule != null && (step.course != null || schedule.basis() == Schedule.Basis.CYCLE
                || schedule.basis() == Schedule.Basis.DAYS && schedule.weekdays().isEmpty())) {
            only.schedule = schedule;
            step.course = Course.of(ExactAmount.of((long) cycles * schedule.days()), 1);
            cycles = 0;
            daysOff = 0;
        }
    }

    private void resolveRepeatedCourse() {
        StepDraft.TimedDose only = repeatedCourse != null && steps.size() == 1 ? step.onlyDose() : null;
        if (only == null || only.schedule == null) {
            return;
        }
        // "x 21 days q28d" is prescribed for one cycle; "x 7 days every other week" goes on
        if (step.course == null && cycles == 0 && only.schedule.days() >= SHORTEST_CYCLE) {
            step.course = repeatedCourse;
        }
        boolean several = repeatedCourse.days().isAbove(ExactAmount.ONE);
        if (several && only.schedule.often() == null && (step.course != null || cycles > 0)) {
            doubt(SigDoubt.DAYS_OF_A_PERIOD);                                      // "2 tabs x 14 days q3w": or BID?
        }
    }

    /**
     * Compares the lengths of the steps with each other and with the supply. {@code 1 tab BID x 7 days, 2 tabs daily x
     * 7 days} may be a second week or the first one said again, and of {@code x 90 days, dispense 30 days} it is not
     * clear which is the quantity.
     */
    private void checkSteps() {
        // Three steps or more are a taper.
        StepDraft second = steps.size() == 2 ? steps.getLast() : null;
        boolean unlinked = second != null && second.opening != Link.THEN && second.opening != Link.AND
                && second.opening != Link.OR;
        if (unlinked && second != null && second.maySayAgain(steps.getFirst())) {
            doubt(SigDoubt.LENGTH_OPEN);
        }
        if (supply != null && steps.stream().allMatch(each -> each.course != null)) {
            ExactAmount days = steps.stream().map(each -> each.course.days())
                    .reduce(ExactAmount.ZERO, ExactAmount::plus);
            if (!days.sameValue(supply.days())) {
                doubt(SigDoubt.LENGTH_OPEN);
            }
        }
    }

    // ---- the whole direction

    private boolean hasSchedule(Predicate<Schedule> what) {
        return steps.stream().flatMap(each -> each.doses.stream())
                .anyMatch(dose -> dose.schedule != null && what.test(dose.schedule));
    }

    private SigReading finish() {
        if (placeAhead != null) {
            current.site = current.site == null ? placeAhead : current.site.and(placeAhead);
        }
        keepScheduleWithoutDose();                                                 // "BID x 7 days"
        if (steps.size() == 1 && step.counted != null) {
            addDispensed(step.counted);
        }
        resolveCycles();
        ImpliedPartResolver implied = new ImpliedPartResolver(steps, this::doubt);
        implied.resolveSharedSchedules();
        implied.resolveScheduleOfFirstStep();
        if (scheduledAtTheEnd) {
            implied.resolveScheduleOfAllSteps();
        }
        if (stepDown != null) {
            implied.resolveStepDown(stepDown, reduced);
        }
        StepDraft last = null;
        for (StepDraft each : steps) {
            implied.resolveSchedules(each, last);
            RepeatedDoseResolver.resolve(each, last, this::doubt);
            last = each;
        }
        implied.resolveSites(excludedSites);
        implied.checkTotals();
        checkSteps();
        if (hasSchedule(Schedule::namesTooFewTimes) || hasSchedule(Schedule::namesTimesTooClose)) {
            doubt(SigDoubt.TIMES_UNCLEAR);
        }
        if (wakingHours && hasSchedule(Schedule::isHourly)) {
            doubt(SigDoubt.HOURLY_WHILE_AWAKE);
        }
        if ((asNeeded || onCondition) && hasSchedule(Schedule::isEveryFewMinutes)) {
            // "every 5 minutes x 3 prn chest pain"
            doubt(SigDoubt.MAY_REPEAT);
        }
        List<SigReading.Step> read = IntStream.range(0, steps.size())
                .mapToObj(i -> steps.get(i).toReading(i == 0 ? null : steps.get(i - 1))).toList();
        if (read.stream().anyMatch(SigReading.Step::alongside)
                && maxima.stream().anyMatch(maximum -> maximum.days() != Maximum.ONE_DOSE)) {
            doubt(SigDoubt.MAXIMUM_NOT_COMPARABLE);                                // it limits the sum of both
        }
        return new SigReading(read, method, List.copyOf(routes), onBody, asNeeded, onOccasion, cycles, daysOff, again,
                againAfter, List.copyOf(maxima), dispensed, List.copyOf(doubts));
    }
}
