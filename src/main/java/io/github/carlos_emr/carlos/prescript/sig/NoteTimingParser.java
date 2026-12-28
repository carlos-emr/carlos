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

import java.util.Set;

/**
 * Recognises relative dose timing, meal expressions, waking-hour limits, and follow-up / extra-dose
 * cues ({@code 30 minutes before breakfast}, {@code 6 hours later}, {@code while awake},
 * {@code another tablet}, {@code with each meal}).
 *
 * <p>Integer-returning methods answer the position after the phrase, or {@code -1} when there is none.
 *
 * @since 2026-12-25
 */
final class NoteTimingParser {

    private static final int NONE = -1;
    private static final int MOST_MEALS = 6;
    private static final String UNLESS = "unless";

    /** Meal timing abbreviations: {@code ac}, {@code pc}, {@code cc}. */
    private static final Set<String> MEAL_CODES = Set.of("ac", "pc", "cc");

    /** Prepositions that open a meal timing phrase: {@code with meals}, {@code before each meal}. */
    private static final Set<String> MEAL_PREPOSITIONS = Set.of("with", "before", "after", "during", "at", "w");

    /** All words that can open {@link #countedMeals(int)} or {@link #meals(int)}. */
    static final Set<String> MEAL_LEADERS = Set.of("ac", "pc", "cc", "with", "before", "after", "during", "at", "w",
            "the", "your", "each", "every", "all", "main", "meals");

    /** What stands before a dose on top of the others: {@code another tablet}, {@code a second dose}. */
    private static final String[] FURTHER = {"another", "extra", "additional", "second", "third", "fourth"};
    /** What follows {@code another} and {@code one more} when no unit does. */
    private static final String[] AFTER_ONE_MORE = {"if", "when", "for", "as", "prn", "in", "after", "at", "later",
            "tonight", "tomorrow", ",", ")", ";"};

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;

    /**
     * Reads timing, meal, and extra-dose phrases of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     */
    NoteTimingParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
    }

    /**
     * A dose on top of the others.
     *
     * @param amount int where an amount of its own may stand: the {@code 2} of {@code another 2 tablets}
     * @param next   int the position after the phrase
     */
    record Further(int amount, int next) {
    }

    /**
     * Reads how a dose is timed by something else: {@code 30 minutes before breakfast},
     * {@code 2 hours apart}, {@code within 1 hour of}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int timing(int i) {
        int at = afterLength(i);
        if (at < 0) {
            return NONE;
        }
        boolean beside = tokens.is(at, "before", "after", "prior", "apart", "later", "between", "ago");
        if (!beside && tokens.is(i, "at") && !tokens.is(i + 1, "least", "about")) {
            return NONE;                                                           // "at 0800 h" is a time
        }
        boolean shortTime = tokens.in(at - 1, SigVocabulary.SHORT_TIME_WORDS)
                || tokens.in(at - 1, SigVocabulary.HOUR_WORDS);
        if (!beside) {
            return shortTime || tokens.is(i, "within", "in", "after") ? at : NONE;
        }
        if (countedMeals(at) != null || isMealsAndBedtime(at)) {
            return at;                                                             // "15 min before each of 3 meals"
        }
        int next = tokens.is(at, "prior") && tokens.is(at + 1, "to") ? at + 2 : at + 1;
        if (tokens.is(i, "a") && tokens.is(at - 1, "day") && tokens.is(next, "food", "meals", "eating", "meal")) {
            return NONE;                                                           // "8 tablets a day after food"
        }
        int named = tokens.skip(next, "each", "a", "an", "any", "the", "your", "first", "last", "main", "largest");
        if (tokens.is(named, "meals", "food", "eating", "meal", "exercise", "intercourse", "sex", "activity", "surgery",
                "procedure", "appointment")) {
            next = named + 1;                                                      // "30 minutes before each meal"
        } else if (tokens.is(next, "each", "a", "any")) {
            next++;
        }
        // "1 hour before bedtime": the time of day is read next.
        return SigVocabulary.DAY_PARTS.containsKey(tokens.at(next).word()) ? next - 1 : next;
    }

    /**
     * Reads a moment after now: {@code in 12 hours}, {@code 12 hours later}, {@code tonight}, {@code tomorrow morning},
     * {@code the next day}, {@code next week}, {@code again at bedtime}.
     *
     * @param i int position
     * @return PhraseMatch one administration at that moment, or {@code null}
     */
    PhraseMatch<Schedule> laterMoment(int i) {
        int at = tokens.skip(i, "again", "the", "on");
        boolean dayPart = SigVocabulary.DAY_PARTS.containsKey(tokens.at(at + 1).word());
        if (tokens.is(at, "tomorrow", "tonight")) {
            return new PhraseMatch<>(Schedule.once(), dayPart ? at + 2 : at + 1);
        }
        if (tokens.is(at, "next", "following") && (dayPart || tokens.is(at + 1, "day", "week", "month"))) {
            int days = dayPart ? 1 : SigVocabulary.DAYS_IN.getOrDefault(tokens.at(at + 1).word(), 1);
            return new PhraseMatch<>(Schedule.onceAfter(days), at + 2);
        }
        if (tokens.is(at, "this", "later") && dayPart) {
            return new PhraseMatch<>(Schedule.once(), at + 2);
        }
        PhraseMatch<Schedule> time = tokens.is(i, "again") ? schedules.dayTimes.timesOfDay(i + 1) : null;
        if (time != null && time.phrase().times() == 1) {
            return new PhraseMatch<>(Schedule.once(), time.next());
        }
        boolean atLength = tokens.is(at, "at") && isEndOfClause(afterLength(at + 1)) && !isWithinHours(at + 1);
        at = atLength ? at + 1 : at;                                               // "2nd dose at 1 month"
        int next = afterLength(at);
        boolean later = next > 0 && (atLength || tokens.is(at, "in", "after") || tokens.is(next, "later"));
        if (!later) {
            return null;
        }
        AmountParser.Range count = amounts.range(tokens.is(at, "in", "after") ? at + 1 : at);
        Integer unit = SigVocabulary.DAYS_IN.get(tokens.at(next - 1).word());      // none for hours
        int days = unit == null || count == null || count.whole() < 1 ? 1 : count.whole() * unit;
        return new PhraseMatch<>(Schedule.onceAfter(days), tokens.skip(next, "later"));
    }

    /**
     * Reads {@code another tablet}, {@code a second dose}, {@code one more}, {@code an extra 2 tabs}.
     *
     * @param i int position
     * @return Further where it ends, or {@code null} when no such dose is named
     */
    Further furtherDose(int i) {
        boolean number = tokens.isNumber(i);
        AmountParser.Range range = number ? amounts.range(i) : null;
        if (number && range == null) {
            return null;
        }
        int at = range != null ? range.next() : tokens.is(i, "a", "an", "the", "your") ? i + 1 : i;
        boolean named = number ? tokens.is(at, "more", "extra", "additional") : tokens.is(at, FURTHER);
        int unit = tokens.isNumber(at + 1) ? at + 2 : at + 1;
        AmountParser.Unit written = named ? amounts.unit(unit) : null;
        if (written != null) {
            return new Further(at + 1, written.next());
        }
        boolean dose = tokens.is(unit, "dose", "doses", "injection", "injections", "shot", "shots");
        boolean alone = unit == at + 1 && (tokens.isEnd(unit) || tokens.endsSentence(unit)
                || tokens.is(unit, AFTER_ONE_MORE));
        return named && (dose || alone) ? new Further(at + 1, dose ? unit + 1 : unit) : null;
    }

    /**
     * Whether what the rest of the sentence says is taken only when it is needed: {@code in 2 hours if no better}.
     *
     * @param i int position
     * @return boolean {@code true} when a condition, {@code prn} or {@code as needed} follows
     */
    boolean isOnlyIfNeeded(int i) {
        for (int at = i; !tokens.isEnd(at) && !tokens.endsSentence(at) && !tokens.is(at, ")"); at++) {
            if (tokens.is(at, "if", "when", UNLESS, "prn")
                    || tokens.is(at, "as") && tokens.is(at + 1, "needed", "required", "necessary")) {
                return true;
            }
        }
        return false;
    }

    private boolean isEndOfClause(int i) {
        return i > 0 && (tokens.isEnd(i) || tokens.endsSentence(i) || tokens.is(i, ",", ")", ";", "and", "&", "then"));
    }

    /**
     * Reads a second time on the same day: {@code 6 hours later}, {@code again in 4 hours}, {@code repeat 4 h later}.
     *
     * @param i     int position
     * @param first DayMoment when the first dose is taken
     * @return PhraseMatch the second time of day, or {@code null}
     */
    PhraseMatch<Schedule> hoursLater(int i, DayMoment first) {
        int at = tokens.skip(i, "again", "repeat", "repeated", "once", "one", "more", "dose");
        int next = afterLength(at);
        int end = next > 0 && tokens.is(next, "after") ? afterFirstDose(next + 1) : NONE;
        boolean later = next > 0 && tokens.in(next - 1, SigVocabulary.HOUR_WORDS)
                && (tokens.is(at, "in", "after") || tokens.is(next, "later", "afterwards") || end > 0);
        AmountParser.Range count = later ? amounts.range(tokens.is(at, "in", "after") ? at + 1 : at) : null;
        int hours = count == null ? 1 : count.whole();
        if (!later || hours < 1 || hours > 23) {
            return null;
        }
        int minutes = (first.usualMinute() + hours * 60) % (24 * 60);
        return new PhraseMatch<>(Schedule.at(Set.of(new DayMoment.Clock(minutes))),
                end > 0 ? end : tokens.skip(next, "later", "afterwards"));
    }

    /** The position after {@code the first dose} in {@code 6 hours after the first dose}, or after nothing. */
    private int afterFirstDose(int i) {
        int at = tokens.skip(i, "the", "first", "one", "morning", "previous", "initial", "dose", "that", "this", "it");
        return at > i && !tokens.is(at - 1, "the") || tokens.isEnd(i) || tokens.endsSentence(i)
                || tokens.is(i, ",", ")", "x", "for") ? at : NONE;
    }

    /**
     * Where a second dose at no time of day of its own ends: {@code again 5 minutes later}, {@code 10 minutes later}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int minutesLater(int i) {
        int at = tokens.skip(i, "again", "once", "more");
        int next = isWithinHours(at) ? afterLength(at) : -1;
        return next > 0 && (at > i || tokens.is(next, "later", "afterwards"))
                ? tokens.skip(next, "later", "afterwards") : -1;
    }

    /**
     * Whether a dose follows the one before it at once: {@code after 5 minutes}.
     *
     * @param i int position
     * @return boolean {@code true} for minutes and seconds
     */
    boolean isMinutesLater(int i) {
        return tokens.is(i, "in", "after") && tokens.in(afterLength(i + 1) - 1, SigVocabulary.SHORT_TIME_WORDS);
    }

    /**
     * Whether a length of less than a day follows: {@code in 5 minutes}, {@code after 4 hours}.
     *
     * @param i int position
     * @return boolean {@code true} for minutes and hours
     */
    boolean isWithinHours(int i) {
        int next = afterLength(i);
        return next > 0 && !SigVocabulary.DAYS_IN.containsKey(tokens.at(next - 1).word());
    }

    /**
     * Whether the timing at a position ties the dose to one event, so that it is taken once:
     * {@code 1 hour before the procedure}.
     *
     * @param i int position
     * @return boolean {@code true} for a single event
     */
    boolean isBeforeOneEvent(int i) {
        int at = afterLength(i);
        if (at < 0) {
            return false;
        }
        boolean event = tokens.in(at + 1, SigVocabulary.EVENTS) || tokens.in(at + 2, SigVocabulary.EVENTS)
                || tokens.in(at + 3, SigVocabulary.EVENTS);
        return tokens.is(at, "later") || tokens.is(at, "before", "prior") && event;
    }

    /**
     * Whether a dose is tied to an event that nobody can count: {@code 30 minutes before exercise}. A meal is not one,
     * and before or after another drug says only how the two are kept apart.
     *
     * @param i int position
     * @return boolean {@code true} for exercise, a procedure, dialysis and the like
     */
    boolean isBesideAnEvent(int i) {
        int at = afterLength(i);
        boolean beside = at > 0 && tokens.is(at, "before", "after", "prior");
        int named = tokens.skip(at + 1, "to", "each", "every", "any", "a", "an", "the", "your");
        return beside && (tokens.in(named, SigVocabulary.EVENTS) || tokens.in(named, SigVocabulary.EVENT_DAYS)
                || tokens.is(named, "intercourse", "sex", "sexual", "activity"));
    }

    /** The position after a length of time that opens a timing, or -1. */
    private int afterLength(int i) {
        int at = tokens.is(i, "within", "in", "after", "at", "least", "about") ? i + 1 : i;
        at = tokens.is(at, "least", "about") ? at + 1 : at;
        AmountParser.Range count = amounts.range(at);
        int unit = count != null ? count.next() : tokens.is(at, "a", "an") ? at + 1 : NONE;
        // "half an hour"
        unit = tokens.is(unit, "-") || count != null && tokens.is(unit, "a", "an", "of") ? unit + 1 : unit;
        boolean time = unit > 0
                && (tokens.in(unit, SigVocabulary.SHORT_TIME_WORDS) || tokens.in(unit, SigVocabulary.HOUR_WORDS)
                || SigVocabulary.DAYS_IN.containsKey(tokens.at(unit).word()));
        return time ? unit + 1 : NONE;
    }

    /**
     * Reads the part of the day an hourly schedule is limited to: {@code while awake},
     * {@code during the day}, {@code between 8 am and 8 pm}.
     *
     * @param i      int position
     * @param hourly boolean whether a dose is taken every so many hours
     * @return int the position after it, or -1
     */
    int wakingHours(int i, boolean hourly) {
        int night = hourly ? nightExcluded(i) : NONE;
        if (night > 0) {
            return night;
        }
        if (tokens.is(i, "daytime")) {
            return tokens.skip(i + 1, "only");
        }
        int awake = awake(i, hourly);
        return awake > 0 ? awake : windowOfDay(i, hourly);
    }

    /**
     * {@code while awake}, {@code during the day}. After {@code every 2 hours} also {@code when awake},
     * {@code in the daytime} or just {@code awake}; elsewhere those words may say something else.
     */
    private int awake(int i, boolean hourly) {
        boolean during = tokens.is(i, "during") || hourly && tokens.is(i, "in", "by", "through", "throughout", "for");
        int day = tokens.skip(i + 1, "the", "your");
        if (during && tokens.is(day, "day", "daytime")) {
            return tokens.skip(day + 1, "time", "hours", "only");
        }
        if (!hourly && !tokens.is(i, "while", "during")) {
            return NONE;
        }
        int at = tokens.skip(i, "only", "while", "when", "whenever", "if", "during", "the", "your", "you", "patient",
                "are", "is");
        return tokens.is(at, "awake", "waking") ? tokens.skip(at + 1, "hours", "time", "only") : NONE;
    }

    /** {@code from 8 am to 8 pm}, {@code between breakfast and lunch}. */
    private int windowOfDay(int i, boolean hourly) {
        PhraseMatch<Schedule> start = tokens.is(i, "from") ? schedules.single(i + 1) : null;
        if (start != null && start.phrase().isMoments() && tokens.is(start.next(), "to", "-", "until", "till")) {
            PhraseMatch<Schedule> end = schedules.single(start.next() + 1);
            if (end != null && end.phrase().isMoments()) {
                return end.next();                                                 // a patch worn "from 8 am to 8 pm"
            }
        }
        int from = tokens.skip(i + 1, "the");
        int until = tokens.skip(from + 2, "the");
        boolean parts = tokens.is(i, "between") && SigVocabulary.DAY_PARTS.containsKey(tokens.at(from).word())
                && tokens.is(from + 1, "and", "&") && SigVocabulary.DAY_PARTS.containsKey(tokens.at(until).word());
        // "between breakfast and lunch"
        return parts ? until + 1 : schedules.dayTimes.window(i, hourly);
    }

    /** {@code not at night}, {@code do not use overnight}, {@code except at night}, {@code skip the overnight dose}. */
    private int nightExcluded(int i) {
        int at = tokens.is(i, "but", "do", "does") ? i + 1 : i;
        if (!tokens.is(at, "not", "no", "don't", "except", "excluding", "hold", "skip", "omit", "avoid", "without")) {
            return NONE;
        }
        at = tokens.skip(at + 1, "need", "to", "be", "take", "taken", "use", "used", "give", "given", "instill", "wake",
                "waking", "up", "patient", "child", "any", "dose", "doses", "for", "at", "during", "in", "through",
                "throughout", "over", "the", "middle", "of");
        int next = tokens.is(at, "night", "nights", "overnight", "nighttime")
                ? tokens.skip(at + 1, "dose", "doses", "time", "hours") : NONE;
        return tokens.is(next, "if", "when", UNLESS) ? NONE : next;                // "not at night if drowsy"
    }

    /**
     * Reads {@code before each of your 3 main meals}, {@code with 2 meals a day}: so many doses a day.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> countedMeals(int i) {
        int at = tokens.in(i, MEAL_PREPOSITIONS)
                ? tokens.skip(i + 1, "each", "every", "all", "of", "the", "your") : tokens.size();
        int count = tokens.isNumber(at) ? tokens.at(at).wholeValue() : 0;
        int meals = tokens.skip(at + 1, "main", "largest", "biggest", "daily");
        if (count < 1 || count > MOST_MEALS || !tokens.is(meals, "meals", "meal")) {
            return null;
        }
        ScheduleParser.Period day = schedules.period(meals + 1);
        return new PhraseMatch<>(Schedule.rate(count, 1), day != null && day.days() == 1 ? day.next() : meals + 1);
    }

    /** {@code before meals and at bedtime}: read as meals, because the bedtime dose belongs to them. */
    private boolean isMealsAndBedtime(int i) {
        PhraseMatch<SigPhrase.WithMeals> meals = tokens.is(i, "before", "after") ? meals(i) : null;
        int at = meals != null && tokens.is(meals.next(), "and", "&", "+") ? tokens.skip(meals.next() + 1, "at") : i;
        return at > i && SigVocabulary.DAY_PARTS.get(tokens.at(at).word()) == DayMoment.Part.BEDTIME;
    }

    /**
     * Reads {@code with meals}, {@code before each meal}, {@code ac}.
     *
     * @param i int position
     * @return PhraseMatch the meals, or {@code null}
     */
    PhraseMatch<SigPhrase.WithMeals> meals(int i) {
        if (tokens.in(i, MEAL_CODES)) {
            return new PhraseMatch<>(new SigPhrase.WithMeals(false), i + 1);
        }
        int at = tokens.in(i, MEAL_PREPOSITIONS) ? i + 1 : i;
        at = tokens.skip(at, "the", "your");
        boolean each = tokens.is(at, "each", "every", "all");
        at = each ? at + 1 : at;
        at = tokens.is(at, "main") ? at + 1 : at;
        return tokens.is(at, "meals") || each && tokens.is(at, "meal")
                ? new PhraseMatch<>(new SigPhrase.WithMeals(each), at + 1) : null;
    }
}
