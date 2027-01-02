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

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Rules for how often a dose is taken, and for the most that may be taken.
 *
 * <p>A number that no rule can use leaves a {@link SigDoubt}, and so does a word that could change the amount: nothing
 * in a dosing clause is passed over in silence.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class ScheduleRules {

    /** The largest count in {@code 1-0-2}. */
    private static final ExactAmount MOST_AT_A_TIME = ExactAmount.of(4);

    /** Counts in {@code 1-0-1-0}: morning, noon, evening and bedtime. */
    private static final int MOST_COUNTS = 4;

    private static final Set<String> WHOLE_DOSE_SPLIT = Set.of("split", "divided", "divide", "shared");
    private static final Set<String> WHOLE_DOSE_TOTAL = Set.of("total", "combined", "altogether", "together");

    static final Spec MEALS_SPEC = PhraseRuleTable.specWords("ScheduleRules.meals",
            ScheduleRules::meals, NoteTimingParser.MEAL_LEADERS);
    static final Spec WAKING_HOURS_SPEC = PhraseRuleTable.specAny("ScheduleRules.wakingHours",
            ScheduleRules::wakingHours);
    static final Spec LIMITED_USE_SPEC = PhraseRuleTable.specWords("ScheduleRules.limitedUse",
            ScheduleRules::limitedUse, SupplyParser.LIMITED_USE_LEADERS);
    static final Spec LONGEST_COURSE_SPEC = PhraseRuleTable.specWords("ScheduleRules.longestCourse",
            ScheduleRules::longestCourse, SupplyParser.MAX_LEADERS);
    static final Spec MAXIMUM_SPEC = PhraseRuleTable.specWordsAnd("ScheduleRules.maximum",
            ScheduleRules::maximum, PhraseRuleTable.NUMBER_ONLY,
            PhraseRuleTable.union(AmountParser.RANGE_WORDS, SupplyParser.MAX_LEADERS, "up", "at"));
    static final Spec WHOLE_DOSE_SPEC = PhraseRuleTable.specWords("ScheduleRules.wholeDose",
            ScheduleRules::wholeDose, PhraseRuleTable.union(WHOLE_DOSE_SPLIT, WHOLE_DOSE_TOTAL, "same", "in"));
    static final Spec AS_NEEDED_SPEC = PhraseRuleTable.specWords("ScheduleRules.asNeeded",
            ScheduleRules::asNeeded, "prn", "as", "if", "when");
    static final Spec COUNTS_THROUGH_THE_DAY_SPEC = PhraseRuleTable.specOn("ScheduleRules.countsThroughTheDay",
            ScheduleRules::countsThroughTheDay, Kind.NUMBER);
    static final Spec HOURS_BETWEEN_SPEC = PhraseRuleTable.specOn("ScheduleRules.hoursBetween",
            ScheduleRules::hoursBetween, Kind.NUMBER);
    static final Spec MEAL_IN_PART_OF_DAY_SPEC = PhraseRuleTable.specWords("ScheduleRules.mealInPartOfDay",
            ScheduleRules::mealInPartOfDay, "before", "after");
    static final Spec SCHEDULE_SPEC = PhraseRuleTable.specAny("ScheduleRules.schedule", ScheduleRules::schedule);

    private ScheduleRules() {
    }

    // ---- how often

    /** {@code with each meal}. */
    static int meals(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> counted = scan.timings.countedMeals(i);
        if (counted != null) {
            return scan.dosing(counted);
        }
        PhraseMatch<SigPhrase.WithMeals> meals = scan.timings.meals(i);
        boolean between = meals != null && scan.tokens.is(i - 1, "between")
                && scan.tokens.is(meals.next(), "and", "&", "+", "/");
        if (between && scan.schedules.dayTimes.timesOfDay(meals.next() + 1) != null) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "between meals and at bedtime"
        }
        if (meals != null && meals.phrase().each() && OccasionRules.isAddedToSchedule(scan, i)) {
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
        int next = scan.timings.wakingHours(i, known != null && known.isHourly());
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
            if (scan.last() instanceof SigPhrase.SingleDose && scan.has(Schedule.class)
                    && !scan.last(Schedule.class).isOnce()) {
                // “At bedtime in one single dose PRN” can mean once per night or once in all.
                scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
            }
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
        Schedule lastSchedule = scan.last(Schedule.class);
        if (lastSchedule == null || lastSchedule.moments().isEmpty()) {
            return NOT_MINE;
        }
        DayMoment part = lastSchedule.moments().iterator().next();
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
        int after = SigLexer.afterUnresolvedDay(scan.tokens, i);
        if (after > i) {
            scan.doubt(scan.tokens.is(i, "s") ? SigDoubt.UNREAD_SCHEDULING_WORD : SigDoubt.ALTERNATIVE_SCHEDULE, i);
            return after;
        }
        if (scan.tokens.is(i, "sleep")) {
            return sleep(scan, i);
        }
        int complaint = timeOfComplaint(scan, i);
        if (complaint > 0) {
            return complaint;
        }
        int everyDay = scan.schedules.everyDay(i);
        if (everyDay > 0 && (scan.schedules.dayTimes.listsTimes(everyDay)
                || nextToEachMeal(scan, everyDay))) {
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
        // In "1 T/Th/Sa" the T read as tablet might be Tuesday. Do not count only Thursday and Saturday.
        if (schedule != null && schedule.phrase().weekdays().size() > 1 && scan.tokens.is(i - 2, "t")
                && scan.tokens.isNumber(i - 3) && (scan.tokens.is(i - 1, "/")
                || scan.tokens.is(i - 1, ",") && scan.tokens.is(i, "thu"))) {
            scan.doubt(SigDoubt.ALTERNATIVE_SCHEDULE, i - 2);
            return schedule.next();
        }
        if (schedule != null && schedule.phrase().doubt() == SigDoubt.BIWEEKLY
                && isBiweeklyExplained(scan, schedule.next())) {
            return schedule.next();
        }
        // A leading condition does not say whether to start the pattern or to skip some treatment days.
        if (schedule != null && schedule.phrase().basis() == Schedule.Basis.DAYS
                && (scan.has(SigPhrase.OnCondition.class) || hasFrenchCondition(scan.tokens, i))) {
            scan.doubt(SigDoubt.CONDITIONAL_DOSE, i);
        }
        if (schedule != null && isRateOfUnreadNumber(scan, i)) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i);
            return schedule.next();
        }
        if (schedule != null && scan.last() instanceof Schedule previous
                && qualifiesRate(scan.tokens, i, previous, schedule)) {
            scan.doubt(SigDoubt.SCHEDULES_DIFFER, i);
            return schedule.next();
        }
        if (schedule != null && (isVagueWeekly(scan, i) || isHoursAfterSupper(scan, i, schedule.phrase()))) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        }
        if (schedule != null && scan.tokens.is(schedule.next() - 1, "eve") && scan.product.is(ProductForm.Trait.EYE)
                && !scan.has(Site.class)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "1 drop each eve": eye or evening
        }
        if (schedule != null) {
            if (isAfterTechnique(scan, i)) {
                scan.dropJoint();
            }
            scan.checkRateRange(i, schedule);
        }
        return scan.dosing(schedule == null ? dosesADay(scan, i) : schedule);
    }

    /**
     * A leading "en cas de douleur" may be in the product name note. Translation leaves "in cas of pain".
     * An explicit "en cas de besoin" was already folded into PRN and still gives an upper bound.
     */
    private static boolean hasFrenchCondition(SigTokens tokens, int i) {
        if (!tokens.isFrench()) {
            return false;
        }
        for (int at = tokens.clauseStart(i); at < i; at++) {
            if (tokens.is(at, "in") && tokens.is(at + 1, "cas")) {
                return true;
            }
        }
        return false;
    }

    /**
     * In "q4h 4 times a day maximum" the count sets a limit. In "3 fois par jour tous les jours" the last
     * words describe the days. Withhold an unresolved count without treating it as a second instruction.
     */
    private static boolean qualifiesRate(SigTokens tokens, int i, Schedule previous, PhraseMatch<Schedule> current) {
        boolean everyDay = tokens.is(i, "every") && tokens.is(i + 1, "the") && tokens.is(i + 2, "days");
        return (everyDay || tokens.is(current.next(), "maximum", "max")) && previous.isDailyRate()
                && current.phrase().isDailyRate() && !previous.sameRate(current.phrase());
    }

    /** In {@code before each meal every day}, “every day” describes the days, not the number of doses. */
    private static boolean nextToEachMeal(SigPhraseScan scan, int next) {
        if (scan.last() instanceof SigPhrase.WithMeals meals && meals.each()) {
            return true;
        }
        PhraseMatch<SigPhrase.WithMeals> meals = scan.timings.meals(next);
        return meals != null && meals.phrase().each();
    }

    /** {@code BID with food every day}: the days of a schedule that says how often a day, with no other dose near. */
    private static boolean isSaidOfTheDays(SigPhraseScan scan, int next) {
        Schedule often = scan.last(Schedule.class);
        boolean several = often != null && often.days() == 1 && often.times() > 1;
        if (!several) {
            return false;
        }
        return scan.phrasesAfterLast(Schedule.class).stream().noneMatch(phrase -> phrase instanceof Dose
                || phrase instanceof Course || phrase instanceof SigPhrase.Joint) && !scan.doses.opensDose(next);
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
                && !known.moments().equals(stated.moments()) && ScheduleCombiner.namesTimesOf(known, stated);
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
            scan.openAdvisoryNote();                                               // "Sleep on your left side"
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
        if (often != null && scan.tokens.is(i - 1, "(") && scan.lastBeforeJoint() instanceof Schedule
                && scan.tokens.is(often.next(), ")")) {
            return often;                                                          // "bid (2/day)"
        }
        Dose dose = often == null ? null : scan.untimedDose();
        boolean comma = scan.isAfterComma();
        boolean route = scan.lastBeforeJoint() instanceof SigPhrase.Route;
        SigToken end = scan.tokens.at(comma ? i - 2 : i - 1);
        boolean beside = dose != null && (comma || scan.last() == dose || scan.last() instanceof SigPhrase.Route)
                && (route || end.isNumber() || end.is(")", "*", "spoon", "spoons") || DoseUnit.of(end.word()) != null);
        // "500 mg 2 per day" may be two tablets a day
        boolean counted = beside && (dose.unit().isCounted() || !comma && scan.tokens.is(often.next() - 2, "/"));
        ExactAmount times = counted ? ExactAmount.of(often.phrase().times()) : null;
        boolean more = counted && times != null && (times.isAbove(dose.max()) || times.sameValue(ExactAmount.ONE)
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
        } else if (asNeeded && often == null && mostADay != null && mostADay.days() == 1
                && mostADay.scope() == null && limit.days()) {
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
        int unresolved = unresolvedScopeEnd(scan, maximum);
        if (unresolved > maximum.next()) {
            scan.doubt(SigDoubt.UNCONFIRMED_AMOUNT, i, unresolved);
            return unresolved;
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

    /** A side named only in the limit must never become the site of the prescribed dose. */
    private static int unresolvedScopeEnd(SigPhraseScan scan, PhraseMatch<SigPhrase.Maximum> limit) {
        int next = limit.next();
        // The first supported window was already consumed, including for a shared limit.
        ScheduleParser.Period extra = scan.schedules.period(next);
        if (extra != null) {
            return extra.next();
        }
        int interval = unsupportedIntervalEnd(scan, next);
        if (interval > next) {
            return interval;
        }
        int end = unresolvedQualifierEnd(scan, limit);
        if (end == next) {
            return next;
        }
        end = scan.tokens.skip(end, "only");
        ScheduleParser.Period period = scan.schedules.period(end);
        return period == null ? end : period.next();
    }

    /** Preserve the complete wording of unsupported windows such as “in any 12-hour period”. */
    private static int unsupportedIntervalEnd(SigPhraseScan scan, int next) {
        int count = scan.schedules.afterPeriodOpener(next);
        if (count == next) {
            return next;
        }
        SigTokens tokens = scan.tokens;
        int unit = tokens.isNumber(count) ? tokens.skip(count + 1, "-") : count;
        if (tokens.in(unit, SigVocabulary.HOUR_WORDS) || tokens.in(unit, SigVocabulary.SHORT_TIME_WORDS)) {
            return tokens.skip(unit + 1, "period", "window");
        }
        return next;
    }

    private static int unresolvedQualifierEnd(SigPhraseScan scan, PhraseMatch<SigPhrase.Maximum> limit) {
        int next = limit.next();
        int qualifier = scan.tokens.skip(next, ",");
        if (scan.tokens.is(qualifier, "except", "excluding")) {
            // “Max 2 drops per day excluding left eye” qualifies the cap, not the prescribed site.
            PhraseMatch<Site> exception = scan.sites.site(qualifier + 1);
            return exception == null ? next : exception.next();
        }
        if (limit.phrase().perSite() != null && scan.tokens.is(next, "left", "right")) {
            return next + 1;                                                       // "par œil droit"
        }
        if (scan.supplies.sitePreposition(next) || scan.tokens.is(next, "left", "right", "both")) {
            // “in the left eye” or “in both eyes” cannot assign the dose to that site.
            PhraseMatch<Site> site = scan.sites.site(scan.tokens.is(next, "at") ? next + 1 : next);
            return site != null && site.phrase().isDropOrSpraySite() ? site.next() : next;
        }
        if (!scan.tokens.is(next, "per", "each", "/")) {
            return next;
        }
        PhraseMatch<Site> site = scan.sites.site(next);
        if (site != null) {
            return site.next();                                                    // "per right eye"
        }
        // An extra or unsupported window such as “per eye per hour”.
        return limit.phrase().scope() != null && scan.tokens.isWord(next + 1) ? next + 2 : next;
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
        boolean divided = tokens.in(i, WHOLE_DOSE_SPLIT)
                && (tokens.is(i + 1, "evenly", "equally", "between", "among")
                        || tokens.is(i + 1, "as", "into", ":") && scan.doses.dose(tokens.skip(i + 2, "(")) != null);
        if (divided || isSameContainer(scan, i)) {
            return scan.dosing(new SigPhrase.WholeDose(false), i + 2);
        }
        int word = tokens.is(i, "in") ? i + 1 : i;
        boolean all = word > i && tokens.is(word, "all") && !tokens.is(word + 1, "of", "the");
        if (!all && !tokens.in(word, WHOLE_DOSE_TOTAL)) {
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
}
