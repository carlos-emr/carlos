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
import io.github.carlos_emr.carlos.prescript.sig.SigPhraseScan.Mode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Rules for the parts of a direction that say how much is taken, how often, where and how long.
 *
 * <p>A number that none of these rules can use leaves a {@link SigDoubt}, and so does a word that
 * could change the amount: nothing in a dosing clause is passed over in silence.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or
 * {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class DosingRules {

    private static final int NOT_MINE = SigPhraseScan.NOT_MINE;

    /** Verbs that prepare a dose and open one when an amount follows: {@code crush 1 tablet}. */
    private static final Set<String> PREPARING = Set.of("crush", "measure", "drink", "wear",
            "remove", "dissolve", "wash", "mix", "dilute");

    private static final String[] SITES_OF_DROPS = {"eye", "eyes", "eyelid", "eyelids", "ear",
            "ears", "nose", "nostril",
            "nostrils"};

    /** {@code 1 tab of hafl BID} does not name a product. */
    private static final Set<String> PARTS = Set.of("half", "quarter");

    /** Names of a dose that is taken once, before the others. */
    private static final String[] LOADING = {"loading", "initial", "starting"};

    /** The largest count in {@code 1-0-2}. */
    private static final ExactAmount MOST_AT_A_TIME = ExactAmount.of(4);

    /** Counts in {@code 1-0-1-0}: morning, noon, evening and bedtime. */
    private static final int MOST_COUNTS = 4;

    private DosingRules() {
    }

    // ---- the whole course

    /** {@code x 3 cycles}. */
    static int cycles(SigPhraseScan scan, int i) {
        int each = scan.lastBeforeJoint() instanceof Course ? scan.cycles.inEachCycle(i) : NOT_MINE;
        if (each > 0) {
            return each;                                                           // "x 5 days each cycle x 3 cycles"
        }
        PhraseMatch<SigPhrase.Cycles> cycles = scan.cycles.cycles(i);
        if (cycles == null || scan.isPrescribed()) {
            return scan.dosing(cycles);
        }
        if (!scan.hasStarted() || scan.isConditional() || !scan.tokens.is(i, "x", "for")) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.DAYS_OFF, i);                                          // "... x 21 days, stop, x 3 cycles"
        return cycles.next();
    }

    /** {@code repeat in 7 days}: the course is taken once more. */
    static int again(SigPhraseScan scan, int i) {
        int next = scan.hasStarted() && scan.isPrescribed() ? scan.courses.again(i) : NOT_MINE;
        return scan.dosing(new SigPhrase.Again(), next);
    }

    /** {@code then 7 days off}. */
    static int daysOff(SigPhraseScan scan, int i) {
        PhraseMatch<SigPhrase.DaysOff> off = scan.cycles.daysOff(i);
        if (off == null) {
            return NOT_MINE;
        }
        scan.add(off.phrase());
        return off.next();
    }

    /** {@code 21 days on, 7 days off}: read inside notes as well, because it always applies. */
    static int cycle(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> cycle = scan.cycles.cycle(i);
        if (cycle == null) {
            return NOT_MINE;
        }
        scan.add(cycle.phrase());
        Course before = scan.cycles.daysLeftOut(i) < 0 ? null : lengthOfLastDose(scan);
        if (before != null && before.eachDay()) {
            scan.doubt(SigDoubt.DAYS_OF_A_PERIOD, i);                             // "days 1-5 and days 8-12 of 28 days"
        }
        PhraseMatch<Course> length = scan.tokens.is(i, "x", "for") ? scan.courses.course(i, false) : null;
        if (length != null && !scan.tokens.is(length.next(), "on", "out", "of", "in")) {
            scan.add(new SigPhrase.RepeatedCourse(length.phrase()));               // "x 21 days q28d"
        }
        scan.enterDosingUnlessNote();
        return cycle.next();
    }

    /** {@code 28 doses of 1 tab}. */
    static int dosesOf(SigPhraseScan scan, int i) {
        int count = scan.mode() == Mode.OPENING && !scan.hasStarted() ? scan.tokens.at(i).wholeValue() : 0;
        if (count < 2 || !scan.tokens.isNumber(i) || !scan.tokens.is(i + 1, "doses") || !scan.tokens.is(i + 2, "of")) {
            return NOT_MINE;
        }
        scan.add(new SigPhrase.DoseCount(count));
        return i + 3;
    }

    /** {@code by 5 mg every 3 days until off}, after {@code decrease}. */
    static int stepDown(SigPhraseScan scan, int i) {
        return scan.hasStarted() ? scan.dosing(scan.conditions.stepDown(i)) : NOT_MINE;
    }

    /** {@code on the 1st of each month}, {@code on days 1 to 12 of each month}. */
    static int daysOfMonth(SigPhraseScan scan, int i) {
        return scan.dosing(scan.schedules.daysOfMonth(i));
    }

    /**
     * {@code Loading dose: 2 tabs today}, {@code Take a loading dose of 2 tabs}, {@code Maintenance dose 1 tab daily}:
     * a name for the step that follows.
     */
    static int stepName(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean opens = scan.mode() == Mode.OPENING || scan.last() instanceof SigPhrase.Method;
        boolean first = !scan.has(Dose.class) && (tokens.is(i, LOADING) || tokens.is(i, "first"));
        boolean named = opens && (first || tokens.is(i, "maintenance")) && tokens.is(i + 1, "dose");
        int next = tokens.skip(i + 2, "of", ":", "=", "is", "-");
        if (!named || scan.doses.dose(next) == null) {
            return NOT_MINE;
        }
        if (first) {
            scan.add(new SigPhrase.SingleDose(true));                              // unless a schedule follows
        }
        scan.expectDoseAt(next);
        return next;
    }

    /**
     * {@code Step 1: 2 tabs BID x 7 days, step 2: 1 tab BID x 7 days}: a heading. Each step of a series of patches is a
     * product of its own, so only one of them is counted.
     */
    static int stepNumber(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean opens = scan.isIn(Mode.OPENING, Mode.CONTINUING) || scan.mode() == Mode.NOTE && !scan.isConditional();
        if (!opens || !tokens.is(i, "step") || tokens.at(i + 1).wholeValue() < 1 || !tokens.is(i + 2, ":", "-")) {
            return NOT_MINE;
        }
        if (scan.hasStarted() && scan.product.is(ProductForm.Trait.PATCH)) {
            scan.doubt(SigDoubt.TWO_DOSES, i);
        }
        return i + 2;
    }

    /** {@code on the first day}. */
    static int firstDay(SigPhraseScan scan, int i) {
        int next = scan.tokens.is(i, "on", "the", "for") ? scan.courses.firstDay(i) : NOT_MINE;
        return scan.dosing(Course.of(ExactAmount.ONE, 1).everyDay(), next);
    }

    /** {@code on days 1, 8 and 15}, {@code on day 1 and again on day 8}: so many doses, the last on that day. */
    static int listedDays(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> days = scan.cycles.listedDays(i);
        if (days != null) {
            scan.add(days.phrase());
            scan.add(Course.of(ExactAmount.of(days.phrase().days()), 1));
            scan.enter(Mode.DOSING);
        }
        return days == null ? NOT_MINE : days.next();
    }

    /** {@code on days 1 to 14 of each cycle}, {@code on D8, D15}: which days are meant cannot be counted. */
    static int uncountedDays(SigPhraseScan scan, int i) {
        Schedule often = scan.last(Schedule.class);
        int next = scan.cycles.uncountedDays(i);
        next = next < 0 && (often == null || often.days() == 1) ? scan.cycles.namedDays(i) : next;
        int after = next > 0 ? scan.tokens.skip(next, "only") : i;
        boolean bracket = after > i && scan.tokens.is(after, "(");
        PhraseMatch<Schedule> named = bracket ? scan.schedules.schedule(after + 1) : null;
        if (named != null && !named.phrase().weekdays().isEmpty() && scan.tokens.is(named.next(), ")")) {
            scan.enter(Mode.DOSING);
            return after;                                                          // "on school days only (Mon-Fri)"
        }
        PhraseMatch<Course> most = next > 0 ? mostInACycle(scan, next) : null;
        if (most != null) {
            return scan.dosing(most);
        }
        if (next > 0) {
            scan.doubt(SigDoubt.DAYS_OF_A_PERIOD, i);
            scan.enter(Mode.DOSING);
        }
        return next;
    }

    /** {@code on heavy days, up to 4 days per cycle}: how many of the named days are counted. */
    private static PhraseMatch<Course> mostInACycle(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(i, ",", "for");
        int number = tokens.is(at, "up") && tokens.is(at + 1, "to") ? at + 2
                : tokens.is(at, "max", "maximum") ? tokens.skip(at + 1, "of") : at;
        PhraseMatch<Course> length = number > at ? scan.courses.plainLength(number) : null;
        int next = length == null ? NOT_MINE : scan.cycles.inEachCycle(length.next());
        return next < 0 ? null : new PhraseMatch<>(length.phrase(), next);
    }

    /** {@code Days 2-5: 1 tab daily} opens a step; {@code 1 tab daily on day 2} says how long. */
    static int numberedDays(SigPhraseScan scan, int i) {
        PhraseMatch<Course> days = scan.courses.dayHeader(i);
        if (days == null) {
            return NOT_MINE;
        }
        int leftOut = scan.cycles.daysLeftOut(i);
        if (Math.abs(leftOut) == 1) {
            scan.doubt(SigDoubt.LENGTHS_DIFFER, i);                                // "days 1-3, 1 tab BID days 5-7"
        }
        int after = scan.tokens.is(days.next(), ":", "=", "-", ",") ? days.next() + 1 : days.next();
        if (scan.hasStarted() && scan.tokens.is(after, "stop", "discontinue", "off", "nothing", "none")) {
            return after;                                                          // "week 5: stop"
        }
        int dose = scan.tokens.skip(after, "take", "use", "apply", "give", "inject", ":");
        if (!scan.isAfterJoint() || !scan.doses.opensDose(dose)) {
            Course known = leftOut < 0 ? null : lengthOfLastDose(scan);
            if (known != null && known.eachDay()) {                                // "days 1-5 and days 8-12"
                Course both = Course.of(known.days().plus(days.phrase().days()), 1).everyDay();
                scan.replace(known, both);
                scan.enter(Mode.DOSING);
                return days.next();
            }
            return scan.dosing(days);
        }
        scan.add(new SigPhrase.DayHeader(days.phrase()));
        scan.enter(Mode.OPENING);
        scan.expectDoseAt(after);
        return after;
    }

    /** The last length, unless another dose stands after it, or {@code then} with another schedule. */
    private static Course lengthOfLastDose(SigPhraseScan scan) {
        Course length = scan.last(Course.class);
        if (length == null) {
            return null;
        }
        List<SigPhrase> after = scan.phrases().subList(scan.phrases().lastIndexOf(length), scan.phrases().size());
        int then = after.indexOf(new SigPhrase.Joint(SigPhrase.Link.THEN));
        boolean nextStep = then >= 0 && after.stream().skip(then).anyMatch(Schedule.class::isInstance);
        return nextStep || after.stream().anyMatch(Dose.class::isInstance) ? null : length;
    }

    /**
     * {@code 1 tab x 1 BID}: one tablet each time. In {@code 1 tab x 1, BID} and {@code 1 tab x 1 dose BID} it may also
     * be a first dose of its own.
     */
    static int timesOne(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean one = scan.last() instanceof Dose && tokens.is(i, "x") && tokens.at(i + 1).wholeValue() == 1;
        int next = tokens.is(i + 2, "dose") ? i + 3 : i + 2;
        boolean apart = tokens.is(next, ",");
        PhraseMatch<SigPhrase.Route> route = one ? scan.sites.route(next) : null;  // "250 mg x 1 po BID"
        PhraseMatch<Schedule> often = one ? scan.schedules.schedule(route != null ? route.next()
                : apart ? next + 1 : next) : null;
        if (often == null || often.phrase().isOnce()
                || often.phrase().isMoments() && scan.courses.course(often.next(), false) == null) {
            return NOT_MINE;
        }
        if (apart || next > i + 2) {
            scan.doubt(SigDoubt.TWO_SCHEDULES, i);
        }
        return next;
    }

    /** {@code x 3 doses}, {@code every 5 minutes x 3}, {@code every 15 minutes for 6 hours}. */
    static int doseCount(SigPhraseScan scan, int i) {
        SigPhrase before = scan.last() instanceof Site ? scan.last(Schedule.class) : scan.last();
        Schedule often = before instanceof Schedule schedule && schedule.isEveryFewMinutes() ? schedule : null;
        PhraseMatch<SigPhrase.DoseCount> during = often == null ? null : scan.courses.dosesWithin(i, often.minutes());
        return scan.dosing(during == null ? scan.courses.doses(i, often != null) : during);
    }

    /** {@code q12h, 4 doses}, {@code weekly, 3 injections}: how many in all. {@code 1 dose BID} names no amount. */
    static int countOfDoses(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean injections = tokens.is(i + 1, "injections", "shots");
        boolean named = injections || tokens.is(i + 1, "dose", "doses");
        int count = named && tokens.isNumber(i) ? tokens.at(i).wholeValue() : 0;
        if (count < 1 || scan.schedules.schedule(i) != null) {
            return NOT_MINE;
        }
        int after = tokens.skip(i + 2, "left", "remaining");
        boolean ends = tokens.isEnd(after) || tokens.is(after, ")", ",", ".", ";", "\n", "only", "total");
        if (ends && scan.lastBeforeJoint() instanceof Schedule) {
            return scan.dosing(new SigPhrase.DoseCount(count), after);
        }
        if (injections || count > 1 || scan.hasStarted()) {
            return NOT_MINE;
        }
        scan.enter(Mode.DOSING);
        return i + 2;
    }

    /** {@code as a single dose}, {@code in one dose}, {@code 2 tabs as a loading dose}, {@code (loading dose)}. */
    static int singleDose(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (tokens.at(i).wholeValue() == 1 && tokens.is(i + 1, "dose") && tokens.is(i + 2, "only")) {
            return scan.dosing(new SigPhrase.SingleDose(false), i + 3);
        }
        int one = tokens.is(i, "as", "in", "for") ? i + 1 : i;
        int at = tokens.is(one, "a", "an", "the") || tokens.at(one).wholeValue() == 1 ? one + 1 : one;
        boolean loading = tokens.is(at, LOADING) || one > i && tokens.is(at, "first");
        if (loading && tokens.is(at + 1, "dose") && scan.lastBeforeJoint() instanceof Dose) {
            return scan.dosing(new SigPhrase.SingleDose(true), at + 2);
        }
        boolean counted = at > one && one > i;
        int next = tokens.is(at, "single") ? at + 1 : counted ? at : tokens.size();
        return scan.dosing(new SigPhrase.SingleDose(false), tokens.is(next, "dose") ? next + 1 : NOT_MINE);
    }

    /** {@code 1000 mg daily in 2 divided doses}, {@code divided into 3 doses}: the amount is for the whole day. */
    static int dividedDoses(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (tokens.is(i, "in") && tokens.is(i + 2, "dose", "doses") && isAmountOfADay(scan, tokens.at(i + 1))) {
            return scan.dosing(new SigPhrase.Divided(), i + 3);                    // "3 tabs per day in 3 doses"
        }
        int at = tokens.is(i, "in", "as", "into") ? i + 1 : i;
        at = tokens.isNumber(at) ? at + 1 : at;
        at = tokens.skip(at, "equally", "equal", "evenly");
        int next = tokens.is(at, "divided", "split") ? tokens.skip(at + 1, "equal") : i;
        next = next > i && tokens.is(next, "in", "into") && tokens.isNumber(next + 1)
                ? tokens.skip(next + 2, "equal") : next;
        return scan.dosing(new SigPhrase.Divided(), next > i && tokens.is(next, "dose", "doses") ? next + 1 : NOT_MINE);
    }

    /** Whether the dose read last is said to be for a day and is enough for a number of doses. */
    private static boolean isAmountOfADay(SigPhraseScan scan, SigToken doses) {
        Dose dose = scan.last(Dose.class);
        return dose != null && scan.last() instanceof Schedule day && day.isDailyRate() && day.times() == 1
                && doses.wholeValue() > 0 && !ExactAmount.of(doses.wholeValue()).isAbove(dose.min());
    }

    /**
     * {@code 300 mg/day divided BID}, {@code 6 tabs daily in divided doses TID}: the amount is for the whole day, and
     * each dose is a part of it. Without {@code /day}, as in {@code 300 mg divided BID}, it may be the amount of each
     * dose.
     */
    static int dividedThroughTheDay(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.is(i, "in") ? i + 1 : i;
        Schedule day = tokens.is(at, "divided", "split", "div") ? scan.last(Schedule.class) : null;
        Dose dose = scan.last(Dose.class);
        boolean daily = day != null && day.days() == 1 && day.times() == 1 && day.moments().isEmpty()
                && dose != null && dose.isFixed() && scan.hasOneDose() && !scan.has(Course.class);
        if (!daily) {
            return NOT_MINE;
        }
        int next = tokens.skip(at + 1, ".", "equally", "evenly", "doses");
        if (tokens.isEnd(next) || tokens.is(next, ",", ")", "x", "for")) {
            return scan.dosing(new SigPhrase.Divided(), next);                     // "4 tabs daily, divided"
        }
        PhraseMatch<Schedule> often = scan.schedules.schedule(next);
        boolean parts = often != null && often.phrase().days() == 1 && often.phrase().times() > 1
                && often.phrase().doubt() == null && dose.strength() == null;
        ExactAmount each = parts ? dose.max().dividedBy(ExactAmount.of(often.phrase().times())) : ExactAmount.ZERO;
        if (!parts || dose.unit().isCounted() && dose.unit() != DoseUnit.MILLILITRE && each.wholeValue() < 1) {
            return NOT_MINE;                                                       // "5 tabs daily divided BID"
        }
        scan.replace(dose, Dose.of(each, each, dose.unit(), false));
        scan.replace(day, often.phrase());
        scan.enter(Mode.DOSING);
        return often.next();
    }

    /** {@code x 7 days}, {@code x 48 hours}. */
    static int course(SigPhraseScan scan, int i) {
        boolean interval = scan.tokens.is(i - 1, "every", "q", "each");            // "every 0.5 day"
        PhraseMatch<Course> course = scan.courses.course(i, scan.mode() != Mode.REMARK && !interval);
        course = course == null ? shortLength(scan, i) : course;
        // "q6h x 48 hours", "q6h prn x 48 hours"
        boolean hours = course == null && isAfterSchedule(scan) && !scan.product.is(ProductForm.Trait.PATCH);
        course = hours ? scan.courses.hours(i) : course;
        return course == null ? NOT_MINE : lengthOrMore(scan, i, course);
    }

    private static boolean isAfterSchedule(SigPhraseScan scan) {
        SigPhrase before = scan.lastBeforeJoint();
        boolean aside = before instanceof SigPhrase.AsNeeded || before instanceof SigPhrase.WithMeals;
        return before instanceof Schedule || aside && scan.isScheduled();
    }

    /** {@code For 10 days: 1 tab qam, 2 tabs qhs}: the length of all the doses that follow. */
    static int lengthOfAllDoses(SigPhraseScan scan, int i) {
        PhraseMatch<Course> length = scan.mode() == Mode.OPENING && !scan.hasStarted() && !scan.has(Course.class)
                ? scan.courses.course(i, true) : null;
        if (length == null || !scan.tokens.is(length.next(), ":")) {
            return NOT_MINE;
        }
        scan.add(new SigPhrase.DayHeader(length.phrase()));
        scan.expectDoseAt(length.next() + 1);
        return length.next() + 1;
    }

    /** {@code x 7 days or longer}, {@code at least 7 days}, and {@code from 10 to 14 days}, which may name days. */
    private static int lengthOrMore(SigPhraseScan scan, int i, PhraseMatch<Course> course) {
        SigTokens tokens = scan.tokens;
        if (tokens.is(course.next() - 1, "supply") && scan.has(Course.class)) {
            scan.add(new SigPhrase.Supply(course.phrase()));                       // "x 7 days. 30 day supply"
            return course.next();
        }
        if (isLengthOfLastOrAll(scan) || isAddedLength(scan, i, course.next())
                || scan.eventLengths.isOnePartAroundAnEvent(course.next()) || scan.eventLengths.mayBeLengthOfState(i)) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);
        }
        int next = scan.courses.afterOrMore(course.next());
        boolean more = next > course.next() || scan.courses.isTheLeast(i, course.next());
        AmountParser.Range days = tokens.is(i - 1, "from") ? scan.amounts.range(i) : null;
        if (more || days != null && !days.min().sameValue(days.max())) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);
        }
        if (scan.isAfterThen() && scan.lastBeforeJoint() instanceof Schedule) {
            scan.endThen();                                                        // "then BID x 7 days"
        }
        return scan.dosing(course.phrase(), next);
    }

    /**
     * {@code x 7 days, may extend to 10 days}, {@code continue for 7 more days if still draining}, {@code longer if
     * needed}: after a length, the treatment may go on and nobody can tell for how long. {@code Continue x 3 months}
     * is the length when no other is written.
     */
    static int longerCourse(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!scan.has(Course.class) || !tokens.is(i, "may", "can", "continue", "extend", "prolong", "carry", "keep",
                "longer", "as")) {
            return NOT_MINE;
        }
        int verb = tokens.skip(i, "may", "can");
        boolean longer = tokens.is(verb, "longer") && tokens.is(verb + 1, "if", "when", "as", "until", "prn")
                || tokens.is(i, "as") && tokens.is(i + 1, "long") && tokens.is(i + 2, "as")
                && tokens.is(i + 3, "needed", "necessary", "required");
        int at = tokens.is(verb, "continue", "extend", "prolong", "carry", "keep")
                ? tokens.skip(verb + 1, "on", "going", "it", "this", "treatment", "therapy", "course", "taking",
                        "using", "with", "the", "same", "dose", "to", "for", "x", "up", "another") : tokens.size();
        PhraseMatch<Course> length = scan.courses.course(at, true);
        longer |= tokens.is(at, "longer") || length != null;
        if (!longer || scan.conditions.isDenied(i) || StepsRead.of(scan).isOpen()) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.LENGTH_OPEN, i);
        return length == null ? Math.min(at, i + 1) : length.next();
    }

    /** {@code x 7 days, 7 more days if needed}: a length added to one that is complete. */
    private static boolean isAddedLength(SigPhraseScan scan, int i, int next) {
        boolean added = false;
        for (int at = i; at < next; at++) {
            added |= scan.tokens.is(at, "more", "another", "additional", "extra");
        }
        return added && scan.has(Course.class) && !StepsRead.of(scan).isOpen();
    }

    /** {@code 1/2 tab daily x 6 days, then 1 tab daily. 30 days}: the length of the last step or of both. */
    private static boolean isLengthOfLastOrAll(SigPhraseScan scan) {
        boolean ownSentence = scan.last() instanceof SigPhrase.Joint joint && joint.link() == Link.STOP;
        StepsRead read = ownSentence ? StepsRead.of(scan) : null;
        return read != null && read.isOpen() && read.isLater();
    }

    /** {@code #60 must last 30 days}: the length, or a check on the length that is written. */
    static int lengthToLast(SigPhraseScan scan, int i) {
        return scan.hasStarted() ? scan.dosing(scan.courses.toLast(i)) : NOT_MINE;
    }

    /**
     * {@code complete 7 day course}: the length, when no other is written. {@code x 4 days to complete 7 days} has its
     * own, and {@code BID to complete a 7 day course} does not say how many days are left.
     */
    static int lengthToComplete(SigPhraseScan scan, int i) {
        PhraseMatch<Course> length = scan.hasStarted() ? scan.courses.toComplete(i) : null;
        if (length == null) {
            return NOT_MINE;
        }
        StepsRead read = StepsRead.of(scan);
        if (read.isOpen() && read.isLater()) {
            return restOfTreatment(scan, read, length);
        }
        if (scan.has(Course.class) || read.isLater()) {
            return length.next();
        }
        if (scan.tokens.is(i, "to") || scan.tokens.is(i - 1, "to")) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);
        }
        return scan.dosing(length);
    }

    /**
     * {@code 2 tabs today, then 1 tab daily for a total of 5 days}: the second step has the days that the first one
     * leaves. When every step has its own length, the total has to agree with them.
     */
    static int lengthOfAllSteps(SigPhraseScan scan, int i) {
        PhraseMatch<Course> total = scan.hasStarted() ? scan.courses.ofWholeTreatment(i) : null;
        StepsRead read = total == null ? null : StepsRead.of(scan);
        if (read == null || !read.isLater()) {
            return NOT_MINE;
        }
        if (read.isOpen()) {
            return restOfTreatment(scan, read, total);
        }
        if (!read.days().sameValue(total.phrase().days())) {
            boolean supply = scan.tokens.is(total.next() - 1, "supply");
            scan.doubt(supply ? SigDoubt.LENGTH_OPEN : SigDoubt.LENGTHS_DIFFER, i);
        }
        return total.next();
    }

    /**
     * {@code 1/2 tab daily x 6 days, then 1 tab daily. Mitte 30 days}: what the pharmacy supplies is for all steps, so
     * the last step has the days that are left.
     *
     * @param scan   SigPhraseScan the reader
     * @param supply PhraseMatch how long the supply lasts
     * @return int the position after it, or {@link SigPhraseScan#NOT_MINE} when the last step has its own length
     */
    static int lengthOfSupply(SigPhraseScan scan, PhraseMatch<Course> supply) {
        StepsRead read = StepsRead.of(scan);
        return read.isOpen() && read.isLater() ? restOfTreatment(scan, read, supply) : NOT_MINE;
    }

    /**
     * Gives the last step the days that are left. After {@code 2 tabs now} that is certain only for one dose a day:
     * {@code then 1 tab BID} may begin the same evening.
     */
    private static int restOfTreatment(SigPhraseScan scan, StepsRead read, PhraseMatch<Course> total) {
        int all = total.phrase().days().wholeValue();
        int before = read.days().wholeValue();
        Schedule often = scan.last(Schedule.class);
        boolean onceDaily = often != null && often.days() == 1 && often.times() == 1 && read.schedules() == 1;
        boolean certain = !read.hasSingleDose() || onceDaily;
        return certain && before > 0 && all > before
                ? scan.dosing(Course.of(ExactAmount.of(all - before), 1), total.next()) : total.next();
    }

    /**
     * How far the steps of a course are read.
     *
     * @param days          ExactAmount the lengths written so far, together
     * @param isOpen        boolean whether the last step has no length yet
     * @param isLater       boolean whether a step was written after one that has a length
     * @param hasSingleDose boolean whether one of the steps is a dose taken once
     * @param schedules     int number of schedules in the step without a length: 2 in {@code qam and qhs}
     */
    private record StepsRead(ExactAmount days, boolean isOpen, boolean isLater, boolean hasSingleDose, int schedules) {

        static StepsRead of(SigPhraseScan scan) {
            ExactAmount days = ExactAmount.ZERO;
            boolean open = false;
            boolean later = false;
            boolean single = false;
            int schedules = 0;
            for (SigPhrase phrase : scan.phrases()) {
                ExactAmount length = lengthOf(phrase);
                if (length != null) {
                    days = days.plus(length);
                    open = false;
                    single |= phrase instanceof Schedule;
                    schedules = 0;
                } else if (phrase instanceof Dose || phrase instanceof Schedule && (open || !scan.steps().isEmpty())) {
                    open = true;
                    later |= !days.isZero();
                    schedules += phrase instanceof Schedule ? 1 : 0;
                }
            }
            return new StepsRead(days, open, later, single, schedules);
        }

        private static ExactAmount lengthOf(SigPhrase phrase) {
            return switch (phrase) {
                case Course course -> course.days();
                case SigPhrase.DayHeader header -> header.course().days();
                case Schedule schedule when schedule.isOnce() -> ExactAmount.ONE;
                default -> null;
            };
        }
    }

    /**
     * {@code BID 2/52}, {@code BID prn pain 10/7}. In brackets it may be days of each week, and
     * {@code in 2/52} is a moment.
     */
    private static PhraseMatch<Course> shortLength(SigPhraseScan scan, int i) {
        boolean length = scan.has(Schedule.class) && !scan.tokens.is(i - 1, "(")
                && !scan.tokens.in(i - 1, SigVocabulary.BEFORE_A_MOMENT);
        PhraseMatch<Course> written = length ? scan.courses.shortForm(i) : null;
        return written == null && isAfterSchedule(scan) ? scan.courses.periods(i, scan.last(Schedule.class)) : written;
    }

    // ---- limits and counts

    /** {@code no more than 3 nights per week}. A dose as needed is counted as often as this allows. */
    static int limitedUse(SigPhraseScan scan, int i) {
        SupplyParser.LimitedUse limit = scan.hasStarted() ? scan.supplies.limitedUse(i) : null;
        if (limit == null) {
            return NOT_MINE;
        }
        SigPhrase.Maximum mostADay = scan.last(SigPhrase.Maximum.class);
        Schedule often = scan.last(Schedule.class);
        boolean asNeeded = scan.has(SigPhrase.AsNeeded.class) && scan.hasOneDose();
        if (asNeeded && mostADay == null && (often == null ? !limit.days() : often.isOnceADay())) {
            scan.add(limit.most());                                                // "hs prn, max 3 nights a week"
        } else if (asNeeded && often == null && mostADay != null && mostADay.days() == 1 && limit.days()) {
            scan.replace(mostADay, new SigPhrase.Maximum(mostADay.amount().times(limit.most().amount()),
                    mostADay.unit(), limit.most().days()));                       // "max 2/day and max 3 days per week"
        } else {
            scan.doubt(SigDoubt.LIMITED_USE, i);
        }
        scan.enterDosingUnlessNote();
        return limit.next();
    }

    /** {@code max 5 days}, {@code no more than 5 days total}: the length, when no other is written. */
    static int longestCourse(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = scan.hasStarted() ? scan.supplies.afterMaximumWords(i) : NOT_MINE;
        PhraseMatch<Course> length = at < 0 ? null : scan.courses.plainLength(tokens.skip(at, "for", "x"));
        if (length == null) {
            return NOT_MINE;
        }
        Course known = scan.last(Course.class);
        boolean longer = known != null && known.days().isAbove(length.phrase().days());
        if (tokens.is(i, "do", "don't", "never") || tokens.is(i - 1, "do")
                || tokens.is(length.next(), "in") && tokens.is(length.next() + 1, "a")
                || tokens.is(length.next(), "at", "consecutively", "without", "unless")) {
            if (longer) {
                scan.doubt(SigDoubt.LIMITED_USE, i);                               // "x 10 days. Max 5 days in a row"
            }
            return NOT_MINE;
        }
        int end = tokens.is(length.next(), "in") && tokens.is(length.next() + 1, "total") ? length.next() + 2
                : length.next();
        if (!tokens.isEnd(end) && !tokens.endsSentence(end) && !tokens.is(end, ",", ")")) {
            return NOT_MINE;
        }
        if (known == null) {
            return scan.dosing(length.phrase(), end);
        }
        if (longer || length.phrase().days().isAbove(known.days())) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);                                   // "x 5 days, max 3 days"
        }
        scan.enterDosingUnlessNote();
        return end;
    }

    /** {@code max 4 tabs per day}: read inside notes as well, because a maximum always applies. */
    static int maximum(SigPhraseScan scan, int i) {
        PhraseMatch<SigPhrase.Maximum> maximum = scan.supplies.maximum(i);
        if (maximum == null && scan.isAfterJoint() && scan.lastBeforeJoint() instanceof SigPhrase.Maximum) {
            maximum = scan.supplies.eachTime(i);
        }
        if (maximum == null) {
            return NOT_MINE;
        }
        if (scan.tokens.is(i, "up") && allowsMore(scan, maximum.phrase())) {
            scan.doubt(SigDoubt.EXTRA_DOSE, i);
        }
        scan.add(maximum.phrase());
        if (scan.isConditional() && scan.has(SigPhrase.OnOccasion.class) && scan.isAwaitingSchedule()) {
            scan.endCondition();                                          // "when craving, up to 15 a day, for 4 weeks"
        }
        scan.enterDosingUnlessNote();
        return maximum.next();
    }

    /** {@code 1 tab daily, up to 2 tabs daily}: the second amount is a limit, or what may be used. */
    private static boolean allowsMore(SigPhraseScan scan, SigPhrase.Maximum maximum) {
        Dose dose = scan.last(Dose.class);
        Schedule often = scan.last(Schedule.class);
        boolean compared = dose != null && often != null && often.isDailyRate() && !often.isOnce()
                && maximum.days() == 1
                && (maximum.unit() == dose.unit() || maximum.unit() == DoseUnit.UNSTATED && dose.unit().isCounted());
        return compared && maximum.amount().isAbove(dose.max().times(often.times()));
    }

    /**
     * {@code 4 sprays total}, {@code 2 drops (total for both eyes)}, {@code 2 drops OU in total},
     * {@code divided evenly between both nostrils}: the amount is for all places together.
     */
    static int wholeDose(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean divided = tokens.is(i, "split", "divided", "divide", "shared")
                && (tokens.is(i + 1, "evenly", "equally", "between", "among")
                        || tokens.is(i + 1, "as", "into", ":") && scan.doses.dose(tokens.skip(i + 2, "(")) != null);
        if (divided || isSameContainer(scan, i)) {
            return scan.dosing(new SigPhrase.WholeDose(false), i + 2);
        }
        int word = tokens.is(i, "in") ? i + 1 : i;
        boolean all = word > i && tokens.is(word, "all") && !tokens.is(word + 1, "of", "the");
        if (!all && !tokens.is(word, "total", "combined", "altogether", "together")) {
            return NOT_MINE;
        }
        int next = word + 1;
        int amount = tokens.is(word, "total") ? tokens.skip(next, "of", ":") : -1;
        if (scan.lastBeforeJoint() instanceof Course) {
            return next;                                                           // "x 7 days in total"
        }
        boolean before = scan.doses.dose(amount) != null && !scan.has(Dose.class);
        if (!before && !scan.isBesideCount() && !(scan.hasStarted() && scan.sites.site(next) != null)) {
            return NOT_MINE;
        }
        scan.add(new SigPhrase.WholeDose(scan.doses.dose(amount) != null && scan.has(Dose.class)));
        return next;
    }

    /** {@code 1 vial BID, same vial for both eyes}. */
    private static boolean isSameContainer(SigPhraseScan scan, int i) {
        DoseUnit.Written unit = scan.tokens.is(i, "same") ? DoseUnit.of(scan.tokens.at(i + 1).word()) : null;
        return unit != null && unit.unit() == DoseUnit.VIAL && scan.last(Dose.class) instanceof Dose dose
                && dose.unit() == DoseUnit.VIAL;
    }

    // ---- how often

    /** {@code with each meal}. */
    static int meals(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> counted = scan.notes.countedMeals(i);
        if (counted != null) {
            return scan.dosing(counted);
        }
        PhraseMatch<SigPhrase.WithMeals> meals = scan.notes.meals(i);
        boolean between = meals != null && scan.tokens.is(i - 1, "between")
                && scan.tokens.is(meals.next(), "and", "&", "+", "/");
        if (between && scan.schedules.dayTimes.timesOfDay(meals.next() + 1) != null) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "between meals and at bedtime"
        }
        if (meals != null && meals.phrase().each() && NoteRules.isAddedToSchedule(scan, i)) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);                                    // "BID and after each meal"
        }
        return scan.dosing(meals);
    }

    /** {@code while awake}. */
    static int wakingHours(SigPhraseScan scan, int i) {
        Schedule known = scan.last(Schedule.class);
        if (scan.tokens.is(i, "day") && scan.tokens.is(i + 1, "and", "&") && scan.tokens.is(i + 2, "night")) {
            if (known == null) {
                scan.doubt(SigDoubt.UNREAD_SCHEDULING_WORD, i);                    // "1 tab day and night"
            }
            scan.enter(Mode.REMARK);                                               // "every 4 hours day and night"
            return i + 3;
        }
        int next = scan.notes.wakingHours(i, known != null && known.isHourly());
        if (next > 0) {
            scan.add(new SigPhrase.WakingHours());
        }
        return next;
    }

    /** {@code PRN}: what follows is usually the reason. */
    static int asNeeded(SigPhraseScan scan, int i) {
        int next = scan.doses.asNeeded(i);
        if (next > 0) {
            boolean joined = scan.tokens.is(i - 1, "and", "&", "+", "plus")
                    || scan.tokens.is(i - 1, "or") && !scan.has(SigPhrase.AsNeeded.class);
            int joint = scan.tokens.is(i - 2, ",") ? i - 2 : i - 1;
            // "BID and prn", "BID with food and as needed"
            boolean besides = joined && (scan.isScheduled() || scan.isRightAfterDosing(joint));
            scan.add(new SigPhrase.AsNeeded(besides));
            scan.enter(Mode.REMARK);
        }
        return next;
    }

    /** {@code biweekly (every 2 weeks)}, {@code biweekly on Mon and Thu}, {@code twice a week (biweekly)}. */
    private static boolean isBiweeklyExplained(SigPhraseScan scan, int next) {
        PhraseMatch<Schedule> after = scan.schedules.schedule(scan.tokens.skip(next, "(", ",", "-", "=", "on"));
        return after != null && after.phrase().saysWhatBiweeklyIs()
                || scan.lastBeforeJoint() instanceof Schedule known && known.saysWhatBiweeklyIs();
    }

    /** {@code every morning before lunch}, {@code in the afternoon, after lunch}: when in that part of the day. */
    static int mealInPartOfDay(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean before = tokens.is(i, "before");
        boolean comma = scan.isAfterComma();
        boolean named = (before || tokens.is(i, "after")) && (comma || scan.last() instanceof Schedule)
                && scan.lastBeforeJoint() instanceof Schedule known && known.isMoments() && known.times() == 1;
        if (!named) {
            return NOT_MINE;
        }
        DayMoment part = scan.last(Schedule.class).moments().iterator().next();
        int meal = tokens.skip(i + 1, "the", "your");
        DayMoment.Part eaten = SigVocabulary.DAY_PARTS.get(tokens.at(meal).word());
        boolean early = part == DayMoment.Part.MORNING && before && eaten == DayMoment.Part.NOON;
        boolean late = part == DayMoment.Part.AFTERNOON
                && eaten == (before ? DayMoment.Part.EVENING : DayMoment.Part.NOON);
        boolean listed = comma && tokens.is(meal + 1, "and", "&", "+", ",")
                && scan.schedules.dayTimes.timesOfDay(tokens.skip(meal + 1, "and", "&", "+", ",")) != null;
        if (listed || !early && !late) {
            return NOT_MINE;
        }
        if (early && comma) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "in the morning, before lunch"
        }
        return meal + 1;
    }

    /** {@code BID}, {@code every 6 hours}, {@code at bedtime}, {@code Mon, Wed, Fri}. */
    static int schedule(SigPhraseScan scan, int i) {
        if (scan.tokens.is(i, "sleep")) {
            return sleep(scan, i);
        }
        int complaint = timeOfComplaint(scan, i);
        if (complaint > 0) {
            return complaint;
        }
        int everyDay = scan.schedules.everyDay(i);
        if (everyDay > 0 && scan.schedules.dayTimes.listsTimes(everyDay)) {
            scan.enter(Mode.DOSING);
            return everyDay;                                                       // "daily with breakfast and supper"
        }
        boolean apart = scan.mode() == Mode.REMARK || scan.tokens.in(i - 1, SigVocabulary.HOLDERS);
        if (everyDay > i + 1 && apart && isSaidOfTheDays(scan, everyDay)) {
            return everyDay;                                                       // "BID with a spacer every day"
        }
        // "1 patch (0.4 mg/24 h) twice a week": how fast the patch gives off its drug.
        boolean rate = scan.product.is(ProductForm.Trait.PATCH) && scan.tokens.is(i, "/", "per")
                && scan.tokens.isNumber(i + 1);
        PhraseMatch<Schedule> schedule = rate ? null : scan.schedules.schedule(i);
        if (schedule != null && schedule.phrase().doubt() == SigDoubt.BIWEEKLY
                && isBiweeklyExplained(scan, schedule.next())) {
            return schedule.next();
        }
        if (schedule != null && isRateOfUnreadNumber(scan, i)) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i);
            return schedule.next();
        }
        if (schedule != null && (isVagueWeekly(scan, i) || isHoursAfterSupper(scan, i, schedule.phrase()))) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        }
        if (schedule != null && scan.tokens.is(schedule.next() - 1, "eve") && scan.product.is(ProductForm.Trait.EYE)
                && !scan.has(Site.class)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "1 drop each eve": eye or evening
        }
        if (schedule != null && isAfterTechnique(scan, i)) {
            scan.dropJoint();
        }
        return scan.dosing(schedule == null ? dosesADay(scan, i) : schedule);
    }

    /** {@code BID with food every day}: the days of a schedule that says how often a day, with no other dose near. */
    private static boolean isSaidOfTheDays(SigPhraseScan scan, int next) {
        Schedule often = scan.last(Schedule.class);
        boolean several = often != null && often.days() == 1 && often.times() > 1;
        List<SigPhrase> after = !several ? List.of()
                : scan.phrases().subList(scan.phrases().lastIndexOf(often) + 1, scan.phrases().size());
        return several && after.stream().noneMatch(phrase -> phrase instanceof Dose || phrase instanceof Course
                || phrase instanceof SigPhrase.Joint) && !scan.doses.opensDose(next);
    }

    /** {@code 1 g and rub in BID}, {@code 1 tab and a glass of water daily}: how often the dose itself is used. */
    private static boolean isAfterTechnique(SigPhraseScan scan, int i) {
        if (scan.mode() != Mode.REMARK || !(scan.lastBeforeJoint() instanceof Dose)
                || !(scan.last() instanceof SigPhrase.Joint joint) || joint.link() != Link.AND) {
            return false;
        }
        int and = i - 1;
        while (and > 0 && !scan.tokens.is(and, "and", "&", "+", "plus")) {
            and--;
        }
        return and < i - 1 && !scan.tokens.in(and + 1, SigVocabulary.PREPOSITIONS);
    }

    /** {@code at supper, 1 hour before bed}: one dose or two. */
    private static boolean isHoursAfterSupper(SigPhraseScan scan, int i, Schedule stated) {
        boolean hours = scan.tokens.is(i, "before") && scan.tokens.in(i - 1, SigVocabulary.HOUR_WORDS);
        return hours && scan.last() instanceof SigPhrase.Joint joint && joint.link() == Link.COMMA
                && scan.lastBeforeJoint() instanceof Schedule known && known.isMoments() && stated.isMoments()
                && !known.moments().equals(stated.moments()) && known.namesTimesOf(stated);
    }

    /** {@code qhs weekly}: every night or once a week; {@code x 14 days weekly}: how often is it taken? */
    private static boolean isVagueWeekly(SigPhraseScan scan, int i) {
        SigPhrase before = scan.last();
        return scan.tokens.is(i, "weekly")
                && (before instanceof Schedule && scan.tokens.is(i - 1, "qhs", "qam", "qpm", "nightly")
                || before instanceof Course length && length.unitDays() == 1 && !scan.has(Schedule.class));
    }

    /** {@code 1 tab for sleep}, {@code 1 tab prn sleep}. In {@code for anxiety and sleep} it names no time. */
    private static int sleep(SigPhraseScan scan, int i) {
        boolean purpose = scan.tokens.is(i - 1, "for") || scan.last() instanceof SigPhrase.AsNeeded;
        if (purpose && !scan.isScheduled()) {
            return scan.dosing(new PhraseMatch<>(new SigPhrase.ForSleep(), i + 1));
        }
        if (scan.tokens.is(i + 1, "on", "with", "in", "upright")) {
            scan.openNote(false, false);                                           // "Sleep on your left side"
        } else {
            scan.enter(Mode.REMARK);
        }
        return i + 1;
    }

    /**
     * {@code BID for pain at night}, {@code QID prn cough at bedtime}: when the complaint comes, not when the dose is
     * taken. In {@code BID for nausea in the morning and at bedtime} the times are those of the doses.
     */
    private static int timeOfComplaint(SigPhraseScan scan, int i) {
        boolean beside = scan.mode() == Mode.REMARK && scan.isAfterPreposition()
                && ComplaintWords.contains(scan.tokens.at(i - 1).word());
        Schedule often = beside ? scan.last(Schedule.class) : null;
        boolean daily = often != null && often.isDailyRate();
        PhraseMatch<Schedule> time = daily ? scan.schedules.dayTimes.timesOfDay(i) : null;
        boolean one = time != null && time.phrase().times() == 1 && often.times() > 1
                && !scan.tokens.is(time.next(), "and", "&", "+", ",", "/");
        return one ? time.next() : NOT_MINE;
    }

    /** {@code Take one 3/day}: the number that was not read says how often, so {@code /day} is not once a day. */
    private static boolean isRateOfUnreadNumber(SigPhraseScan scan, int i) {
        return scan.tokens.is(i, "/") && scan.tokens.isNumber(i - 1) && scan.last() instanceof SigPhrase.Doubtful;
    }

    /**
     * {@code 1 tab 2/day}, {@code 1 tab po 2/day}, {@code 1 tab, 2 per day}: how often, right after the dose. A number
     * that is not larger may be a part of the dose, as in {@code 14 tablets, 2 per day}.
     */
    private static PhraseMatch<Schedule> dosesADay(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> often = scan.schedules.dosesADay(i);
        Dose dose = often == null ? null : scan.untimedDose();
        boolean comma = scan.isAfterComma();
        boolean route = scan.lastBeforeJoint() instanceof SigPhrase.Route;
        SigToken end = scan.tokens.at(comma ? i - 2 : i - 1);
        boolean beside = dose != null && (comma || scan.last() == dose || scan.last() instanceof SigPhrase.Route)
                && (route || end.isNumber() || end.is(")", "*", "spoon", "spoons") || DoseUnit.of(end.word()) != null);
        // "500 mg 2 per day" may be two tablets a day
        boolean counted = beside && (dose.unit().isCounted() || !comma && scan.tokens.is(often.next() - 2, "/"));
        ExactAmount times = counted ? ExactAmount.of(often.phrase().times()) : null;
        boolean more = counted && (times.isAbove(dose.max()) || times.sameValue(ExactAmount.ONE)
                && dose.max().sameValue(ExactAmount.ONE) || !dose.unit().isCounted());
        if (more && (comma || scan.tokens.is(often.next() - 2, "per")) && mayCountUnits(dose, times)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        }
        return more ? often : null;
    }

    /** {@code 2 tabs, 4 per day}: four times two tablets, or four tablets. */
    private static boolean mayCountUnits(Dose dose, ExactAmount times) {
        return dose.unit().isCounted() && dose.max().isAbove(ExactAmount.ONE)
                && (!dose.isFixed() || times.dividedBy(dose.max()).wholeValue() > 0);
    }

    /**
     * {@code BID (1-0-1)}: how many in the morning, at noon and in the evening. The notation is only checked against a
     * daily schedule written before it; alone it is not read.
     */
    static int countsThroughTheDay(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        List<ExactAmount> counts = new ArrayList<>();
        int at = i;
        boolean more = true;
        while (more && counts.size() <= MOST_COUNTS && tokens.isNumber(at)
                && !tokens.at(at).value().isAbove(MOST_AT_A_TIME)) {
            counts.add(tokens.at(at).value());
            more = tokens.is(at + 1, "-", "+") && tokens.isNumber(at + 2);
            at = more ? at + 2 : at + 1;
        }
        if (more || counts.size() < MOST_COUNTS - 1 || counts.size() > MOST_COUNTS) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        Dose dose = scan.last(Dose.class);
        counts.removeIf(ExactAmount::isZero);
        boolean oneEach = !counts.isEmpty() && counts.stream().allMatch(count -> count.sameValue(counts.getFirst()))
                && (counts.getFirst().sameValue(ExactAmount.ONE) || dose != null && dose.unit().isCounted()
                        && dose.max().sameValue(counts.getFirst()));
        if (often == null || !often.isDailyRate() || often.times() != counts.size() || !oneEach) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i);
        }
        scan.enterDosingUnlessNote();
        return at;
    }

    /** {@code TID (8 h)}, {@code BID, 12 hours}: the hours between two doses. A patch is worn for so many hours. */
    static int hoursBetween(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int hours = tokens.isNumber(i) && tokens.in(i + 1, SigVocabulary.HOUR_WORDS) ? tokens.at(i).wholeValue() : 0;
        boolean alone = tokens.is(i - 1, "(", ",", ":")
                && (tokens.isEnd(i + 2) || tokens.is(i + 2, ")", ",", ";", ".", "x", "for"));
        boolean restated = scan.lastBeforeJoint() instanceof Schedule || tokens.is(i - 1, ":")
                && scan.has(Schedule.class);
        return hours > 0 && alone && restated && !scan.product.is(ProductForm.Trait.PATCH)
                ? scan.dosing(Schedule.everyHours(hours), i + 2) : NOT_MINE;
    }

    // ---- where and how

    /** {@code take}, {@code apply}: an amount is expected next. */
    static int method(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean drinking = tokens.is(i, "drink") && !scan.hasStarted() && scan.doses.dose(i + 1) == null;
        boolean unit = tokens.is(i, "spray") && scan.mode() == Mode.DOSING;
        if (!tokens.in(i, SigVocabulary.METHODS) || tokens.is(i, "dose") || drinking || unit) {
            return NOT_MINE;
        }
        int next = tokens.is(i + 1, "up") && tokens.is(i + 2, "to") ? i + 3 : i + 1;
        if (tokens.is(i, "took")) {
            scan.doubt(SigDoubt.UNKNOWN_WORD, i);                                  // a report, not an instruction
        }
        // "gargle with 15 mL"
        next = tokens.in(i, SigVocabulary.TECHNIQUES) && tokens.is(i + 1, "with") && scan.doses.dose(i + 2) != null
                ? i + 2 : next;
        return verb(scan, i, next);
    }

    /**
     * {@code crush 1 tablet}, {@code mix contents of 1 packet}: a verb of preparation with an amount opens the dose.
     */
    static int preparation(SigPhraseScan scan, int i) {
        int dose = scan.tokens.skip(i + 1, "the", "contents", "of");
        boolean opens = scan.isIn(Mode.OPENING, Mode.CONTINUING) && !scan.hasStarted() && scan.tokens.in(i, PREPARING)
                && scan.doses.dose(dose) != null;
        return opens ? verb(scan, i, dose) : NOT_MINE;
    }

    private static int verb(SigPhraseScan scan, int i, int next) {
        scan.expectDoseAt(next);
        return scan.dosing(SigPhrase.Method.of(scan.tokens.at(i)), next);
    }

    /** {@code 1 tab daily, after 1 week 2 tabs daily}: so long for this step, and then the next one. */
    static int nextStepAfter(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        PhraseMatch<Course> length = tokens.is(i, "after") && scan.isScheduled() && !scan.hasLength()
                ? scan.courses.plainLength(i + 1) : null;
        if (length == null) {
            return NOT_MINE;
        }
        int at = tokens.skip(length.next(), ",", "increase", "increased", "change", "decrease", "reduce", "go", "up",
                "down", "take", "to");
        if (!scan.doses.opensDose(at)) {
            return NOT_MINE;
        }
        scan.dropJoint();
        scan.add(length.phrase());
        scan.join(Link.THEN);
        scan.openStep(i);
        scan.open();
        return tokens.skip(length.next(), ",");
    }

    /** {@code 1 tab one day, 2 tabs the next}: two doses that take turns. */
    static int takingTurns(SigPhraseScan scan, int i) {
        AlternatingDoseParser.Turns turns = !scan.has(Dose.class) || scan.isAfterThen()
                ? scan.alternatingDoses.turns(i) : null;
        if (turns == null) {
            return NOT_MINE;
        }
        if (turns.route() != null) {
            scan.add(turns.route());
        }
        scan.endThen();
        scan.add(turns.first());
        scan.add(Schedule.everyDays(2));
        scan.join(Link.AND);
        scan.add(turns.second());
        return scan.dosing(Schedule.daysBetween(), turns.next());
    }

    /** {@code alternating nostrils}. */
    static int alternatingSites(SigPhraseScan scan, int i) {
        if (!scan.tokens.is(i, "alternate", "alternating")) {
            return NOT_MINE;
        }
        PhraseMatch<Site> place = scan.sites.site(i);
        if (place == null && !scan.tokens.is(i + 1, "between")) {
            return NOT_MINE;
        }
        if (place != null) {
            scan.add(place.phrase());
        }
        scan.enter(Mode.REMARK);
        return i + 2;
    }

    /**
     * {@code OD} as the right eye. In {@code 1 OD x 7 days} for a solution, which may be eye drops, neither {@code 1}
     * nor {@code OD} says what it means.
     */
    static int rightEye(SigPhraseScan scan, int i) {
        SiteParser.Od od = scan.sites.od(i);
        boolean bare = od == SiteParser.Od.ONCE_DAILY && scan.product.is(ProductForm.Trait.LIQUID)
                && !scan.product.is(ProductForm.Trait.ORAL) && !scan.has(SigPhrase.Method.class)
                && scan.last() instanceof Dose dose && dose.unit() == DoseUnit.UNSTATED;
        if (bare) {
            scan.doubt(SigDoubt.UNIT_MISSING, i);
        }
        return switch (od) {
            case RIGHT_EYE -> scan.dosing(scan.sites.site(i));
            case EITHER -> {
                if (endsTaper(scan, i)) {
                    yield scan.dosing(Schedule.rate(1, 1), i + 1);
                }
                scan.doubt(SigDoubt.RIGHT_EYE_OR_DAILY, i);
                scan.enter(Mode.DOSING);
                yield i + 1;
            }
            case ONCE_DAILY, OTHER_WORD -> NOT_MINE;
        };
    }

    /**
     * {@code QID x 7 days, TID x 7 days, BID x 7 days, OD x 7 days}: after two steps or more that fall from one to the
     * next, {@code OD} with a length is once a day. {@code 1 drop OD x 7 days} may still name the eye.
     */
    private static boolean endsTaper(SigPhraseScan scan, int i) {
        if (scan.last() instanceof Dose || scan.last() instanceof Site) {
            return false;
        }
        Schedule open = null;
        int last = Integer.MAX_VALUE;
        int steps = 0;
        for (SigPhrase phrase : scan.phrases()) {
            if (phrase instanceof Schedule schedule) {
                open = schedule;
            } else if (phrase instanceof Course && open != null) {
                if (!open.isDailyRate() || open.times() >= last) {
                    return false;
                }
                last = open.times();
                open = null;
                steps++;
            }
        }
        return steps > 1 && last > 1 && open == null && scan.courses.course(i + 1, true) != null;
    }

    /**
     * The place of a complaint beside a dose that is swallowed: {@code 1 tab BID for left ear infection},
     * {@code 1 tab BID (right knee)}. {@code 1 tab in both eyes} is a mistake and left to the next rule.
     */
    static int placeOfComplaint(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean posture = tokens.is(i, "on") && tokens.is(i - 1, "lie", "lay", "lying", "sleep", "sleeping", "stay");
        boolean reason = posture || scan.isAfterPreposition() || scan.hasUnexplained() || isBesideReason(tokens, i);
        boolean goesThere = scan.last() instanceof Dose || tokens.is(i, "to", "in", "into", "on", "onto");
        if (!reason && goesThere) {
            return NOT_MINE;
        }
        int at = tokens.is(i, "for", "of", "to", "in", "into", "on", "onto") ? i + 1 : i;
        int next = ComplaintWords.partOfBody(tokens, at);
        PhraseMatch<Site> site = scan.sites.site(i);
        boolean ofDrops = next < 0 || tokens.is(next - 1, SITES_OF_DROPS) || tokens.is(next - 2, SITES_OF_DROPS);
        if (next < 0 && site == null || !posture && !isSwallowed(scan, ofDrops)) {
            return NOT_MINE;
        }
        if (!reason && ofDrops && site != null && (next < 0 || tokens.is(at, "both", "each", "bilateral"))) {
            scan.doubt(SigDoubt.SITE_OF_AN_ORAL_PRODUCT, i);                    // "1 cap q6h OU", "1 tab BID both eyes"
            return scan.dosing(site);
        }
        scan.enter(Mode.REMARK);
        if (reason) {
            scan.openRemark();
        }
        return next < 0 ? site.next() : next;
    }

    /** {@code for infected toe}, {@code conjunctivitis OU}, {@code pain (both ears)}. */
    private static boolean isBesideReason(SigTokens tokens, int i) {
        int before = tokens.is(i - 1, "(") ? i - 2 : i - 1;
        return tokens.is(i, "for", "of") || tokens.is(i - 1, "for", "of")
                || ComplaintWords.contains(tokens.at(before).word());
    }

    /** {@code 12 hours on, 12 hours off}: a patch that is worn for a part of every day. */
    static int wornEveryDay(SigPhraseScan scan, int i) {
        boolean open = scan.product.is(ProductForm.Trait.PATCH) && scan.hasStarted() && !scan.isScheduled();
        return scan.dosing(Schedule.rate(1, 1), open ? scan.notes.partsOfADay(i) : NOT_MINE);
    }

    /**
     * {@code 8 am - 8 pm}: a patch is worn that long. A tablet may be taken at both times, or at any time between them.
     */
    static int betweenTwoTimes(SigPhraseScan scan, int i) {
        int next = scan.hasStarted() ? scan.schedules.dayTimes.fromTo(i) : NOT_MINE;
        Schedule often = scan.last(Schedule.class);
        if (next < 0 || often != null && often.isDailyRate() && often.times() > 1) {
            return NOT_MINE;                                                      // "BID, 8 am - 8 pm", "every 4 hours"
        }
        if (!scan.product.is(ProductForm.Trait.PATCH)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        } else if (often == null) {
            return scan.dosing(Schedule.rate(1, 1), next);
        }
        scan.enter(Mode.DOSING);
        return next;
    }

    /** {@code 1 patch, change every 72 hours}, {@code remove and replace weekly}: a new patch is put on that often. */
    static int patchChanged(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int verb = tokens.is(i, "remove") ? tokens.skip(i + 1, "it", "the", "old", "patch", "and", "&", "then") : i;
        if (!scan.product.is(ProductForm.Trait.PATCH) || !scan.has(Dose.class)
                || !tokens.is(verb, "change", "changed", "replace", "replaced", "reapply")) {
            return NOT_MINE;
        }
        PhraseMatch<Schedule> often = scan.schedules.schedule(tokens.skip(verb + 1, "it", "the", "your", "patch",
                "with", "by", "a", "new", "one"));
        Schedule known = scan.isAwaitingSchedule() ? null : scan.last(Schedule.class);
        if (often == null || often.phrase().isOnce() || known != null && !known.sameRate(often.phrase())) {
            return NOT_MINE;
        }
        if (known != null && !tokens.is(i, "remove") && known.isBeside(often.phrase(), false)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                // "at bedtime, change in the morning"
            return often.next();
        }
        scan.dropJoint();
        return scan.dosing(known == null ? often.phrase() : known, often.next());
    }

    /** {@code change patch every 72 hours}, {@code apply patch weekly}: one patch each time. */
    static int onePatch(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean verb = scan.product.is(ProductForm.Trait.PATCH) && !scan.hasStarted()
                && tokens.is(i, "change", "replace", "apply", "use", "wear", "place", "put");
        int patch = verb ? tokens.skip(i + 1, "the", "your", "a", "new", "one") : i;
        boolean on = scan.product.is(ProductForm.Trait.PATCH) && !scan.hasStarted() && scan.mode() == Mode.OPENING
                && tokens.is(i, "patch") && tokens.is(i + 1, "on");                // "patch on at 0800, off at 2000"
        if (!on && patch == i || !tokens.is(patch, "patch")) {
            return NOT_MINE;
        }
        return scan.dosing(Dose.of(ExactAmount.ONE, ExactAmount.ONE, DoseUnit.PATCH, false), patch + 1);
    }

    /** {@code in both eyes}, {@code to the left ear}, but not the complaint in {@code for dry eyes}. */
    static int site(SigPhraseScan scan, int i) {
        PhraseMatch<Site> site = scan.sites.site(i);
        if (site != null && scan.has(Schedule.class) && scan.tokens.is(site.next(), "syringing", "irrigation", "flush",
                "appointment", "exam", "surgery", "cleaning")) {
            scan.enter(Mode.REMARK);
            return site.next() + 1;                                                // "before your ear syringing"
        }
        boolean complaint = site != null && scan.isAfterPreposition() && site.phrase().side() == Site.Side.UNSTATED
                && site.next() == i + 1;
        if (complaint || site == null) {
            if (scan.tokens.is(i, "eyes") && goesIntoAnEye(scan) && !namesAnEye(scan)) {
                scan.doubt(SigDoubt.SITES_UNKNOWN, i);                             // "1 drop BID for dry eyes"
            }
            return NOT_MINE;
        }
        // "1 ou 2 times daily": both eyes, or the French "or"
        boolean either = site != null && scan.tokens.at(i).text().equals("ou") && scan.tokens.isNumber(i - 1)
                && scan.tokens.isNumber(i + 1) && scan.tokens.is(i + 2, "times", "x");
        if (either) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        }
        if (sharesAVial(scan, site.phrase())) {
            if (scan.tokens.is(i, "for")) {
                scan.add(new SigPhrase.WholeDose(false));                          // "1 vial for both eyes"
            } else {
                scan.doubt(SigDoubt.NUMBER_UNCLEAR, i);                            // "1 vial OU": one for both, or two
            }
        }
        return scan.dosing(site);
    }

    /** Whether one vial of drops goes into two eyes, and nothing said yet whether each eye gets its own. */
    private static boolean sharesAVial(SigPhraseScan scan, Site site) {
        Dose dose = scan.last(Dose.class);
        return dose != null && dose.unit() == DoseUnit.VIAL && site.places() == 2 && site.side() != Site.Side.EACH
                && !scan.has(SigPhrase.WholeDose.class);
    }

    private static boolean goesIntoAnEye(SigPhraseScan scan) {
        Dose dose = scan.last(Dose.class);
        return dose != null && (dose.unit() == DoseUnit.DROP || scan.product.is(ProductForm.Trait.EYE));
    }

    /** Whether the direction says anywhere into which eye the drops go: {@code OU}, {@code in the eyes}. */
    private static boolean namesAnEye(SigPhraseScan scan) {
        for (int at = 0; at < scan.tokens.size(); at++) {
            PhraseMatch<Site> site = scan.sites.site(at);
            if (site != null && (site.phrase().side() != Site.Side.UNSTATED || site.next() > at + 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether the dose is swallowed, so that a place in the reason for it is not where it goes.
     *
     * @param scan    SigPhraseScan the reader
     * @param ofDrops boolean whether drops or sprays could go to the place, so that a bare {@code 1} may be one of them
     */
    private static boolean isSwallowed(SigPhraseScan scan, boolean ofDrops) {
        boolean solid = scan.product.is(ProductForm.Trait.ORAL_SOLID);
        boolean local = scan.product.is(ProductForm.Trait.EYE) || scan.product.is(ProductForm.Trait.EAR)
                || scan.product.is(ProductForm.Trait.DROPS) || scan.product.is(ProductForm.Trait.TOPICAL)
                || scan.product.is(ProductForm.Trait.PATCH);
        Dose before = local ? null : scan.last(Dose.class);
        Dose dose = local || before != null ? before : scan.firstDose();
        SigPhrase.Method method = scan.last(SigPhrase.Method.class);
        if (dose == null) {
            return solid;
        }
        return switch (dose.unit()) {
            case TABLET, CAPSULE, MILLILITRE, MILLIGRAM, MICROGRAM, INTERNATIONAL_UNIT, MILLIEQUIVALENT,
                    MILLIMOLE -> true;
            case UNSTATED -> solid || (method == null ? !ofDrops : method.verb().equals("take"));
            case GRAM, DOSE, LOZENGE, SACHET, VIAL, APPLICATOR, APPLICATION, PIECE -> solid;
            default -> false;                                                      // drops, sprays, patches
        };
    }

    /** {@code one drop left eye and one drop right}: the other of the pair named before. */
    static int otherSide(SigPhraseScan scan, int i) {
        Site first = scan.last() instanceof Dose && scan.tokens.is(i, "left", "right") ? scan.last(Site.class) : null;
        Site.Side side = scan.tokens.is(i, "left") ? Site.Side.LEFT : Site.Side.RIGHT;
        Site other = first == null ? null : new Site(first.organ(), 1, side);
        boolean ends = scan.tokens.isEnd(i + 1) || scan.tokens.endsSentence(i + 1) || scan.tokens.is(i + 1, ",", ")")
                || scan.schedules.schedule(i + 1) != null || scan.courses.course(i + 1, false) != null;
        return other != null && ends && first.isOtherSideOf(other) ? scan.dosing(other, i + 1) : NOT_MINE;
    }

    /**
     * {@code to the affected area}, {@code to the knees}: the dose is put on the body. {@code 2 g to the knees} may be
     * for both together or for each of them.
     */
    static int bodyPart(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.is(i, "to", "on", "onto", "over") && scan.mode() != Mode.OPENING
                ? tokens.skip(i + 1, "the", "your", "both", "each", "affected") : i;
        if (at == i || !tokens.in(at, SigVocabulary.SKIN) && !tokens.in(at, SigVocabulary.LIMBS)
                || tokens.is(at + 1, "effect", "effects")) {
            return NOT_MINE;
        }
        // "for pain on the left side" and "sleep on your side" say nothing about where the dose goes.
        if (!scan.isAfterPreposition() && !scan.hasUnexplained()) {
            Dose dose = scan.last(Dose.class);
            boolean eachOrAll = dose != null && SigVocabulary.isSeveralLimbs(tokens.at(at).word())
                    && (dose.unit().isStrength() || dose.unit() == DoseUnit.PATCH);
            scan.add(eachOrAll ? new Site(Site.Organ.ELSEWHERE, Site.UNKNOWN, Site.Side.UNSTATED)
                    : new SigPhrase.OnBody());
        }
        scan.enter(Mode.REMARK);
        scan.openRemark();
        return at + 1;
    }

    /** {@code PO}, {@code by mouth}. */
    static int route(SigPhraseScan scan, int i) {
        return scan.dosing(scan.sites.route(i));
    }

    // ---- how much

    /** {@code 1 in the morning 2 at bedtime}: a second amount right after a time of day, with a time of its own. */
    static int doseAfterTime(SigPhraseScan scan, int i) {
        boolean afterTime = scan.mode() == Mode.DOSING && scan.last() instanceof Schedule before && before.isMoments();
        PhraseMatch<Dose> dose = afterTime ? scan.doses.bareDose(i) : null;
        if (dose == null || scan.schedules.dayTimes.timesOfDay(dose.next()) == null) {
            return NOT_MINE;
        }
        scan.join(Link.AND);
        return scan.dosing(dose);
    }

    /**
     * {@code Take 1 am and 2 pm}, {@code 4 capsules, 2 am and 2 pm}: small numbers before {@code am} and {@code pm} are
     * counts, not times on the clock, where a dose is expected or when they add up to the dose just written.
     */
    static int countsAtTimes(SigPhraseScan scan, int i) {
        List<DoseParser.CountAtTime> counts = scan.doses.countsAtTimes(i);
        if (counts.isEmpty()) {
            return NOT_MINE;
        }
        Dose said = scan.last(Dose.class);
        Schedule often = scan.last() instanceof Schedule schedule ? schedule : null;
        ExactAmount sum = counts.stream().map(DoseParser.CountAtTime::count)
                .reduce(ExactAmount.ZERO, ExactAmount::plus);
        if (isAmountAtTimes(said, scan.lastBeforeJoint(), counts)) {
            // "500 mg BID (1 am, 1 pm)": one unit has to hold the 500 mg
            ExactAmount count = counts.getFirst().count();
            scan.replace(said, Dose.of(count, count, DoseUnit.UNSTATED, false)
                    .withStrength(said.max(), said.unit(), Dose.Scope.TOTAL));
            return counts.getLast().time().next();
        }
        boolean restated = said != null && said.unit().isCounted()
                && sum.sameValue(often != null && often.isDailyRate() ? said.max().times(often.times()) : said.max());
        if (!restated && !scan.isDoseExpectedAt(i) && scan.hasStarted()) {
            return NOT_MINE;
        }
        if (restated && scan.lastBeforeJoint() instanceof Dose) {
            scan.dropLast();
        }
        for (DoseParser.CountAtTime each : counts) {
            if (each != counts.getFirst()) {
                scan.join(Link.AND);
            }
            scan.add(Dose.of(each.count(), each.count(), restated ? said.unit() : DoseUnit.UNSTATED, false));
            scan.add(each.time().phrase());
        }
        scan.enter(Mode.DOSING);
        return counts.getLast().time().next();
    }

    private static boolean isAmountAtTimes(Dose said, SigPhrase before, List<DoseParser.CountAtTime> counts) {
        return said != null && said.unit().isStrength() && said.isFixed() && said.strength() == null
                && before instanceof Schedule often && often.isDailyRate() && often.times() == counts.size()
                && counts.stream().allMatch(each -> each.count().sameValue(counts.getFirst().count()));
    }

    /**
     * {@code thin layer}, {@code pea-sized amount}, {@code 2 fingertip units}: no measure.
     * {@code 30 g (thin layer BID)} makes the weight the size of the tube.
     */
    static int roughAmount(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        AmountParser.Range count = scan.amounts.range(i);
        int finger = count == null ? i : count.next();
        int ends = tokens.is(finger, "ftu", "ftus") ? finger + 1
                : tokens.is(finger, "fingertip", "fingertips") ? tokens.skip(finger + 1, "unit", "units", "amount") : i;
        if (ends > i) {                                                            // "2 fingertip units (1 g)"
            return besideRoughAmount(scan, i, ends);
        }
        int size = tokens.is(i, "a") ? i + 1 : i;
        int amount = tokens.skip(size + 1, "-", "size", "sized");
        if (!tokens.in(size, SigVocabulary.ROUGH_SIZES) || !tokens.in(amount, SigVocabulary.ROUGH_AMOUNTS)) {
            return NOT_MINE;
        }
        return besideRoughAmount(scan, i, amount + 1);
    }

    private static int besideRoughAmount(SigPhraseScan scan, int i, int next) {
        if (scan.tokens.is(i - 1, "(") && scan.lastBeforeJoint() instanceof Dose
                && scan.schedules.schedule(next) != null) {
            scan.doubt(SigDoubt.PACKAGE_SIZE, i);
        }
        scan.enter(Mode.REMARK);
        return next;
    }

    /**
     * {@code 500 mg 2 po tid}, {@code 500 mg po 2 tid}, {@code 500 mg, 2 daily}: a number between an amount of drug
     * and its schedule counts the tablets.
     */
    static int countBesideStrength(SigPhraseScan scan, int i) {
        Dose drug = scan.mode() == Mode.DOSING || scan.isAfterComma() ? scan.untimedDose() : null;
        PhraseMatch<Dose> count = drug != null && drug.unit().isStrength() && drug.strength() == null
                ? scan.doses.bareDose(i) : null;
        if (count == null) {
            return NOT_MINE;
        }
        PhraseMatch<SigPhrase.Route> route = scan.sites.route(count.next());
        int at = route == null ? count.next() : route.next();
        // "60 mcg, 2 weekly": two of them each week, or one every two weeks.
        boolean interval = scan.tokens.is(at, "weekly", "monthly") && !count.phrase().max().sameValue(ExactAmount.ONE);
        if (interval || scan.schedules.schedule(at) == null) {
            return NOT_MINE;
        }
        // "500 mg two per day" is 500 mg twice. "500 mg, 2 daily" is that too or 500 mg in two tablets, so it is
        // counted only when a tablet holds 500 mg.
        boolean times = scan.tokens.is(at, "per", "a", "an", "/", "daily")
                || scan.tokens.is(at, "every", "each")
                && (scan.tokens.is(at + 1, "1") || SigVocabulary.DAYS_IN.containsKey(scan.tokens.at(at + 1).word()));
        boolean each = times || !count.phrase().isFixed();                         // "5 mg, 1-2 at bedtime"
        scan.replace(drug, count.phrase().withStrength(drug.max(), drug.unit(),
                each ? Dose.Scope.EACH : Dose.Scope.UNSAID));
        scan.enter(Mode.DOSING);
        return count.next();
    }

    /** {@code 1-2 tabs}, and {@code 1} where a dose is expected. */
    static int dose(SigPhraseScan scan, int i) {
        Dose counted = scan.isAfterThen() ? null : scan.last(Dose.class);
        PhraseMatch<Dose> dose = counted != null && counted.unit().isCounted() && counted.strength() == null
                ? scan.doses.strengths(i) : null;                                  // "2 puffs BID, 160 mcg / 4.5 mcg"
        dose = dose == null ? scan.doses.dose(i) : dose;
        if (dose == null && (scan.isDoseExpectedAt(i) || scan.isIn(Mode.OPENING, Mode.CONTINUING))) {
            dose = scan.doses.bareDose(i);
            dose = dose == null && !scan.hasStarted() ? scan.doses.unitBeforeCount(i) : dose;
        }
        if (dose == null || dose.next() == i + 1 && scan.tokens.in(i + 1, SigVocabulary.OTHER_MEASURES)) {
            return NOT_MINE;
        }
        if (dose.phrase().unit() == DoseUnit.UNSTATED && scan.tokens.is(i - 1, "for") && !scan.hasStarted()
                && !isScheduledForALength(scan, dose.next())) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i);                                 // "for 10 twice daily"
        }
        DoseUnit unit = dose.phrase().unit();
        if (scan.isOfLiquid() && (unit == DoseUnit.TABLET || unit == DoseUnit.CAPSULE)) {
            scan.doubt(SigDoubt.UNIT_OF_ANOTHER_FORM, i);                          // "250 mg/5 mL PO 1/2 tablet"
        }
        boolean restated = scan.isRestating() && !scan.isAfterThen() && scan.lastBeforeJoint() instanceof Course
                && (scan.last() instanceof Course || scan.isAfterComma());
        if (restated) {                                                            // "BID (3-day course 1 tab BID)"
            scan.dropJoint();
            scan.join(SigPhrase.Link.BRACKET);
        }
        scan.endThen();
        return scan.dosing(dose);
    }

    /** {@code for one twice daily x 7 days}: the number after {@code for} is no length, because that is written. */
    private static boolean isScheduledForALength(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> often = scan.schedules.schedule(i);
        return often != null && scan.courses.course(often.next(), false) != null;
    }

    /** {@code vitamin D3}, and the word after {@code 1 tab of}, whatever name the direction uses for the product. */
    static int productName(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean of = tokens.is(i, "of") && scan.last() instanceof Dose dose && dose.unit().isCounted();
        int at = of ? i + 1 : i;
        int next = at + 1;
        if (tokens.is(at, "vitamin", "vit") && isVitaminLetter(tokens.at(at + 1).word())) {
            boolean number = tokens.at(at + 1).word().length() == 1 && tokens.isNumber(at + 2)
                    && tokens.isNumber(at + 3);
            next = number ? at + 3 : at + 2;                                       // "vitamin D 3 1000 units"
        } else if (!of || !scan.isUnknownWord(at) || SigVocabulary.isNearlyDosing(tokens.at(at).word())
                || Spelling.isNearly(tokens.at(at).word(), PARTS)) {
            return NOT_MINE;
        }
        next = tokens.is(next, "#") && tokens.isNumber(next + 1) ? next + 2 : next;
        if (scan.isDoseExpectedAt(i)) {
            scan.expectDoseAt(next);
        }
        return next;
    }

    /** {@code D}, {@code d3}, {@code b12}. */
    private static boolean isVitaminLetter(String word) {
        return !word.isEmpty() && word.charAt(0) >= 'a' && word.charAt(0) <= 'k'
                && word.chars().skip(1).allMatch(c -> c >= '0' && c <= '9');
    }
}
