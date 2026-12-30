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

import static io.github.carlos_emr.carlos.prescript.sig.SigPhraseScan.NOT_MINE;

import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Spec;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;
import io.github.carlos_emr.carlos.prescript.sig.SigToken.Kind;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Rules for the whole course: its length, its steps, its cycles and the number of doses in it.
 *
 * <p>A number that no rule can use leaves a {@link SigDoubt}, and so does a word that could change the amount: nothing
 * in a dosing clause is passed over in silence.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class CourseRules {

    /** More times of day than an amount is shared over. */
    private static final int MOST_PARTS = 6;
    /** Names of a dose that is taken once, before the others. */
    private static final Set<String> LOADING = Set.of("loading", "initial", "starting");
    private static final Set<String> LONGER_COURSE_WORDS = Set.of("may", "can", "continue", "extend", "prolong",
            "carry", "keep", "longer", "as");
    private static final Set<String> FIRST_DAY_WORDS = Set.of("on", "the", "for");
    private static final Set<String> DIVIDED_WORDS = Set.of("divided", "split", "div");

    static final Spec REST_DAY_SPEC = PhraseRuleTable.specWords("CourseRules.restDay",
            CourseRules::restDay, "rest", "repeat");
    static final Spec ORDINAL_DAY_SPEC = PhraseRuleTable.specWords("CourseRules.ordinalDay",
            CourseRules::ordinalDay, "the", "at", "of");
    static final Spec LENGTH_OF_ALL_STEPS_SPEC = PhraseRuleTable.specAny("CourseRules.lengthOfAllSteps",
            CourseRules::lengthOfAllSteps);
    static final Spec CYCLES_SPEC = PhraseRuleTable.specAny("CourseRules.cycles", CourseRules::cycles);
    static final Spec LONGER_COURSE_SPEC = PhraseRuleTable.specWords("CourseRules.longerCourse",
            CourseRules::longerCourse, LONGER_COURSE_WORDS);
    static final Spec AGAIN_SPEC = PhraseRuleTable.specWords("CourseRules.again",
            CourseRules::again, CourseParser.AGAIN_LEADERS);
    static final Spec DAYS_OFF_SPEC = PhraseRuleTable.specAny("CourseRules.daysOff", CourseRules::daysOff);
    static final Spec CYCLE_SPEC = PhraseRuleTable.specAny("CourseRules.cycle", CourseRules::cycle);
    static final Spec DOSES_OF_SPEC = PhraseRuleTable.specOn("CourseRules.dosesOf",
            CourseRules::dosesOf, Kind.NUMBER);
    static final Spec STEP_DOWN_SPEC = PhraseRuleTable.specWords("CourseRules.stepDown",
            CourseRules::stepDown, ConditionParser.STEP_DOWN_LEADERS);
    static final Spec STEP_NUMBER_SPEC = PhraseRuleTable.specWords("CourseRules.stepNumber",
            CourseRules::stepNumber, "step");
    static final Spec STEP_NAME_SPEC = PhraseRuleTable.specWords("CourseRules.stepName",
            CourseRules::stepName, PhraseRuleTable.union(LOADING, "first", "maintenance"));
    static final Spec DAYS_OF_MONTH_SPEC = PhraseRuleTable.specAny("CourseRules.daysOfMonth",
            CourseRules::daysOfMonth);
    static final Spec FIRST_DAY_SPEC = PhraseRuleTable.specWords("CourseRules.firstDay",
            CourseRules::firstDay, FIRST_DAY_WORDS);
    static final Spec LISTED_DAYS_SPEC = PhraseRuleTable.specAny("CourseRules.listedDays", CourseRules::listedDays);
    static final Spec UNCOUNTED_DAYS_SPEC = PhraseRuleTable.specAny("CourseRules.uncountedDays",
            CourseRules::uncountedDays);
    static final Spec NUMBERED_DAYS_SPEC = PhraseRuleTable.specAny("CourseRules.numberedDays",
            CourseRules::numberedDays);
    static final Spec LENGTH_TO_LAST_SPEC = PhraseRuleTable.specWords("CourseRules.lengthToLast",
            CourseRules::lengthToLast, CourseParser.TO_LAST_LEADERS);
    static final Spec LENGTH_TO_COMPLETE_SPEC = PhraseRuleTable.specWords("CourseRules.lengthToComplete",
            CourseRules::lengthToComplete, CourseParser.TO_COMPLETE_LEADERS);
    static final Spec SINGLE_DOSE_SPEC = PhraseRuleTable.specWordsAnd("CourseRules.singleDose",
            CourseRules::singleDose, PhraseRuleTable.NUMBER_ONLY,
            PhraseRuleTable.union(LOADING, "as", "in", "for", "a", "an", "the", "first", "single"));
    static final Spec DIVIDED_THROUGH_THE_DAY_SPEC = PhraseRuleTable.specWords("CourseRules.dividedThroughTheDay",
            CourseRules::dividedThroughTheDay, PhraseRuleTable.union(DIVIDED_WORDS, "in"));
    static final Spec DIVIDED_DOSES_SPEC = PhraseRuleTable.specWordsAnd("CourseRules.dividedDoses",
            CourseRules::dividedDoses, PhraseRuleTable.NUMBER_ONLY,
            "in", "as", "into", "equally", "equal", "evenly", "divided", "split");
    static final Spec TIMES_ONE_SPEC = PhraseRuleTable.specWords("CourseRules.timesOne",
            CourseRules::timesOne, "x");
    static final Spec COUNT_OF_DOSES_SPEC = PhraseRuleTable.specOn("CourseRules.countOfDoses",
            CourseRules::countOfDoses, Kind.NUMBER);
    static final Spec DOSE_COUNT_SPEC = PhraseRuleTable.specAny("CourseRules.doseCount", CourseRules::doseCount);
    static final Spec LENGTH_OF_ALL_DOSES_SPEC = PhraseRuleTable.specAny("CourseRules.lengthOfAllDoses",
            CourseRules::lengthOfAllDoses);
    static final Spec COURSE_SPEC = PhraseRuleTable.specAny("CourseRules.course", CourseRules::course);

    private CourseRules() {
    }

    /** {@code x 3 cycles}. */
    static int cycles(SigPhraseScan scan, int i) {
        int each = scan.lastBeforeJoint() instanceof Course ? scan.cycles.inEachCycle(i) : NOT_MINE;
        if (each > 0) {
            return each;                                                           // "x 5 days each cycle x 3 cycles"
        }
        PhraseMatch<SigPhrase.Cycles> cycles = scan.cycles.cycles(i);
        if (cycles == null || scan.isPrescribed()) {
            if (cycles != null && (startsNextPhase(scan.tokens, cycles.next()) || hasEarlierCycle(scan))) {
                if (scan.lastBeforeJoint() instanceof SigPhrase.DaysOff off) {
                    scan.dropLast();
                    return repeatPhase(scan, off.days(), cycles.phrase().count(), i, cycles.next());
                }
                // Only the preceding pattern can repeat here. A count without a period has no safe scope.
                scan.doubt(SigDoubt.BOUNDARY_WORDS, i, cycles.next());
                return cycles.next();
            }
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
        PhraseMatch<SigPhrase.Again> match = scan.hasStarted() && scan.isPrescribed() ? scan.courses.again(i) : null;
        boolean ofCourse = scan.lastBeforeJoint() instanceof Course
                || scan.lastBeforeJoint() instanceof SigPhrase.DaysOff;
        return match == null && ofCourse && scan.tokens.is(i, "repeat") ? repeatedFor(scan, i)
                : scan.dosing(match);
    }

    /**
     * {@code x 21 days, then 7 days off, repeat for 12 weeks}: the length of all cycles. Without days off, or with a
     * period that does not fit them, nobody can tell how often the course comes back.
     */
    private static int repeatedFor(SigPhraseScan scan, int i) {
        int often = scan.tokens.skip(i + 1, "the", "this", "same", "cycle", "course", "treatment");
        PhraseMatch<Schedule> period = scan.schedules.schedule(often);
        boolean plain = period == null || period.phrase().isEveryFewDays();
        int length = period == null ? often : period.next();
        if (!plain || !scan.tokens.is(length, "for", "x", "over") || scan.courses.course(length, false) == null) {
            return NOT_MINE;
        }
        Course on = scan.last(Course.class);
        boolean fits = scan.lastBeforeJoint() instanceof SigPhrase.DaysOff off && on != null && (period == null
                || on.days().plus(ExactAmount.of(off.days())).sameValue(ExactAmount.of(period.phrase().days())));
        if (!fits) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);
            return scan.courses.course(length, false).next();
        }
        scan.enter(Mode.DOSING);
        return length;
    }

    /** A numbered rest day completes each cycle, including the final one. "Twice more" excludes the first. */
    static int restDay(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (scan.lastBeforeJoint() instanceof SigPhrase.DaysOff off && extraCycles(tokens, i) > 0) {
            scan.dropLast();
            return repeatPhase(scan, off.days(), 1 + extraCycles(tokens, i), i, i + 5);
        }
        if (!(scan.lastBeforeJoint() instanceof Course course)) {
            return NOT_MINE;
        }
        if (tokens.is(i, "repeat") && tokens.is(i + 1, "this", "the")
                && (tokens.is(i + 2, "cycle") || tokens.is(i + 2, "course") && tokens.is(i + 4, "more"))) {
            scan.doubt(SigDoubt.BOUNDARY_WORDS, i, i + 3);
            return i + 3;
        }
        if (tokens.is(i, "rest") && tokens.isNumber(i + 1) && extraCycles(tokens, tokens.skip(i + 2, ",")) > 0) {
            // "rest 3" does not distinguish day 3 from three days off.
            scan.doubt(SigDoubt.BOUNDARY_WORDS, i, i + 2);
            return i + 2;
        }
        if (!tokens.is(i, "rest") || !tokens.is(i + 1, "day")) {
            return NOT_MINE;
        }
        if (!tokens.isNumber(i + 2)) {
            scan.doubt(SigDoubt.BOUNDARY_WORDS, i, i + 2);
            return i + 2;
        }
        int at = tokens.skip(i + 3, ",");
        int more = extraCycles(tokens, at);
        boolean terminal = tokens.isEnd(tokens.skip(at + 5, "."));
        if (more > 0 && !scan.hasSteps()
                && !scan.has(SigPhrase.Cycles.class)
                && tokens.at(i + 2).wholeValue() == course.days().wholeValue() + 1
                && sameActivePeriod(scan, course)
                && (course.counted() == Course.Counted.TIME
                        || course.eachDay() && scan.cycles.lastDayBefore(i) == course.days().wholeValue())) {
            if (!terminal) {
                return repeatPhase(scan, 1, 1 + more, i, at + 5);
            }
            scan.add(new SigPhrase.DaysOff(1));
            return scan.dosing(new SigPhrase.Cycles(1 + more), at + 5);
        }
        scan.doubt(SigDoubt.BOUNDARY_WORDS, i, i + 3);
        return i + 3;
    }

    /** A morning and an evening dose joined by "and" can carry separate lengths within a single step. */
    private static boolean sameActivePeriod(SigPhraseScan scan, Course last) {
        return scan.phrases().stream().filter(Course.class::isInstance).map(Course.class::cast)
                .allMatch(part -> part.offset() == 0 && part.days().sameValue(last.days()));
    }

    private static int extraCycles(SigTokens tokens, int at) {
        if (tokens.is(at, "repeat") && tokens.is(at + 1, "this", "the") && tokens.is(at + 2, "cycle")
                && tokens.is(at + 4, "more")) {
            return tokens.is(at + 3, "twice") ? 2 : tokens.is(at + 3, "once") ? 1 : 0;
        }
        return 0;
    }

    private static boolean hasEarlierCycle(SigPhraseScan scan) {
        return scan.hasSteps() && scan.phrases().stream().anyMatch(phrase ->
                phrase instanceof Course course && course.counted() == Course.Counted.REPEATED_PHASE);
    }

    private static boolean startsNextPhase(SigTokens tokens, int next) {
        return tokens.is(tokens.skip(next, ".", ",", ";"), "then");
    }

    /**
     * Bind a complete on/off pattern before reading the next dose. A global cycle count would
     * multiply later phases and leave an explicit course total unaware of the intervening rest days.
     */
    private static int repeatPhase(SigPhraseScan scan, int off, int count, int start, int next) {
        Course course = scan.last(Course.class);
        Schedule rate = scan.last(Schedule.class);
        int on = course == null ? 0 : course.days().wholeValue();
        long period = (long) on + off;
        boolean boundary = scan.tokens.isEnd(scan.tokens.skip(next, ".")) || startsNextPhase(scan.tokens, next);
        if (boundary && on > 0 && period * count <= Timetable.LONGEST.wholeValue()
                && (course.counted() == Course.Counted.TIME || course.eachDay())
                && rate != null && (rate.isDailyRate() || rate.isMoments())
                && singleRepeatedDose(scan) && !scan.has(SigPhrase.Cycles.class)
                && !scan.isConditional() && !scan.has(SigPhrase.AsNeeded.class)) {
            Schedule pattern = ScheduleCombiner.with(rate, Schedule.cycle(on, (int) period));
            if (pattern != null) {
                scan.replace(rate, pattern);
                ExactAmount elapsed = ExactAmount.of(period * count);
                scan.replace(course, new Course(elapsed, elapsed, 1, Course.Counted.REPEATED_PHASE));
                scan.enter(Mode.DOSING);
                return next;
            }
        }
        scan.doubt(SigDoubt.BOUNDARY_WORDS, start, next);
        return next;
    }

    /** The off interval can itself follow "then". Do not cross an earlier treatment step. */
    private static boolean singleRepeatedDose(SigPhraseScan scan) {
        int doses = 0;
        int schedules = 0;
        int lengths = 0;
        for (SigPhrase phrase : scan.phrases()) {
            if (phrase instanceof Course course && course.counted() == Course.Counted.REPEATED_PHASE) {
                doses = 0;
                schedules = 0;
                lengths = 0;
            } else if (phrase instanceof Dose) {
                doses++;
            } else if (phrase instanceof Schedule) {
                schedules++;
            } else if (phrase instanceof Course && doses > 0) {
                lengths++;
            }
        }
        return doses == 1 && schedules == 1 && lengths == 1;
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
        boolean week = cycle != null && cycle.phrase().days() == 7;                // "Check BP 3 days per week"
        if (cycle == null || week && scan.mode() == Mode.NOTE) {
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
        boolean first = !scan.has(Dose.class) && (tokens.in(i, LOADING) || tokens.is(i, "first"));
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

    /** A numbered day must follow the days already assigned. Never silently close a gap or overlap. */
    static int ordinalDay(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.isFrench() || !scan.hasSteps() && !scan.has(Course.class)) {
            return NOT_MINE;
        }
        boolean from = tokens.is(i, "at") && tokens.is(i + 1, "starting") && tokens.is(i + 2, "of");
        int at = from ? i + 3 : i + 1;
        boolean range = tokens.is(i, "of") && tokens.is(at, "day") && tokens.isNumber(at + 1)
                && tokens.is(at + 2, "at") && tokens.is(at + 3, "day") && tokens.isNumber(at + 4)
                && tokens.is(at + 5, "inclusive");
        int day = range ? tokens.at(at + 1).wholeValue() : ordinal(tokens, at);
        if (!range && (day == 0 || !tokens.is(at + 1, "day") || !from && !tokens.is(i, "the"))) {
            return NOT_MINE;
        }
        StepsRead read = StepsRead.of(scan);
        int next = at + (range ? 6 : 2);
        int end = range ? tokens.at(at + 4).wholeValue() : day;
        boolean header = from || range;
        if (!scan.hasSteps() || day < 2 || end < day || !read.days().sameValue(ExactAmount.of(day - 1))
                || (header ? !scan.isAfterThen() : !read.isOpen() || !read.isLater())) {
            scan.doubt(SigDoubt.BOUNDARY_WORDS, i, next);
        } else if (range) {
            scan.add(new SigPhrase.DayHeader(Course.of(ExactAmount.of(end - day + 1), 1).everyDay()));
            scan.enter(Mode.OPENING);
            scan.expectDoseAt(next);
        } else if (!from) {
            return scan.dosing(Course.of(ExactAmount.ONE, 1).everyDay(), next);
        }
        return next;
    }

    private static int ordinal(SigTokens tokens, int at) {
        return switch (tokens.at(at).word()) {
            case "second" -> 2;
            case "third" -> 3;
            case "fourth" -> 4;
            case "fifth" -> 5;
            default -> 0;
        };
    }

    /** {@code on the first day}, but not {@code after the first day}. */
    static int firstDay(SigPhraseScan scan, int i) {
        if (scan.tokens.is(i, "the") && scan.tokens.is(i - 1, "after", "before", "from", "since", "following",
                "starting", "start", "beyond", "past")) {
            return NOT_MINE;
        }
        int next = scan.tokens.in(i, FIRST_DAY_WORDS) ? scan.courses.firstDay(i) : NOT_MINE;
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
        boolean last = scan.cycles.isLastDay(i);
        if (last && (scan.has(Course.class) || scan.hasSteps()) && scan.cycles.lastDayBefore(i) == 0) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);                                   // "x 3 days, then daily until day 10"
        }
        int leftOut = last ? 0 : scan.cycles.daysLeftOut(i);
        if (leftOut < 0 && leftOut != CycleParser.NOT_COUNTED && scan.last(Course.class) != null) {
            int first = scan.tokens.is(i, "on") ? i + 2 : i + 1;
            int offset = scan.tokens.at(first).wholeValue() - 1;
            int start = scan.tokens.clauseStart(i);
            Course before = scan.last(Course.class);
            if (offset > 0 && before.eachDay() && before.days().wholeValue() == offset - leftOut) {
                // "days 1-3. Also ... days 2-4" has four elapsed days with an explicit addition.
                if (scan.tokens.is(start, "also") && scan.doses.opensDose(start + 1) && !scan.hasSteps()) {
                    return scan.dosing(days.phrase().startingAfter(offset), days.next());
                }
                scan.doubt(SigDoubt.BOUNDARY_WORDS, i, days.next());
            }
        }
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
        List<SigPhrase> after = scan.phrasesFromLast(Course.class);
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
        boolean series = scan.isPrescribed() && scan.hasOneDose() && !scan.isScheduled()
                && (tokens.is(i + 2, "series") || scan.events.series(i + 2, false) != null);
        if (series) {
            // "3 dose series at 0, 2 and 6 months"
            return scan.dosing(new SigPhrase.DoseCount(count), tokens.skip(i + 2, "series"));
        }
        boolean ends = tokens.isEnd(after) || tokens.is(after, ")", ",", ".", ";", "\n", "only", "total");
        // "BID x 10 days (20 doses)": both are kept, and the calculator withholds the number when they differ
        boolean afterALength = scan.lastBeforeJoint() instanceof Course && scan.last(Schedule.class) != null;
        Dose lastDose = scan.last(Dose.class);
        boolean canisterSize = !afterALength && !injections && tokens.is(i - 1, "(") && count >= 30
                && lastDose != null && (lastDose.unit() == DoseUnit.PUFF || lastDose.unit() == DoseUnit.SPRAY);
        if (canisterSize) {
            return NOT_MINE;                                                       // "2 puffs BID (200 dose)" canister
        }
        if (ends && (afterALength || scan.lastBeforeJoint() instanceof Schedule)) {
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
        boolean loading = tokens.in(at, LOADING) || one > i && tokens.is(at, "first");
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
            return scan.dosing(division(scan.last(Dose.class), tokens.at(i + 1).wholeValue(), ""), i + 3);
        }
        int at = tokens.is(i, "in", "as", "into") ? i + 1 : i;
        at = tokens.isNumber(at) ? at + 1 : at;
        at = tokens.skip(at, "equally", "equal", "evenly");
        int next = tokens.is(at, "divided", "split") ? tokens.skip(at + 1, "equal") : i;
        next = next > i && tokens.is(next, "in", "into") && tokens.isNumber(next + 1)
                ? tokens.skip(next + 2, "equal") : next;
        Dose daily = scan.last(Dose.class);
        if (daily == null || next <= i || !tokens.is(next, "dose", "doses")) {
            return NOT_MINE;
        }
        int portions = 0;
        for (int k = i; k < next; k++) {
            if (tokens.isNumber(k)) {
                portions = Math.max(0, tokens.at(k).wholeValue());
            }
        }
        return scan.dosing(division(daily, portions, ""), next + 1);
    }

    private static SigPhrase.Divided division(Dose dose, int portions, String frequency) {
        String unit = dose.unit().isStrength() ? dose.unit().symbol() : dose.unit().name();
        return new SigPhrase.Divided(new ParsedSig.Division(dose.max(), unit, portions, frequency));
    }

    /** {@code BID}, {@code am and hs}, {@code morning, noon and bedtime}: the times a day's amount is shared over. */
    private static PhraseMatch<Schedule> partsOfDay(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> part = scan.schedules.schedule(i);
        if (part == null || !part.phrase().isMoments()) {
            return part;
        }
        Set<DayMoment> moments = new LinkedHashSet<>();
        int next = i;
        for (int k = 0; k < MOST_PARTS && part != null && part.phrase().isMoments(); k++) {
            moments.addAll(part.phrase().moments());
            next = part.next();
            int more = scan.tokens.skip(next, ",", "and", "&", "+", "/");
            part = more > next ? scan.schedules.schedule(more) : null;
        }
        return new PhraseMatch<>(Schedule.at(moments), next);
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
        Schedule day = tokens.in(at, DIVIDED_WORDS) ? scan.last(Schedule.class) : null;
        Dose dose = scan.last(Dose.class);
        boolean daily = day != null && day.days() == 1 && day.times() == 1 && day.moments().isEmpty()
                && dose != null && dose.isFixed() && scan.hasOneDose() && !scan.has(Course.class);
        if (!daily) {
            return NOT_MINE;
        }
        int next = tokens.skip(at + 1, ".", "equally", "evenly", "doses");
        if (tokens.isEnd(next) || tokens.is(next, ",", ")", "x", "for")) {
            return scan.dosing(division(dose, 0, ""), next);                     // "4 tabs daily, divided"
        }
        PhraseMatch<Schedule> often = partsOfDay(scan, next);
        boolean parts = often != null && often.phrase().days() == 1 && often.phrase().times() > 1
                && often.phrase().doubt() == null && dose.strength() == null;
        if (!parts) {
            return NOT_MINE;
        }
        ExactAmount each = dose.max().dividedBy(ExactAmount.of(often.phrase().times()));
        SigPhrase.Divided divided = division(dose, often.phrase().times(), often.phrase().code());
        if (dose.unit().isCounted() && each.wholeValue() < 1) {
            return scan.dosing(divided, often.next());                              // "5 tabs daily divided BID"
        }
        // Keep the existing conversion and divisibility checks for supply only. Carry the
        // original daily amount separately so no consumer has to infer individual portions.
        scan.replace(dose, Dose.of(each, each, dose.unit(), false));
        scan.replace(day, often.phrase());
        scan.add(divided);
        scan.enter(Mode.DOSING);
        return often.next();
    }

    /** {@code x 7 days}, {@code x 48 hours}. */
    static int course(SigPhraseScan scan, int i) {
        boolean interval = scan.tokens.is(i - 1, "every", "q", "each");            // "every 0.5 day"
        boolean bare = scan.mode() != Mode.REMARK && !interval;
        PhraseMatch<Course> course = scan.courses.course(i, bare);
        course = course == null && bare ? lengthBeforePlace(scan, i) : course;
        course = course == null ? shortLength(scan, i) : course;
        // "q6h x 48 hours", "q6h prn x 48 hours"
        boolean hours = course == null && isAfterSchedule(scan) && !scan.product.is(ProductForm.Trait.PATCH);
        Schedule schedule = hours ? scan.last(Schedule.class) : null;
        course = hours ? scan.courses.hours(i, schedule != null && schedule.isHourly()) : course;
        if (course != null && scan.tokens.is(i - 1, "until", "till", "til")) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);                                   // "until 36 weeks"
            return course.next();
        }
        return course == null ? NOT_MINE : lengthOrMore(scan, i, course);
    }

    /** {@code BID 7 days left eye}, {@code BID 7 days po}: the place shows where the length ends. */
    private static PhraseMatch<Course> lengthBeforePlace(SigPhraseScan scan, int i) {
        PhraseMatch<Course> length = scan.courses.numberOfDays(i);
        boolean place = length != null && (scan.sites.site(length.next()) != null
                || scan.sites.route(length.next()) != null);
        return place ? length : null;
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
        // After numbered days, a plain "pendant N jours" can denote the last step or the whole course.
        // An explicit total has already been handled by lengthOfAllSteps.
        if (tokens.isFrench() && scan.hasSteps()) {
            int joint = scan.steps().getLast().tokenIndex();
            if (tokens.is(joint - 1, "day") && ordinal(tokens, joint - 2) > 0 && tokens.is(i, "for")
                    && !tokens.is(joint + 1, "at", "of")) {
                scan.doubt(SigDoubt.BOUNDARY_WORDS, i, course.next());
            }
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
        if (!scan.has(Course.class) || !tokens.in(i, LONGER_COURSE_WORDS)) {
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
                ? scan.dosing(Course.of(ExactAmount.of((long) all - before), 1), total.next()) : total.next();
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
                    if (phrase instanceof Course course && course.offset() > 0) {
                        ExactAmount end = ExactAmount.of(course.offset()).plus(length);
                        days = end.isAbove(days) ? end : days;
                    } else {
                        days = days.plus(length);
                    }
                    open = false;
                    single |= phrase instanceof Schedule;
                    schedules = 0;
                } else if (phrase instanceof Dose || phrase instanceof Schedule && (open || scan.hasSteps())) {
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

    /** {@code am and pm x 60}: 60 tablets or 60 days. */
    private static boolean isTwiceADay(SigPhraseScan scan) {
        int named = 0;
        for (int k = scan.phrases().size() - 1; k >= 0 && !(scan.phrases().get(k) instanceof Course); k--) {
            named += scan.phrases().get(k) instanceof Schedule often && often.isOnceADayAtANamedTime() ? 1 : 0;
        }
        return named > 1;
    }

    /**
     * {@code BID 2/52}, {@code BID prn pain 10/7}. In brackets it may be days of each week, and
     * {@code in 2/52} is a moment.
     */
    private static PhraseMatch<Course> shortLength(SigPhraseScan scan, int i) {
        boolean length = scan.has(Schedule.class) && !scan.tokens.is(i - 1, "(")
                && !scan.tokens.in(i - 1, SigVocabulary.BEFORE_A_MOMENT);
        PhraseMatch<Course> written = length ? scan.courses.shortForm(i) : null;
        return written == null && isAfterSchedule(scan) && !isTwiceADay(scan)
                ? scan.courses.periods(i, scan.last(Schedule.class)) : written;
    }
}
