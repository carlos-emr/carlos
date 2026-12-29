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

import java.time.DayOfWeek;
import java.util.Set;

/**
 * Rules for the moment of a dose beside its schedule: {@code with food}, {@code 30 minutes before breakfast},
 * {@code starting today}.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class OccasionRules {

    /** A menstrual cycle, a month and many cycles of chemotherapy last four weeks. */
    private static final ExactAmount USUAL_CYCLE = ExactAmount.of(28);

    private static final Set<String> STARTING_DAY_WORDS = Set.of("starting", "start", "beginning", "begin",
            "commencing", "commence");
    private static final Set<String> FOOD_LEADERS = Set.of("without", "regardless", "irrespective");
    private static final Set<String> ADVERB_RIGHT = Set.of("right", "just", "shortly", "immediately");
    private static final Set<String> ADVERB_USUALLY = Set.of("usually", "normally", "typically");
    private static final Set<String> STARTS_NOW_WORDS = Set.of("stat", "now", "immediately", "today", "tonight");
    private static final Set<String> NAMED_DOSE_WORDS = Set.of("first", "last", "next", "missed", "loading", "initial",
            "starting", "maintenance", "treatment");

    static final Spec WITH_OR_WITHOUT_FOOD_SPEC = PhraseRuleTable.specWords("OccasionRules.withOrWithoutFood",
            OccasionRules::withOrWithoutFood, PhraseRuleTable.union(FOOD_LEADERS, "with"));
    static final Spec STARTING_DAY_SPEC = PhraseRuleTable.specWords("OccasionRules.startingDay",
            OccasionRules::startingDay, STARTING_DAY_WORDS);
    static final Spec ASIDE_SPEC = PhraseRuleTable.specAny("OccasionRules.aside", OccasionRules::aside);
    static final Spec ADVERB_OF_TIME_SPEC = PhraseRuleTable.specWords("OccasionRules.adverbOfTime",
            OccasionRules::adverbOfTime, PhraseRuleTable.union(ADVERB_RIGHT, ADVERB_USUALLY));
    static final Spec NAMED_DOSE_SPEC = PhraseRuleTable.specWords("OccasionRules.namedDose",
            OccasionRules::namedDose, NAMED_DOSE_WORDS);
    static final Spec STARTS_NOW_SPEC = PhraseRuleTable.specWords("OccasionRules.startsNow",
            OccasionRules::startsNow, STARTS_NOW_WORDS);
    static final Spec TIMING_SPEC = PhraseRuleTable.specAny("OccasionRules.timing", OccasionRules::timing);

    private OccasionRules() {
    }

    /** Read a written starting weekday before the general rule for dates and remarks. */
    static int startingDay(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.in(i, STARTING_DAY_WORDS)) {
            return NOT_MINE;
        }
        int at = tokens.skip(i + 1, "on", "date", ":");
        DayOfWeek day = SigVocabulary.WEEKDAYS.get(tokens.at(at).word());
        if (day == null) {
            return NOT_MINE;
        }
        scan.add(new SigPhrase.StartDay(day));
        return at + 1;
    }

    /** {@code 250 mg/5 mL}, {@code with a glass of water}, {@code starting tomorrow}. */
    static int aside(SigPhraseScan scan, int i) {
        int dateOrCount = scan.untimedDose() == null ? NOT_MINE : scan.asides.dateOrCount(i);
        if (dateOrCount > 0) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i + 1);
            return dateOrCount;
        }
        int next = startingTime(scan, i);
        next = next < 0 ? scan.asides.aside(i) : next;
        DoseUnit.Written measure = next > 0 && next == scan.doses.concentration(i)
                ? DoseUnit.of(scan.tokens.at(next - 1).word()) : null;
        if (measure != null && measure.unit() == DoseUnit.MILLILITRE) {
            scan.nameLiquid();
        }
        // "10 mg BID with 10 mg on Mon": a schedule of its own makes it a second dose.
        boolean second = next > 0 && scan.tokens.is(i, "with", "alongside")
                && (scan.schedules.schedule(next) != null && scan.has(Schedule.class)
                        || scan.sites.site(next) != null);
        return second ? NOT_MINE : next;
    }

    /**
     * {@code BID starting in the morning}, {@code daily, start tomorrow at 8 am}, {@code x 5 days starting on day 3 of
     * the cycle}: when the first dose is taken.
     */
    private static int startingTime(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean starts = tokens.in(i, STARTING_DAY_WORDS);
        if (!scan.isScheduled() || !starts && !tokens.is(i, "from")) {
            return NOT_MINE;
        }
        boolean brief = scan.lastBeforeJoint() instanceof Course course && USUAL_CYCLE.isAbove(course.days());
        int day = scan.cycles.firstDay(tokens.skip(i + 1, "on", "from"), brief);
        int at = tokens.skip(i + 1, "on", "from", "date", ":", "tomorrow", "today", "tonight");
        return day > 0 ? day : starts ? oneTime(scan, at) : NOT_MINE;
    }

    /** The position after a single time of day, or {@link SigPhraseScan#NOT_MINE}. */
    private static int oneTime(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> time = scan.schedules.dayTimes.timesOfDay(i);
        return time != null && time.phrase().times() == 1 ? time.next() : NOT_MINE;
    }

    /** {@code with or without food}, {@code regardless of meals}, {@code without food}: not a warning, only when. */
    static int withOrWithoutFood(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean either = tokens.is(i, "with") && tokens.is(i + 1, "or", "and", "/") && tokens.is(i + 2, "without");
        if (!either && !tokens.in(i, FOOD_LEADERS)) {
            return NOT_MINE;
        }
        int at = tokens.skip(either ? i + 3 : i + 1, "of", "any", "regard", "regards", "respect", "to", "for", "the");
        if (!tokens.is(at, "food", "foods", "meal", "meals", "eating", "milk")) {
            return NOT_MINE;
        }
        scan.enter(Mode.REMARK);
        return at + 1;
    }

    /** {@code right after meals}, {@code daily, usually at bedtime}: a word that adds nothing to the time after it. */
    static int adverbOfTime(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean side = tokens.is(i - 1, "and", "&", "or", "/", "+", "the", "to", "in")
                || tokens.is(i - 1, ",") && scan.has(Site.class);
        boolean right = tokens.in(i, ADVERB_RIGHT) && !side
                && tokens.is(i + 1, "before", "after");
        boolean usually = tokens.in(i, ADVERB_USUALLY) && scan.isScheduled()
                && (tokens.is(i + 1, "at", "in", "with", "before", "after")
                || SigVocabulary.DAY_PARTS.containsKey(tokens.at(i + 1).word()));
        return scan.hasStarted() && (right || usually) ? i + 1 : NOT_MINE;
    }

    /** {@code 30 minutes before breakfast}: when, not how much. */
    static int timing(SigPhraseScan scan, int i) {
        int next = scan.timings.timing(i);
        // "1 tab 8 hours x 7 days" lacks a word that may be "every"; a patch is worn for so many hours.
        boolean bareHours = next > 0 && scan.mode() == Mode.DOSING && scan.tokens.isNumber(i)
                && scan.tokens.in(next - 1, SigVocabulary.HOUR_WORDS)
                && !scan.tokens.is(next, "before", "after", "ac", "pc")
                && !scan.product.is(ProductForm.Trait.PATCH);
        if (next < 0 || bareHours) {
            return NOT_MINE;
        }
        if (scan.timings.isBeforeOneEvent(i) && (scan.last() instanceof Dose || scan.last() instanceof SigPhrase.Route)) {
            scan.add(Schedule.onceForAnEvent());
        } else if (scan.tokens.is(i - 1, "and", "&", "+", "plus") && scan.has(Schedule.class)
                && scan.timings.isBesideAnEvent(i)) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);                                    // "BID and 1 hour before exercise"
        } else if (scan.tokens.is(i, "in") && scan.last() instanceof Dose && !scan.isScheduled()
                && scan.courses.course(next, false) != null) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "then 1 tab in 24 hours x 7 days"
        } else if (scan.has(Course.class) && scan.tokens.is(i - 1, "and", "&", "+")
                && scan.tokens.is(next - 1, "after", "before") && scan.tokens.isNumber(i)
                && SigVocabulary.DAYS_IN.containsKey(scan.tokens.at(i + 1).word())) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);                                   // "during trip (14 days) and 7 days after"
        } else if (scan.isAfterComma() && scan.last(Schedule.class) instanceof Schedule known && known.isMoments()
                && known.times() == 1 && scan.schedules.dayTimes.timesOfDay(next) instanceof PhraseMatch<Schedule> meal
                && !ScheduleCombiner.namesTimesOf(known, meal.phrase())) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "QHS, 30 minutes before breakfast"
        }
        int named = scan.tokens.skip(next, "the", "your", "dose", "of");
        boolean event = scan.tokens.is(next - 1, "before", "after", "to", "each", "any")
                && (isUnknownWord(scan.tokens, named) || scan.tokens.in(named, SigVocabulary.EVENTS));
        if (event) {
            // "30 minutes before each dose of chemo"
            scan.enterOpenRemark();
        } else if (scan.isIn(Mode.OPENING, Mode.CONTINUING)) {
            scan.enter(Mode.REMARK);
        }
        return next;
    }

    private static boolean isUnknownWord(SigTokens tokens, int i) {
        return tokens.isWord(i) && !SigVocabulary.hasMeaning(tokens.at(i).word());
    }

    /**
     * Whether {@code and}, {@code also} or {@code as well as} stands between a schedule and this position, so that one
     * more dose may follow. After {@code or} it is another way to take the same dose, which leaves the use as open.
     *
     * @param scan SigPhraseScan the reader
     * @param i    int position
     * @return boolean {@code true} for the {@code for} in {@code BID and for pain}
     */
    static boolean isAddedToSchedule(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.is(i - 1, "also") ? i - 1 : tokens.is(i - 1, "as") && tokens.is(i - 2, "well")
                && tokens.is(i - 3, "as") ? i - 3 : i;
        boolean or = tokens.is(at - 1, "or") && !scan.has(SigPhrase.AsNeeded.class);
        int joint = or || tokens.is(at - 1, "and", "&", "+", "plus") ? at - 1 : at;
        int end = tokens.is(joint - 1, ",") ? joint - 1 : joint;
        return joint < i && scan.isRightAfterDosing(end) && scan.has(Dose.class)
                && (scan.lastBeforeJoint() instanceof Schedule || scan.lastBeforeJoint() instanceof Course);
    }

    /** {@code BID and after each BM}, {@code BID and before sports}, {@code BID x 7 days, also for pain}. */
    private static boolean isOccasionAdded(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean event = tokens.is(i, "for", "after", "before", "during", "upon", "following")
                || tokens.is(i, "with", "at") && tokens.is(i + 1, "each", "every", "any", "onset");
        int next = tokens.skip(i + 1, "each", "every", "any", "the", "your", "a");
        boolean food = !tokens.is(i, "for") && next == i + 1 && tokens.is(next, "food", "eating", "meals", "meal");
        return event && !food && !tokens.is(next, "that", "this", "which", "completing", "finishing", "use", "using",
                "opening", "x") && !tokens.isNumber(next) && isAddedToSchedule(scan, i);
    }

    /**
     * {@code BID x 7 days, stat}, {@code daily starting today}, {@code now take 2 tabs BID}: when a regular dose
     * begins. It adds no dose. {@code 2 tabs BID today, then} is a step of one day.
     */
    static int startsNow(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.in(i, STARTS_NOW_WORDS)) {
            return NOT_MINE;
        }
        if (scan.isScheduled() && !scan.isAfterThen()) {
            if (tokens.is(i, "today") && tokens.is(tokens.skip(i + 1, ",", "and"), "then")
                    && !(scan.last() instanceof Course)) {
                scan.add(Course.of(ExactAmount.ONE, 1));
            }
            return i + 1;
        }
        int at = tokens.is(i + 1, ",", ".", ":", "-") ? i + 2 : i + 1;
        at = tokens.in(at, SigVocabulary.METHODS) ? at + 1 : at;
        PhraseMatch<Dose> dose = scan.isAfterJoint() ? scan.doses.dose(at) : null;
        PhraseMatch<Schedule> often = dose == null ? null : scan.schedules.schedule(dose.next());
        return often != null && !often.phrase().isOnce() ? i + 1 : NOT_MINE;
    }

    /**
     * {@code (loading dose)}, {@code first dose tonight}, {@code the last one at bedtime}, {@code last at bedtime}:
     * about one of the doses already counted.
     */
    static int namedDose(SigPhraseScan scan, int i) {
        boolean time = scan.isScheduled() && scan.tokens.is(i, "first", "last")
                && scan.tokens.is(i + 1, "at", "in", "with", "before");
        int afterTime = time ? oneTime(scan, i + 1) : NOT_MINE;
        if (afterTime > 0) {
            return afterTime;
        }
        boolean about = scan.hasStarted() || scan.mode() == Mode.OPENING
                && scan.doses.dose(scan.tokens.skip(i + 2, "of", ":", "=", "is")) == null;
        boolean one = scan.tokens.is(i, "first", "last", "next") && scan.tokens.at(i + 1).isWordOne();
        boolean named = about && !scan.tokens.is(i - 1, "for") && (one || scan.tokens.is(i + 1, "dose", "doses")
                && scan.tokens.in(i, NAMED_DOSE_WORDS));
        if (!named) {
            return NOT_MINE;
        }
        if (scan.tokens.is(i, "first") && leadsToRest(scan, i + 2)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "first dose tonight, then daily"
        }
        scan.openAdvisoryNote();
        return i + 2;
    }

    /** Whether {@code then} and a dose or schedule follow in the same sentence. */
    private static boolean leadsToRest(SigPhraseScan scan, int i) {
        int at = i;
        while (!scan.tokens.isEnd(at) && !scan.tokens.endsSentence(at)) {
            if (scan.tokens.is(at, "then")) {
                return scan.schedules.schedule(at + 1) != null || scan.doses.opensDose(at + 1);
            }
            at++;
        }
        return false;
    }

    /** {@code for pain}, {@code to the scalp}: a preposition opens a remark. */
    static int preposition(SigPhraseScan scan, int i) {
        boolean occasion = namesOccasion(scan, i);
        if (scan.mode() == Mode.OPENING || !occasion && !scan.tokens.in(i, SigVocabulary.PREPOSITIONS)) {
            return NOT_MINE;
        }
        int episodic = scan.tokens.is(i, "during", "with") ? scan.tokens.skip(i + 1, "the", "your", "each") : i;
        if (episodic > i && scan.tokens.is(episodic, "menses", "menstruation")) {
            scan.doubt(SigDoubt.DAYS_OF_A_PERIOD, episodic);                       // "TID during menses x 3 months"
        }
        if (isOccasionAdded(scan, i)) {
            scan.doubt(SigDoubt.MAY_REPEAT, i);                                    // "1 tab BID and for pain"
        }
        if (occasion) {
            // "4 tabs at first tingle and 4 tabs 12 hours later": two doses each time it happens
            scan.add(isOnset(scan.tokens, i) && hasLaterDose(scan.tokens, i) ? Schedule.onceForAnEvent()
                    : new SigPhrase.OnOccasion());
        }
        scan.openRemark();
        return i + 1;
    }

    /** {@code after each loose stool}, {@code at onset}, {@code for pain} after a dose that has no schedule. */
    private static boolean namesOccasion(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "after", "before", "with", "during", "upon", "at", "for") || !scan.isAwaitingSchedule()) {
            return false;
        }
        int at = tokens.skip(i + 1, "the", "a", "severe", "moderate", "mild", "acute", "breakthrough");
        return isOnset(tokens, i) || tokens.is(at, "each", "every", "any") && tokens.isWord(at + 1)
                || tokens.is(i, "for") && ComplaintWords.contains(tokens.at(at).word());
    }

    /** {@code at onset}, {@code at the first sign of a cold sore}. */
    private static boolean isOnset(SigTokens tokens, int i) {
        int at = tokens.skip(i + 1, "the");
        return tokens.is(at, "onset") || tokens.is(at, "first") && tokens.is(at + 1, "sign", "signs", "symptom",
                "symptoms", "onset", "tingle", "tingling", "itch", "aura");
    }

    /** {@code 12 hours later}, {@code repeat in 12 hours} in the same sentence. */
    private static boolean hasLaterDose(SigTokens tokens, int i) {
        for (int at = i; !tokens.isEnd(at) && !tokens.endsSentence(at); at++) {
            if (tokens.is(at, "later") || tokens.is(at, "repeat", "again") && tokens.is(at + 1, "in", "after")) {
                return true;
            }
        }
        return false;
    }
}
