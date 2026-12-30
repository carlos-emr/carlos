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
 * Reads how long a dose is taken: lengths, counts of doses, cycles, days off and headers such as
 * {@code Days 2-5:}.
 *
 * @since 2026-12-22
 */
final class CourseParser {

    /** Words that may stand between {@code for} and the length: {@code for the next 7 days}. */
    private static final String[] BEFORE_LENGTH = {"the", "next", "following", "first", "total", "of", "up", "to",
            "about", "around", "another", "max", "maximum", "min", "minimum", "only", "at", "least", "approximately",
            "a"};

    /** What may follow a length that is written without {@code x} or {@code for}. */
    private static final Set<String> AFTER_BARE_LENGTH = Set.of(".", ",", ";", ":", "\n", ")", "(", "#",
            "then", "and", "course", "trial",
            "supply", "total", "prn", "as", "with", "for", "if", "disp", "dispense", "mitte",
            "qty", "quantity", "refill",
            "refills", "repeats", "start", "starting", "take", "use", "max", "maximum", "until", "no", "do");

    static final Set<String> TO_LAST_PREFIXES = Set.of("to", "must", "should", "will", "needs", "has", "is", "meant");
    static final Set<String> TO_LAST_LEADERS = Set.of("to", "must", "should", "will", "needs", "has", "is", "meant",
            "lasts", "lasting");
    static final Set<String> TO_COMPLETE_PREFIXES = Set.of("to", "must", "please", "should");
    static final Set<String> TO_COMPLETE_VERBS = Set.of("complete", "completing", "finish", "finishing", "completes");
    static final Set<String> TO_COMPLETE_LEADERS = Set.of("to", "must", "please", "should",
            "complete", "completing", "finish", "finishing", "completes");
    static final Set<String> AGAIN_LEADERS = Set.of("repeat", "repeated");

    private static final int HOURS_A_DAY = 24;
    private static final int MINUTES_AN_HOUR = 60;
    private static final int DAYS_A_YEAR = 365;
    /** Nobody prescribes for longer at once. */
    private static final ExactAmount MOST_YEARS = ExactAmount.of(2);

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    private final CycleParser cycles;

    /**
     * Reads lengths of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     * @param cycles    CycleParser reader of its cycles and numbered days
     */
    CourseParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules, CycleParser cycles) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        this.cycles = cycles;
    }

    // ---- lengths

    /** {@code duration of treatment: 10 days}, {@code treatment length 4 months}: the position of the length itself. */
    private int nameOfLength(int i) {
        int at = tokens.skip(i, "total", "treatment", "therapy", "course");
        if (!tokens.is(at, "duration", "length")) {
            return i;
        }
        int of = tokens.skip(at + 1, "of", "the", "treatment", "therapy", "course");
        return tokens.skip(of, ":", "=", "is", "-");
    }

    /**
     * Reads a length: {@code x 7 days}, {@code for two weeks}, {@code x 10/7}, or {@code 7 days} on its own.
     *
     * @param i       int position
     * @param mayBare boolean whether a length without {@code x} or {@code for} is accepted here
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> course(int i, boolean mayBare) {
        boolean next = tokens.is(tokens.skip(i, "the"), "next", "following")
                && tokens.isNumber(tokens.skip(i, "the") + 1);                     // "1 tab daily the next 4 days"
        boolean introduced = next || tokens.is(i, "x", "for", "over", "during");
        int named = nameOfLength(i);
        if (named > i) {
            return length(named, true);
        }
        if (!introduced) {
            PhraseMatch<Course> numbered = cycles.numberedDays(i);
            // "BID another 6 days"
            int count = tokens.is(i, "another", "further") && tokens.isNumber(i + 1) ? i + 1 : i;
            return numbered != null ? numbered : mayBare ? length(count, false) : null;
        }
        int at = next ? i : tokens.is(i, "for") && tokens.is(i + 1, "x") ? i + 2 : i + 1;
        while (tokens.is(at, BEFORE_LENGTH) && !isOneUnit(at)) {
            at++;
        }
        if (schedules.daysPerPeriod(at) != null) {
            return null;                                                           // "for 5 days a week"
        }
        PhraseMatch<Course> found = cycles.numberedDays(at);
        found = found == null ? shortForm(at) : found;
        return found == null ? length(at, true) : found;
    }

    /**
     * Reads the words after a length that leave its end open: {@code or longer}, {@code and more}, {@code minimum},
     * {@code at least}, and the sign of {@code 30 days+}.
     *
     * @param i int position after the length
     * @return int the position after them, or {@code i} when there are none
     */
    int afterOrMore(int i) {
        if (tokens.is(i, "or", "and") && tokens.is(i + 1, "more", "longer", "greater", "beyond")) {
            return i + 2;
        }
        int at = tokens.skip(i, "at", "a", "as", "the");
        boolean plus = tokens.is(i, "+") && tokens.at(i).attached();               // "x 30 days+"
        int next = plus ? i + 1 : tokens.is(at, "minimum", "min", "least") ? at + 1 : i;
        boolean ends = tokens.isEnd(next) || tokens.endsSentence(next) || tokens.is(next, ",", ")", "then");
        return ends ? next : i;
    }

    /**
     * Whether a length is only the least one: {@code for at least 7 days}, {@code x min 30 days}, {@code x 30+ days}.
     *
     * @param first int position where the length begins
     * @param next  int position after it
     * @return boolean {@code true} when the treatment may go on
     */
    boolean isTheLeast(int first, int next) {
        for (int i = first; i < next; i++) {
            if (tokens.is(i, "least", "minimum", "min", "+")) {
                return true;
            }
        }
        return false;
    }

    /** {@code for a week}: here {@code a} is the number. */
    private boolean isOneUnit(int at) {
        return tokens.is(at, "a") && SigVocabulary.DAYS_IN.containsKey(tokens.at(at + 1).word());
    }

    /**
     * Reads a length written as a fraction: {@code 10/7}, {@code 2/52}, {@code 3/12}.
     *
     * @param i int position
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> shortForm(int i) {
        SigToken token = tokens.at(i);
        int slash = token.word().indexOf('/');
        boolean pair = token.kind() == SigToken.Kind.RATIO || token.isNumber() && slash > 0;
        if (!pair || slash < 0 || token.word().indexOf('/', slash + 1) > 0) {
            return null;
        }
        int unit = Course.daysInPart(ExactAmount.parse(token.word().substring(slash + 1)).wholeValue());
        ExactAmount count = ExactAmount.parse(token.word().substring(0, slash));
        if (unit == 0 || count.isZero()) {
            return null;
        }
        Integer nextDays = SigVocabulary.DAYS_IN.get(tokens.at(i + 1).word());
        boolean redundant = nextDays != null && nextDays == unit;                  // "7/7 days", "2/52 weeks"
        boolean unitFollows = !redundant && (nextDays != null || amounts.unit(i + 1) != null);
        return unitFollows ? null : new PhraseMatch<>(Course.of(count, unit), redundant ? i + 2 : i + 1);
    }

    /**
     * Reads {@code weekly x 4} and {@code monthly x 5}: as many weeks or months as doses.
     *
     * @param i     int position
     * @param often Schedule the schedule before it
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> periods(int i, Schedule often) {
        boolean once = often.isRate() && often.times() == 1 || often.isOnceADayAtANamedTime();
        int count = tokens.is(i, "x") && once ? tokens.at(i + 1).wholeValue() : 0;
        boolean ends = tokens.isEnd(i + 2) || tokens.endsSentence(i + 2) || tokens.is(i + 2, ",", "then", ")", "and");
        boolean period = often.days() == 1 || often.days() == 7 || often.days() == 30;
        if (count < 2 || !ends || !period || shortForm(i + 1) != null) {
            return null;
        }
        ExactAmount number = ExactAmount.of(count);
        return new PhraseMatch<>(often.days() == 1 ? Course.ofDaysOrUnits(number)
                : Course.of(number, often.days()), i + 2);
    }

    /**
     * Reads for how long the pharmacy supplies: {@code mitte 3/12}, {@code dispense 90 days supply}. A part of the
     * supply, as in {@code dispense 7 days at a time}, is no length.
     *
     * @param i int position after {@code mitte} or {@code dispense}
     * @param scheduledMitte whether a dose schedule precedes this explicit Mitte instruction
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> supplied(int i, boolean scheduledMitte) {
        int at = tokens.is(i, "for", "x") ? i + 1 : i;
        // "a 3 month supply"
        at = tokens.is(at, "a", "another") && tokens.isNumber(at + 1) ? at + 1 : at;
        PhraseMatch<Course> found = shortForm(at);
        found = found == null ? length(at, true) : found;
        if (found == null) {
            return null;
        }
        if (scheduledMitte && tokens.is(found.next() - 1, "day", "days", "d")) {
            int atInterval = tokens.is(found.next(), ",") ? found.next() + 1 : found.next();
            if (isReleaseInterval(atInterval)) {
                // "mitte 30 days q28 days" supplies 30 days. Keep the release interval in the written SIG.
                return new PhraseMatch<>(found.phrase(), atInterval + 3);
            }
        }
        int after = tokens.skip(found.next(), "with", "and", "no");
        boolean refills = tokens.is(tokens.isNumber(after)
                ? after + 1 : after, "refill", "refills", "repeat", "repeats");
        // "90-day supply for travel" names the supply, "30-day supply at a time" a part of it
        boolean named = tokens.is(found.next() - 1, "supply")
                && !tokens.is(found.next(), "at", "each", "per", "every", "or", "to", "-");
        return named || refills || tokens.isEnd(found.next()) || tokens.is(found.next(), ".", ",", ";", ")", "\n")
                ? found : null;
    }

    private boolean isReleaseInterval(int i) {
        return tokens.is(i, "q") && tokens.isNumber(i + 1) && tokens.at(i + 1).wholeValue() > 0
                && tokens.is(i + 2, "day", "days", "d")
                && (tokens.isEnd(i + 3) || tokens.endsSentence(i + 3) || tokens.is(i + 3, ",", ")"));
    }

    /**
     * Reads for how long a count has to last: {@code to last 30 days}, {@code must last for 3 months}.
     *
     * @param i int position
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> toLast(int i) {
        int at = tokens.skip(i, TO_LAST_PREFIXES);
        boolean last = at > i && tokens.is(at, "last") || tokens.is(at, "lasts", "lasting");
        return last ? length(tokens.skip(at + 1, "for", "at", "least", "the", "a", "minimum", "of"), true) : null;
    }

    /**
     * Reads the length of a course that is to be finished: {@code complete 7 day course}, {@code to finish 10 days}.
     *
     * @param i int position
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> toComplete(int i) {
        int at = tokens.skip(i, TO_COMPLETE_PREFIXES);
        return tokens.in(at, TO_COMPLETE_VERBS)
                ? length(tokens.skip(at + 1, "a", "the", "all", "full", "entire", "total", "of", "x"), true) : null;
    }

    /**
     * Reads the length of the treatment as a whole: {@code for a total of 9 days}, {@code x 9 days in total},
     * {@code 9 day supply}. Written in a later step, it includes the days of the steps before it.
     *
     * @param i int position
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> ofWholeTreatment(int i) {
        boolean total = false;
        int at = tokens.is(i, "x", "for", "over") ? i + 1 : i;
        if (tokens.isFrench() && tokens.is(at + 1, "total") && tokens.is(at + 2, "of")
                && tokens.at(at).text().equalsIgnoreCase("un")) {
            at++;                                                                  // "pour un total de 10 jours"
        }
        while (tokens.is(at, BEFORE_LENGTH) && !isOneUnit(at) || total && tokens.is(at, ":", "duration", "length")) {
            total |= tokens.is(at, "total");
            at++;
        }
        PhraseMatch<Course> length = length(at, true);
        if (length == null) {
            return null;
        }
        int after = tokens.is(length.next(), "in") ? length.next() + 1 : length.next();
        if (tokens.is(after, "total", "altogether") && !tokens.isNumber(after + 1)
                || after > length.next() && tokens.is(after, "all")) {
            return new PhraseMatch<>(length.phrase(), after + 1);
        }
        return total || tokens.is(length.next() - 1, "total", "supply") ? length : null;
    }

    /**
     * Reads a number of days whatever follows it: {@code 7 days} in {@code BID 7 days left eye}.
     *
     * @param i int position
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> numberOfDays(int i) {
        PhraseMatch<Course> length = tokens.isNumber(i) ? length(i, true) : null;
        return length == null || tokens.is(length.next() - 1, "m") ? null : length;  // "3 m" may be minutes
    }

    private PhraseMatch<Course> length(int i, boolean introduced) {
        int before = i - 1;
        while (tokens.is(before, "a", "an", "the", "further", "another")) {
            before--;
        }
        boolean point = !introduced && (tokens.is(before, "from", "at", "since", "until", "till", "til",
                "after", "before", "by") || tokens.is(i - 1, "of") && tokens.is(i + 1, "to", "-"));
        if (point) {
            return null;                                                           // "from 14 weeks", "after a further 9 days"
        }
        boolean one = introduced && tokens.is(i, "a", "another");
        AmountParser.Range count = one
                ? new AmountParser.Range(ExactAmount.ONE, ExactAmount.ONE, false, i, i + 1) : amounts.range(i);
        if (count == null || count.max().isZero()) {
            return null;
        }
        boolean sign = tokens.is(count.next(), "-")
                || tokens.is(count.next(), "+") && tokens.at(count.next()).attached();  // "30+ days"
        int unit = sign ? count.next() + 1 : count.next();
        if (introduced && tokens.at(unit).kind() == SigToken.Kind.LINE_BREAK
                && tokens.at(unit + 1).word().length() > 1
                && SigVocabulary.DAYS_IN.containsKey(tokens.at(unit + 1).word())) {
            unit++;                                                                // "x 3\nmonths"
        }
        unit = tokens.is(unit, "more", "consecutive", "full", "additional") ? unit + 1 : unit;
        boolean nights = introduced && tokens.is(unit, "night", "nights");
        Integer days = nights ? Integer.valueOf(1) : SigVocabulary.DAYS_IN.get(tokens.at(unit).word());
        if (days == null || !introduced && tokens.is(unit, "m") || !isLengthEnd(unit + 1, introduced)) {
            return null;
        }
        if (!introduced && days == 1 && ExactAmount.ONE.isAbove(count.max())) {
            return null;                                                           // "0.33333333 days", "0.5 Day" interval
        }
        if (days == DAYS_A_YEAR && count.max().isAbove(MOST_YEARS)) {
            return null;                                                           // "on this for 10 years" is history
        }
        // "3 weeks on."
        boolean on = tokens.is(unit + 1, "on") && (tokens.isEnd(unit + 2) || tokens.is(unit + 2, "."));
        int next = on || tokens.is(unit + 1, "course", "trial", "supply", "duration", "only")
                || tokens.is(unit + 1, "total") && !tokens.isNumber(unit + 2)
                ? unit + 2 : afterRemaining(unit + 1);
        Course course = Course.of(count.max(), days);
        return new PhraseMatch<>(nights ? course.byNight() : course, next);
    }

    /**
     * {@code 7 days apart} and {@code 2 weeks before surgery} are no lengths, and a bare
     * number of days ends its clause.
     */
    private boolean isLengthEnd(int at, boolean introduced) {
        boolean other = tokens.is(at, "apart", "ago", "later", "between")
                || !introduced && tokens.is(at, "before", "after", "prior")
                || !introduced && tokens.is(at, "on") && (tokens.isEnd(at + 1) || tokens.is(at + 1, "."));
        return !other && (introduced || tokens.isEnd(at) || tokens.in(at, AFTER_BARE_LENGTH) || afterRemaining(at) > at
                || tokens.isFrench() && tokens.is(at, "at") && tokens.is(at + 1, "renew")
                || tokens.is(at, "x") && course(at, false) != null                  // "1 week x 84 days"
                // "7 days 30 days", "7 days 2 refills"
                || tokens.isNumber(at) && length(at, true) != null
                || SigVocabulary.isRefillCount(tokens, tokens.skip(at, "+", "&", "with")));
    }

    /** {@code 9 days left of 14}, {@code 3 days remaining}: the position after what is said about the rest. */
    private int afterRemaining(int i) {
        boolean ends = tokens.isEnd(i + 1) || tokens.endsSentence(i + 1) || tokens.is(i + 1, ",", ")", "of", "in");
        if (!tokens.is(i, "remaining", "left") || !ends) {
            return i;
        }
        int all = tokens.is(i + 1, "of") ? tokens.skip(i + 2, "a", "the", "total") : i + 1;
        if (!tokens.isNumber(all)) {
            return i + 1;
        }
        return tokens.skip(all + 1, "-", "day", "days", "course");
    }

    /**
     * Reads whole days in hours and exact partial days with an explicit first event.
     *
     * @param i int position
     * @param hourly whether the schedule gives an hourly interval
     * @return PhraseMatch the length, or {@code null}
     */
    PhraseMatch<Course> hours(int i, boolean hourly) {
        AmountParser.Range count = tokens.is(i, "x", "for", "over", "during") ? amounts.range(i + 1) : null;
        // A whole number of three-hour units has an exact decimal day length on the card.
        if (hourly && count != null && count.min().sameValue(count.max()) && count.whole() > 0
                && count.whole() % 3 == 0 && tokens.in(count.next(), SigVocabulary.HOUR_WORDS)) {
            int at = tokens.skip(count.next() + 1, ",");
            if (tokens.is(at, "first") && tokens.is(at + 1, "at") && tokens.is(at + 2, "start")
                    && (tokens.isEnd(at + 3) || tokens.endsSentence(at + 3))) {
                ExactAmount days = ExactAmount.of(count.whole()).dividedBy(ExactAmount.of(HOURS_A_DAY));
                return new PhraseMatch<>(Course.of(days, 1), at + 3);
            }
        }
        boolean days = count != null && tokens.in(count.next(), SigVocabulary.HOUR_WORDS)
                && count.whole() >= HOURS_A_DAY
                && count.whole() % HOURS_A_DAY == 0;
        return days ? new PhraseMatch<>(Course.of(ExactAmount.of(count.whole() / HOURS_A_DAY), 1),
                tokens.skip(count.next() + 1, "only")) : null;
    }

    /**
     * Reads the days or weeks a step is for, which may stand before its dose: {@code Day 1:}, {@code on days 2-5},
     * {@code Week 1:}. A dose is taken on every one of the days, but {@code week 1: 1 tab} does not say how often.
     *
     * @param i int position
     * @return PhraseMatch the length of the step, or {@code null}
     */
    PhraseMatch<Course> dayHeader(int i) {
        PhraseMatch<Course> weeks = cycles.weeks.step(i);
        PhraseMatch<Course> days = weeks != null ? null : cycles.numberedDays(tokens.is(i, "on") ? i + 1 : i);
        return days == null ? weeks : new PhraseMatch<>(days.phrase().everyDay(), days.next());
    }

    /**
     * Reads {@code on the first day}, {@code for day one}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int firstDay(int i) {
        int at = tokens.is(i, "on", "for") ? i + 1 : i;
        at = tokens.is(at, "the") ? at + 1 : at;
        boolean first = tokens.is(at, "first") && tokens.is(at + 1, "day") || tokens.is(at, "day")
                && tokens.is(at + 1, "one");
        return first ? at + 2 : -1;
    }

    /**
     * Reads a number of days, weeks or months, whatever stands behind it.
     *
     * @param i int position of the number
     * @return PhraseMatch of Course, or {@code null}
     */
    PhraseMatch<Course> plainLength(int i) {
        return length(i, true);
    }

    // ---- counts of doses and cycles

    /**
     * Reads a length written as a number of doses: {@code x 3 doses}, {@code x 3 injections}, {@code x 1}.
     *
     * @param i    int position
     * @param bare boolean whether any number without a unit is a count of doses here, as in {@code every 5 min x 4}
     * @return PhraseMatch the count, or {@code null}
     */
    PhraseMatch<SigPhrase.DoseCount> doses(int i, boolean bare) {
        int count = tokens.is(i, "x", "for") ? tokens.at(i + 1).wholeValue() : -1;
        if (count < 1 || !tokens.isNumber(i + 1) || shortForm(i + 1) != null) {
            return null;
        }
        if (tokens.is(i + 2, "dose", "doses", "treatments", "applications", "injection", "injections", "shots")
                && schedules.period(i + 3) == null) {
            return new PhraseMatch<>(new SigPhrase.DoseCount(count), tokens.is(i + 3, "only") ? i + 4 : i + 3);
        }
        if (count == 1 && tokens.is(i, "x") && tokens.is(i + 2, "time") && isOnceOnly(i + 3)) {
            return new PhraseMatch<>(new SigPhrase.DoseCount(1), tokens.skip(i + 3, "only"));
        }
        return (count == 1 || bare) && tokens.is(i, "x") && isOnceOnly(i + 2)
                ? new PhraseMatch<>(new SigPhrase.DoseCount(count), i + 2) : null;
    }

    /**
     * Reads how long a dose is taken every so many minutes: {@code every 15 minutes for 6 hours} is 24 doses.
     *
     * @param i       int position
     * @param minutes int minutes between two doses
     * @return PhraseMatch the count, or {@code null}
     */
    PhraseMatch<SigPhrase.DoseCount> dosesWithin(int i, int minutes) {
        int at = tokens.is(i, "x", "for", "over") ? tokens.skip(i + 1, "up", "to", "a", "total", "of", "the", "first",
                "about") : i;
        AmountParser.Range length = at == i ? null : amounts.range(at);
        int unit = length == null ? 0 : tokens.in(length.next(), SigVocabulary.HOUR_WORDS) ? MINUTES_AN_HOUR
                : tokens.is(length.next(), "min", "mins", "minute", "minutes") ? 1 : 0;
        ExactAmount doses = unit == 0 ? ExactAmount.ZERO : length.max().times(unit).dividedBy(ExactAmount.of(minutes));
        return ExactAmount.ONE.isAbove(doses) ? null
                : new PhraseMatch<>(new SigPhrase.DoseCount(doses.ceilingUnits()), length.next() + 1);
    }

    /** {@code x 1} is one dose unless it opens a length, an amount, a rate or something unknown. */
    private boolean isOnceOnly(int at) {
        String word = tokens.at(at).word();
        boolean known = !tokens.at(at).isWord() || word.length() == 1 || SigVocabulary.isKnown(word);
        return known && !SigVocabulary.DAYS_IN.containsKey(word) && amounts.unit(at) == null
                && !SigVocabulary.HOUR_WORDS.contains(word) && !SigVocabulary.SHORT_TIME_WORDS.contains(word)
                && schedules.period(at) == null
                && !tokens.in(at, SigVocabulary.CONTAINERS) && !tokens.in(at, SigVocabulary.PACKING_WORDS)
                && !tokens.is(at, "-", "to", "time", "times", "refill", "refills", "repeat", "repeats", "supply", "rx",
                        "course", "round");
    }

    /**
     * Reads {@code repeat in 7 days}, {@code repeat once after 72 hours}, {@code repeat on day 8}: one more dose or
     * course.
     *
     * @param i int position
     * @return PhraseMatch of SigPhrase.Again with the parsed repeat delay and next token index, or {@code null}
     */
    PhraseMatch<SigPhrase.Again> again(int i) {
        if (!tokens.in(i, AGAIN_LEADERS)) {
            return null;
        }
        int at = tokens.skip(i + 1, "dose", "the", "same", "treatment", "course", "regimen");
        boolean once = tokens.is(at, "once") || tokens.is(at, "x") && tokens.at(at + 1).wholeValue() == 1;
        if (once) {
            at = tokens.is(at, "x") ? at + 2 : at + 1;
        }
        if (tokens.is(at, "on") && tokens.is(at + 1, "day") && tokens.at(at + 2).wholeValue() > 1) {
            return new PhraseMatch<>(new SigPhrase.Again(ExactAmount.of(tokens.at(at + 2).wholeValue() - 1L)), at + 3);
        }
        if (!tokens.is(at, "in", "after")) {
            return once && !tokens.isNumber(at - 1) ? new PhraseMatch<>(new SigPhrase.Again(), at) : null;
        }
        AmountParser.Range wait = amounts.range(at + 1);
        Integer unitDays = wait == null ? null : SigVocabulary.DAYS_IN.get(tokens.at(wait.next()).word());
        boolean inHours = wait != null && unitDays == null && tokens.in(wait.next(), SigVocabulary.HOUR_WORDS);
        if (wait == null || unitDays == null && !inHours) {
            return null;
        }
        ExactAmount after = inHours ? wait.min().dividedBy(ExactAmount.of(24)) : wait.min().times(unitDays);
        int next = wait.next() + 1;
        int end = tokens.is(next, "once")
                ? next + 1 : tokens.is(next, "x") && tokens.at(next + 1).wholeValue() == 1 ? next + 2 : next;
        return new PhraseMatch<>(new SigPhrase.Again(after), end);
    }
}
