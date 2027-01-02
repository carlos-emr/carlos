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

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads how often a dose is taken: codes, counts per period, intervals, days and times of day.
 *
 * @since 2026-12-22
 */
final class ScheduleParser {

    /**
     * A period after a count: {@code daily}, {@code per week}, {@code in 24 hours}.
     *
     * @param days int its length in days
     * @param next int position after it
     */
    record Period(int days, int next) {
    }

    private static final Map<String, Schedule> CODES = buildCodes();

    /** Count words and how many each means. */
    private static final Map<String, Integer> COUNT_WORDS = Map.of("once", 1, "twice", 2, "thrice", 3);

    /** After one of these, or at the end, a bare {@code once} is a single dose and not the start of "once daily". */
    private static final Set<String> AFTER_ONCE = Set.of(".", ",", ";", "\n", ")", "(", "only", "as",
            "prn", "for", "x", "now",
            "today", "tonight", "then", "and", "at", "on", "orally", "daily", "by", "po", "if",
            "when", "-", "with", "after",
            "before", "in", "to", "stat", "immediately", "asap", "within");

    private static final int HOURS_A_DAY = 24;
    private static final int DAYS_A_WEEK = 7;
    private static final int DAYS_A_MONTH = 30;
    /** An amount for fewer hours is the speed of an infusion or a patch. */
    private static final int SHORTEST_INTERVAL = 4;
    private static final int LARGEST_DAILY_COUNT = 8;

    private static Map<String, Schedule> buildCodes() {
        Map<String, Schedule> map = new HashMap<>();
        code(map, "bid bd bds", Schedule.rate(2, 1));
        code(map, "tid tds", Schedule.rate(3, 1));
        code(map, "qid qds", Schedule.rate(4, 1));
        code(map, "od", Schedule.rate(1, 1).withFromOd());
        code(map, "qd daily everyday qday qdaily die", Schedule.rate(1, 1));
        code(map, "qwk qw weekly qweekly qweek q1week", Schedule.rate(1, 7));
        code(map, "fortnightly q2week", Schedule.rate(1, 14));
        code(map, "monthly qmonthly qmonth q1month", Schedule.rate(1, 30));
        code(map, "q3month", Schedule.rate(1, 90));
        code(map, "qod eod", Schedule.everyDays(2));
        code(map, "qow eow", Schedule.alternateWeeks());
        code(map, "biweekly biw", Schedule.rate(1, 7).doubted(SigDoubt.BIWEEKLY));
        code(map, "mwf", Schedule.on(EnumSet.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)));
        code(map, "tiw", Schedule.rate(3, 7));
        code(map, "weekdays", Schedule.on(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)));
        code(map, "stat now immediately today tonight", Schedule.once());
        code(map, "hourly qhourly qh", Schedule.everyHours(1));
        code(map, "qhs hs nightly", DayTimeParser.partOfDay(DayMoment.Part.BEDTIME));
        code(map, "qam", DayTimeParser.partOfDay(DayMoment.Part.MORNING));
        code(map, "qnoon", DayTimeParser.partOfDay(DayMoment.Part.NOON));
        code(map, "qpm", DayTimeParser.partOfDay(DayMoment.Part.EVENING));
        return Map.copyOf(map);
    }

    /** Reads the times of day. */
    final DayTimeParser dayTimes;
    private final SigTokens tokens;
    private final AmountParser amounts;

    /**
     * Reads schedules of one direction.
     *
     * @param tokens  SigTokens the direction
     * @param amounts AmountParser reader of its amounts
     */
    ScheduleParser(SigTokens tokens, AmountParser amounts) {
        this.tokens = tokens;
        this.amounts = amounts;
        dayTimes = new DayTimeParser(tokens, amounts);
    }

    private static void code(Map<String, Schedule> target, String words, Schedule schedule) {
        for (String word : words.split(" ")) {
            target.put(word, schedule);
        }
    }

    /**
     * Reads a schedule, or a range of two such as {@code BID-TID}, which counts as the more frequent one. In
     * {@code BID daily} and {@code every day twice a day} the days add nothing; {@code daily BID} may be a
     * contradiction.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> schedule(int i) {
        int days = tokens.is(i, "daily") ? -1 : everyDay(i);
        PhraseMatch<Schedule> often = days > 0 ? singleOrRange(days) : null;
        if (isSeveralADay(often)) {
            return often;
        }
        PhraseMatch<Schedule> found = singleOrRange(i);
        int after = isSeveralADay(found) ? everyDay(found.next()) : -1;
        return after > 0 ? new PhraseMatch<>(found.phrase(), after) : found;
    }

    private static boolean isSeveralADay(PhraseMatch<Schedule> found) {
        return found != null && found.phrase().isDailyRate() && found.phrase().times() > 1;
    }

    /**
     * Reads {@code daily} or {@code every day}, which may stand beside a schedule that says how often.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int everyDay(int i) {
        boolean two = tokens.is(i, "every", "each") && tokens.is(i + 1, "day");
        return two ? i + 2 : tokens.is(i, "daily", "everyday") ? i + 1 : -1;
    }

    private PhraseMatch<Schedule> singleOrRange(int i) {
        PhraseMatch<Schedule> first = single(i);
        if (first == null || !first.phrase().isRate() || !tokens.is(first.next(), "-", "to", "or", "/")) {
            return first;
        }
        PhraseMatch<Schedule> second = single(first.next() + 1);
        if (second == null || !second.phrase().isRate()) {
            return first;
        }
        Schedule low = first.phrase();
        Schedule high = second.phrase();
        if (low.isHourly() && high.isHourly() && low.hours() < high.hours()) {
            // "q4h-q6h", "every 4 hours to every 6 hours"
            return new PhraseMatch<>(low.named("Q" + low.hours() + "-" + high.hours() + "H"), second.next());
        }
        int week = SigVocabulary.DAYS_IN.getOrDefault("week", 7);
        if (low.days() > week && low.times() == 1 && high.days() <= week && high.times() > 1) {
            // "every 3 weeks / 3 times a week": one of the two is a slip
            return new PhraseMatch<>(low.doubted(SigDoubt.ALTERNATIVE_SCHEDULE), second.next());
        }
        boolean rising = (long) high.times() * low.days() >= (long) low.times() * high.days();
        return rising ? new PhraseMatch<>(high.named(low.code() + "-" + high.code()), second.next()) : first;
    }

    /**
     * Reads one schedule.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> single(int i) {
        PhraseMatch<Schedule> found = atIntervals(i);
        found = found == null ? code(i) : found;
        found = found == null ? oneTime(i) : found;
        found = found == null ? countPerPeriod(i) : found;
        found = found == null ? countInHours(i) : found;
        found = found == null ? daysPerPeriod(i) : found;
        found = found == null ? daysOfMonth(i) : found;
        found = found == null ? interval(i) : found;
        found = found == null ? perPeriod(i) : found;
        found = found == null ? daysOfTheWeek(i) : found;
        return found == null ? dayTimes.timesOfDay(i) : found;
    }

    // ---- codes and single doses

    /** {@code BID}, {@code q6h}, {@code weekly}. A code that 2026.08 saves is saved with the letters as typed. */
    private PhraseMatch<Schedule> code(int i) {
        PhraseMatch<Schedule> named = tokens.is(i, "weekly") ? daysOfTheWeek(i + 1) : null;
        if (named != null && named.phrase().weekdays().size() > 1) {
            return named;                                                          // "weekly on Monday and Friday"
        }
        // "4/hourly", "6 h hourly": what the number says is not read, so "hourly" alone would be wrong
        boolean ofNumber = tokens.is(i, "hourly", "hrly") && tokens.is(i - 1, "/", "+", "x", "h", "th", "rd", "nd")
                && tokens.isNumber(i - 2);
        Schedule known = ofNumber ? null : CODES.get(tokens.at(i).word());
        // "daily once" is once daily
        boolean once = tokens.is(i, "daily") && tokens.is(i + 1, "once") && !tokens.is(i + 2, "only")
                && period(i + 2) == null;
        return known == null ? null : new PhraseMatch<>(asTyped(known, i, i), once ? i + 2 : i + 1);
    }

    private Schedule asTyped(Schedule schedule, int first, int last) {
        String typed = tokens.text().substring(tokens.at(first).start(), tokens.at(last).end());
        boolean abbreviation = !schedule.code().equals("OD") && schedule.code().indexOf(' ') < 0;
        return abbreviation && SigText.sameAscii(typed, schedule.code()) ? schedule.named(typed) : schedule;
    }

    /** {@code one time only}. */
    private PhraseMatch<Schedule> oneTime(int i) {
        boolean one = tokens.at(i).wholeValue() == 1 && tokens.is(i + 1, "time") && !tokens.is(i - 1, "at");
        boolean ends = tokens.isEnd(i + 2) || tokens.endsSentence(i + 2) || tokens.is(i + 2, ",", ")");
        boolean only = tokens.is(i + 2, "only", "dose");
        return one && (ends || only) ? new PhraseMatch<>(Schedule.once(), ends ? i + 2 : i + 3) : null;
    }

    // ---- a count and a period

    /** {@code once daily}, {@code 3 times a day}, {@code 2x/day}, {@code 1-2 times per week}, {@code 3 hourly}. */
    private PhraseMatch<Schedule> countPerPeriod(int written) {
        int i = tokens.is(written, "from") ? written + 1 : written;                // "from 1 to 2 times daily"
        // "q4 times per day" gives a count. Only an explicit daily period disambiguates this use of q.
        if (tokens.is(i, "q") && tokens.isNumber(i + 1) && tokens.is(i + 2, "times")) {
            Period daily = period(i + 3);
            return daily != null && daily.days() == 1
                    ? new PhraseMatch<>(countedRate(tokens.at(i + 1).wholeValue(), 1), daily.next()) : null;
        }
        Integer word = COUNT_WORDS.get(tokens.at(i).word());
        PhraseMatch<Schedule> nth = word != null ? null : nthHour(i, "hourly", "hrly");
        return word != null ? wordCount(i, word) : nth != null ? nth : numberCount(i);
    }

    /** {@code 6th hourly}, {@code 6 th hourly}, {@code sixth hourly}: every six hours. */
    private PhraseMatch<Schedule> nthHour(int i, String... units) {
        boolean apart = tokens.isNumber(i) && tokens.is(i + 1, "th", "rd", "nd");
        int hours = apart ? tokens.at(i).wholeValue() : ordinal(i);
        int unit = apart ? i + 2 : i + 1;
        return hours > 1 && tokens.is(unit, units)
                ? new PhraseMatch<>(Schedule.everyHours(hours), unit + 1) : null;
    }

    /** {@code at 6 hour intervals}, {@code at weekly intervals}, {@code at intervals of 6 hours}. */
    private PhraseMatch<Schedule> atIntervals(int i) {
        if (!tokens.is(i, "at", "in")) {
            return null;
        }
        boolean named = tokens.is(i + 1, "intervals") && tokens.is(i + 2, "of");
        int at = named ? i + 3 : i + 1;
        AmountParser.Range count = amounts.range(at);
        PhraseMatch<Schedule> every = count != null ? everyCount(at, count)
                : tokens.is(at, "hourly", "daily", "weekly", "monthly") ? code(at) : null;
        boolean intervals = every != null && (named || tokens.is(every.next(), "interval", "intervals"));
        return intervals ? new PhraseMatch<>(every.phrase(), named ? every.next() : every.next() + 1) : null;
    }

    private PhraseMatch<Schedule> wordCount(int i, int word) {
        int count = word;
        int at = afterRepeatedCount(i + 1, word);
        if (tokens.is(at, "or", "to", "-", "/")) {
            Integer more = COUNT_WORDS.get(tokens.at(at + 1).word());
            boolean times = tokens.isNumber(at + 1) && tokens.is(at + 2, "times", "time", "x");
            count = Math.max(count, more != null ? more : times ? tokens.at(at + 1).wholeValue() : count);
            at = more != null ? at + 2 : times ? at + 3 : at;
        }
        Period period = count == 1 && tokens.is(at, "within") ? null : period(at);  // "once within 24 h"
        if (period != null) {
            return new PhraseMatch<>(countedRate(count, period.days()), period.next());
        }
        PhraseMatch<Schedule> rate = codeAfterCount(at, count);
        if (rate != null) {
            return rate;
        }
        boolean ends = tokens.isEnd(at) || tokens.in(at, AFTER_ONCE);
        return count == 1 && ends ? new PhraseMatch<>(Schedule.once(), at) : null;
    }

    /** {@code once, daily}, {@code once BID}: the word says how many times on each occasion of the code. */
    private PhraseMatch<Schedule> codeAfterCount(int i, int count) {
        boolean comma = tokens.is(i, ",");
        int at = comma ? i + 1 : i;
        // Another count word contradicts this one: "once twice daily".
        PhraseMatch<Schedule> next = tokens.is(at, "x", "once", "twice", "thrice") ? null : single(at);
        if (next == null || next.phrase().isOnce() || comma && next.phrase().isMoments()) {
            return null;
        }
        Schedule rate = next.phrase();
        if (count == 1) {
            return new PhraseMatch<>(rate, next.next());
        }
        long combined = (long) count * rate.times();
        Schedule scaled = combined > 0 && combined <= (long) HOURS_A_DAY * rate.days()
                ? Schedule.rate((int) combined, rate.days())
                : Schedule.rate(1, rate.days()).doubted(SigDoubt.IMPLAUSIBLE_RATE);
        return new PhraseMatch<>(scaled, next.next());
    }

    /** {@code twice (2x) daily}: the count said again in digits. */
    private int afterRepeatedCount(int i, int count) {
        if (!tokens.is(i, "(") || tokens.at(i + 1).wholeValue() != count) {
            return i;
        }
        int at = tokens.is(i + 2, "x", "times", "time") ? i + 3 : i + 2;
        return tokens.is(at, ")") ? at + 1 : i;
    }

    private PhraseMatch<Schedule> numberCount(int i) {
        boolean marked = tokens.is(i, "x") && !tokens.is(i + 1, "x");              // "x 3 daily"
        AmountParser.Range count = amounts.range(marked ? i + 1 : i);
        if (count == null) {
            return null;
        }
        int at = count.next();
        int unit = tokens.is(at, "-") ? at + 1 : at;
        if (!marked && tokens.is(unit, "hrly", "hourly") && count.min().wholeValue() > 0) {
            return new PhraseMatch<>(hours(i, count.min().wholeValue(), count, unit), unit + 1);
        }
        boolean times = tokens.is(at, "times", "time", "x", "dose", "doses");
        // "x 3 day" is a length, not three times a day.
        boolean length = marked && !times && tokens.is(at, "day", "week", "month", "fortnight");
        if (length || !marked && !times || count.whole() < 1 && !tokens.is(at, "times", "time", "x")) {
            return null;
        }
        int next = times ? at + 1 : at;
        int most = count.whole();
        AmountParser.Range more = times && tokens.is(next, "or", "to", "-", "/") ? amounts.range(next + 1) : null;
        // "2x or 3x daily"
        if (more != null && more.whole() >= most && tokens.is(more.next(), "times", "time", "x")) {
            most = more.whole();
            next = more.next() + 1;
        }
        Period period = period(next);
        return period == null ? null : new PhraseMatch<>(countedRate(most, period.days()), period.next());
    }

    /** {@code 100 times daily}, {@code 0 times weekly}: nobody means that. */
    private static Schedule countedRate(int times, int days) {
        boolean plausible = times > 0 && days > 0 && times <= (long) HOURS_A_DAY * days;
        return plausible ? Schedule.rate(times, days) : Schedule.rate(1, Math.max(1, days)).doubted(SigDoubt.IMPLAUSIBLE_RATE);
    }

    /**
     * Reads {@code 2/day}, {@code 2 per day} right after a dose: two of them a day.
     *
     * @param i int position after the dose
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> dosesADay(int i) {
        AmountParser.Range count = amounts.range(i);
        boolean daily = count != null && count.whole() > 0 && count.whole() <= LARGEST_DAILY_COUNT
                && tokens.is(count.next(), "/", "per") && tokens.is(count.next() + 1, "day", "d");
        return daily ? new PhraseMatch<>(Schedule.rate(count.whole(), 1), count.next() + 2) : null;
    }

    /**
     * Reads the period after a count.
     *
     * @param i int position
     * @return Period the period, or {@code null}
     */
    Period period(int i) {
        switch (tokens.at(i).word()) {
            case "daily", "everyday" -> {
                return new Period(1, i + 1);
            }
            case "weekly", "wkly" -> {
                return new Period(7, i + 1);
            }
            case "fortnightly" -> {
                return new Period(14, i + 1);
            }
            case "monthly" -> {
                return new Period(30, i + 1);
            }
            default -> {
                int at = afterPeriodOpener(i);
                return at > i ? namedPeriod(i, at)
                        : tokens.is(i, "day", "week", "month", "fortnight") ? namedPeriod(i, i) : null;
            }
        }
    }

    /** Start of the count or time unit in e.g. “within each 12 hours”, or the original position. */
    int afterPeriodOpener(int i) {
        return tokens.is(i, "a", "an", "per", "/", "each", "every", "in", "within", "any")
                ? tokens.skip(i + 1, "a", "any", "one", "the", "each") : i;
    }

    private Period namedPeriod(int i, int at) {
        if (tokens.is(at, "daily", "weekly", "monthly")) {                         // "3x/daily"
            return period(at);
        }
        AmountParser.Amount count = amounts.amount(at);
        if (count != null) {
            int number = count.value().wholeValue();
            int unit = tokens.is(count.next(), "-") ? count.next() + 1 : count.next();
            Integer days = SigVocabulary.DAYS_IN.get(tokens.at(count.next()).word());
            if (days != null && number > 0 && tokens.is(i, "in", "within", "every", "per", "/")) {
                int periodDays = SigText.safeMultiplyDays(number, days);
                return periodDays < 1 ? null : new Period(periodDays, count.next() + 1);
            }
            return number == HOURS_A_DAY && tokens.in(unit, SigVocabulary.HOUR_WORDS) ? new Period(1, unit + 1) : null;
        }
        Integer days = SigVocabulary.DAYS_IN.get(tokens.at(at).word());
        return days == null ? null : new Period(days, at + 1);
    }

    /** {@code 1 in 12 hours}, {@code 2 in 1 day}: how many in each period. */
    private PhraseMatch<Schedule> countInHours(int i) {
        int count = tokens.isNumber(i) && tokens.is(i + 1, "in") ? tokens.at(i).wholeValue() : -1;
        int length = tokens.isNumber(i + 2) ? tokens.at(i + 2).wholeValue() : -1;
        if (count < 1 || length < 1) {
            return null;
        }
        if (tokens.in(i + 3, SigVocabulary.HOUR_WORDS)) {
            return length % count == 0 ? new PhraseMatch<>(Schedule.everyHours(length / count), i + 4) : null;
        }
        Integer days = SigVocabulary.DAYS_IN.get(tokens.at(i + 3).word());
        int periodDays = days == null ? -1 : SigText.safeMultiplyDays(length, days);
        return periodDays < 1 ? null : new PhraseMatch<>(countedRate(count, periodDays), i + 4);
    }

    /**
     * Reads a number of days in each week or month: {@code 5 days a week}, {@code 3 nights per week},
     * {@code for 7 days each month}, {@code the first 12 days of every month}.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> daysPerPeriod(int i) {
        int seventh = tokens.at(i).isNumber() && tokens.at(i).word().endsWith("/7") ? i + 1 : -1;
        Period weekly = seventh < 0 ? null : period(seventh);
        if (weekly != null && weekly.days() == DAYS_A_WEEK) {                      // "1/7 weekly"
            ExactAmount days = tokens.at(i).value().times(DAYS_A_WEEK);
            return new PhraseMatch<>(Schedule.daysAWeek(days.wholeValue()), weekly.next());
        }
        int at = tokens.skip(tokens.is(i, "for", "on", "x") ? i + 1 : i, "the", "first", "last");
        AmountParser.Range count = tokens.isNumber(at) ? amounts.range(at) : null;
        int unit = count == null || count.whole() < 1 ? 0 : tokens.is(count.next(), "day", "days", "d", "night",
                "nights", "evenings", "mornings") ? 1 : tokens.is(count.next(), "week", "weeks") ? DAYS_A_WEEK : 0;
        if (unit == 0) {
            return null;
        }
        int after = count.next() + 1;
        boolean of = tokens.is(after, "of");
        boolean length = tokens.is(i, "x") && tokens.is(after, "weekly", "monthly");  // "x 14 days weekly"
        Period period = of ? period(tokens.skip(after + 1, "each", "every", "the", "a"))
                : tokens.is(after, "a", "per", "/", "each", "every", "weekly", "monthly") ? period(after) : null;
        int days = SigText.safeMultiplyDays(count.whole(), unit);
        if (days < 1 || period == null || length || days > period.days()) {        // "x 90 d every week"
            return null;
        }
        boolean week = period.days() == DAYS_A_WEEK && unit == 1;
        return week ? new PhraseMatch<>(Schedule.daysAWeek(days), period.next())
                : period.days() == DAYS_A_MONTH ? new PhraseMatch<>(Schedule.daysAMonth(days), period.next()) : null;
    }

    /**
     * Reads numbered days of the month: {@code on the 1st of each month}, {@code on the first Monday of every month},
     * {@code on days 1 to 12 of each month}.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> daysOfMonth(int i) {
        int at = tokens.skip(i, "on", "the");
        boolean several = tokens.is(at, "days") || tokens.is(at, "day") && tokens.isNumber(at + 1);
        AmountParser.Range days = several ? amounts.range(at + 1) : null;
        if (days == null && (at == i || ordinal(at) == 0)) {
            return null;
        }
        int next = days != null ? days.next() : tokens.is(at + 1, "day") || weekday(at + 1) != null ? at + 2 : at + 1;
        boolean month = tokens.is(next, "of") && tokens.is(next + 1, "each", "every", "the", "a")
                && tokens.is(next + 2, "month");
        int count = days == null ? 1 : days.whole() - days.min().wholeValue() + 1;
        boolean known = days == null || days.whole() > 0 && days.min().wholeValue() > 0 && !days.reversed();
        return !month || !known ? null
                : new PhraseMatch<>(count == 1 ? Schedule.rate(1, DAYS_A_MONTH) : Schedule.daysAMonth(count), next + 3);
    }

    /** The number in {@code third} and {@code 3rd}, or 0. */
    int ordinal(int i) {
        SigToken token = tokens.at(i);
        return token.isWord() && token.wholeValue() > 0
                ? token.wholeValue() : SigVocabulary.ORDINALS.getOrDefault(token.word(), 0);
    }

    // ---- intervals

    /** {@code every 6 hours}, {@code q4-6h}, {@code every other day}, {@code alternate days}, {@code every morning}. */
    private PhraseMatch<Schedule> interval(int i) {
        if (tokens.is(i, "at") && tokens.is(i + 1, "every", "each")) {
            return interval(i + 1);                                                // "at every 8 hours"
        }
        int n = tokens.skip(i + 1, "the");                                         // French: "toutes les 8 heures"
        if (tokens.is(i, "alternate", "alternating")) {
            return alternate(n);
        }
        if (!tokens.is(i, "every", "q", "each")) {
            return null;
        }
        if (tokens.is(n, "other", "second", "alternate")) {
            return everyOther(n + 1);
        }
        PhraseMatch<Schedule> nth = nthHour(n, "hour", "hr", "h", "hourly", "hrly");
        if (nth != null) {
            return nth;                                                            // "every 6th hour"
        }
        int ord = ordinal(n);
        Integer unit = ord < 2 ? null : tokens.is(n + 1, "night", "evening", "morning")
                ? Integer.valueOf(1) : SigVocabulary.DAYS_IN.get(tokens.at(n + 1).word());
        // "every 3rd day", "every 3rd night", "every third week"
        if (unit != null) {
            int periodDays = SigText.safeMultiplyDays(unit, ord);
            if (periodDays < 1) {
                return new PhraseMatch<>(Schedule.rate(1, 1).doubted(SigDoubt.IMPLAUSIBLE_RATE), n + 2);
            }
            return new PhraseMatch<>(unit == 1
                    ? Schedule.everyDays(periodDays) : Schedule.rate(1, periodDays), n + 2);
        }
        if (tokens.is(n, "daily", "weekly", "monthly")) {
            return single(n);
        }
        AmountParser.Range count = amounts.range(n);
        if (count != null) {
            return everyCount(i, count);
        }
        if (tokens.in(n, SigVocabulary.HOUR_WORDS)) {
            return new PhraseMatch<>(Schedule.everyHours(1), n + 1);
        }
        Integer days = tokens.is(n, "m") ? null : SigVocabulary.DAYS_IN.get(tokens.at(n).word());
        if (days != null) {
            return new PhraseMatch<>(Schedule.rate(1, days), days == 1 ? afterOfTheWeek(n + 1) : n + 1);
        }
        DayMoment.Part part = SigVocabulary.DAY_PARTS.get(tokens.at(n).word());
        return part == null ? null : dayTimes.withClockTimes(part, n + 1);
    }

    private PhraseMatch<Schedule> alternate(int n) {
        if (tokens.is(n, "week", "weeks")) {
            return new PhraseMatch<>(Schedule.alternateWeeks(), n + 1);
        }
        boolean nights = SigVocabulary.DAY_PARTS.containsKey(tokens.at(n).word()) && tokens.at(n).word().endsWith("s");
        return tokens.is(n, "day", "days") || nights ? new PhraseMatch<>(Schedule.everyDays(2), n + 1) : null;
    }

    /** After {@code every other}. */
    private PhraseMatch<Schedule> everyOther(int at) {
        if (tokens.is(at, "week")) {
            return new PhraseMatch<>(Schedule.alternateWeeks(), at + 1);
        }
        if (SigVocabulary.DAY_PARTS.containsKey(tokens.at(at).word())) {
            return new PhraseMatch<>(Schedule.everyDays(2), at + 1);
        }
        DayOfWeek weekday = weekday(at);
        if (weekday != null) {
            return new PhraseMatch<>(Schedule.onAlternateWeeks(EnumSet.of(weekday)), at + 1);
        }
        Integer days = SigVocabulary.DAYS_IN.get(tokens.at(at).word());
        int week = afterOfTheWeek(at + 1);
        if (days != null && days == 1 && week > at + 1) {
            // "1 tab on Monday, 2 tabs every other day of the week": all other days, or alternate days
            return new PhraseMatch<>(Schedule.otherDays(0).doubted(SigDoubt.OTHER_DAYS), week);
        }
        return days == null ? null
                : new PhraseMatch<>(days == 1 ? Schedule.everyDays(2) : Schedule.rate(1, 2 * days), at + 1);
    }

    /** {@code every 4-6 hours}: the shorter interval counts. {@code every 2 weeks}, {@code every 3rd day}. */
    private PhraseMatch<Schedule> everyCount(int i, AmountParser.Range count) {
        int number = count.min().wholeValue();
        int at = tokens.is(count.next(), "-") ? count.next() + 1 : count.next();
        boolean hours = tokens.in(at, SigVocabulary.HOUR_WORDS) || tokens.is(at, "hourly", "hrly");
        int halves = number < 1 && hours ? count.min().times(2).wholeValue() : 0;
        if (halves > 2) {
            Schedule every = Schedule.everyHalfHours(halves);                      // "every 1.5-3 hours"
            boolean range = count.whole() * 2 > halves;
            return new PhraseMatch<>(asTyped(range ? every.named(every.code().replace("H", "-" + count.whole() + "H"))
                    : every, i, at), at + 1);
        }
        if (number < 1) {
            return null;
        }
        if (hours) {
            return new PhraseMatch<>(hours(i, number, count, at), at + 1);
        }
        if (tokens.is(at, "weekly")) {
            int periodDays = SigText.safeMultiplyDays(DAYS_A_WEEK, number);
            Schedule weekly = periodDays < 1
                    ? Schedule.rate(1, 1).doubted(SigDoubt.IMPLAUSIBLE_RATE)
                    : Schedule.rate(1, periodDays);
            return new PhraseMatch<>(weekly, at + 1);
        }
        if (tokens.is(at, "min", "mins", "minute", "minutes")) {
            return new PhraseMatch<>(Schedule.everyMinutes(number, count.whole()), at + 1);
        }
        Integer days = SigVocabulary.DAYS_IN.get(tokens.at(at).word());
        if (days == null) {
            return null;
        }
        int periodDays = SigText.safeMultiplyDays(days, number);
        if (periodDays < 1) {
            return new PhraseMatch<>(Schedule.rate(1, 1).doubted(SigDoubt.IMPLAUSIBLE_RATE), at + 1);
        }
        Schedule every = days == 1 ? Schedule.everyDays(periodDays) : Schedule.rate(1, periodDays);
        return new PhraseMatch<>(asTyped(every, i, at), at + 1);
    }

    private Schedule hours(int i, int number, AmountParser.Range count, int unit) {
        Schedule every = Schedule.everyHours(number);
        if (count.whole() > number) {
            every = every.named("Q" + number + "-" + count.whole() + "H");
        }
        return asTyped(every, i, unit);
    }

    /** {@code per day}, {@code /day}, {@code a week}, {@code /24 h}: once in the period. */
    private PhraseMatch<Schedule> perPeriod(int i) {
        int hours = tokens.is(i, "/", "per") && tokens.isNumber(i + 1) && tokens.in(i + 2, SigVocabulary.HOUR_WORDS)
                ? tokens.at(i + 1).wholeValue() : 0;
        if (hours >= SHORTEST_INTERVAL) {
            return new PhraseMatch<>(Schedule.everyHours(hours), i + 3);
        }
        String unit = tokens.at(i + 1).word();
        Integer days = SigVocabulary.DAYS_IN.get(unit);
        boolean per = days != null
                && (tokens.is(i, "/") ? !unit.equals("m") : tokens.is(i, "per", "a", "an") && unit.length() > 1);
        return per ? new PhraseMatch<>(Schedule.rate(1, days), i + 2) : null;
    }

    // ---- days of the week

    /**
     * {@code Mon, Wed and Fri}, {@code Mon-Fri}, {@code except Sundays}, {@code on weekends}, {@code all other days}.
     */
    private PhraseMatch<Schedule> daysOfTheWeek(int i) {
        boolean except = tokens.is(i, "except");
        int at = except ? i + 1 : i;
        at = tokens.is(at, "on", "every", "each", "for", "q") ? at + 1 : at;
        at = except ? tokens.skip(at, "the") : at;
        Set<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
        int next = at + 1;
        if (tokens.is(at, "weekend", "weekends")) {
            days.addAll(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY));
        } else if (tokens.is(at, "weekdays", "weekday", "workdays", "workday", "weeknights", "weeknight")
                || at > i && tokens.is(at, "week") && tokens.is(at + 1, "days")) {
            days.addAll(EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY));
            next = tokens.is(at, "week") ? at + 2 : next;
        } else if (SigVocabulary.WEEKDAYS.containsKey(tokens.at(at).word())) {
            next = namedDays(at, days);
        } else {
            return tokens.is(i, "every", "each", "q") ? null : otherDays(at);
        }
        if (except) {
            days = EnumSet.complementOf(EnumSet.copyOf(days));
        }
        return days.isEmpty() ? null : new PhraseMatch<>(Schedule.on(days), tokens.is(next, "only") ? next + 1 : next);
    }

    /** Collects a list or range of weekdays and answers the position after it. */
    private int namedDays(int i, Set<DayOfWeek> days) {
        DayOfWeek last = SigVocabulary.WEEKDAYS.get(tokens.at(i).word());
        days.add(last);
        int next = i + 1;
        boolean list = tokens.is(next, "-") && weekday(next + 1) != null && tokens.is(next + 2, "-")
                && weekday(next + 3) != null;
        while (true) {
            int at = tokens.skip(next, ",", "/", "&", "and", "+", ".");            // "Mon. Wed. Fri."
            boolean through = !list && tokens.is(at, "-", "to", "through", "thru", "until", "till", "til");
            at = through || list && tokens.is(at, "-") ? at + 1 : at;
            // "on Monday and on Thursday"
            at = at > next && tokens.is(at, "on", "every", "each", "the") && weekday(at + 1) != null ? at + 1 : at;
            DayOfWeek day = weekday(at);
            if (day == null) {
                return next;
            }
            for (DayOfWeek between = last; through && between != day; between = between.plus(1)) {
                days.add(between);
            }
            days.add(day);
            last = day;
            next = at + 1;
        }
    }

    private DayOfWeek weekday(int i) {
        return SigVocabulary.WEEKDAYS.get(tokens.at(i).word());
    }

    /** {@code all other days}, {@code the other 4 days}, {@code the rest of the week}. */
    private PhraseMatch<Schedule> otherDays(int i) {
        int at = tokens.skip(i, "all", "the");
        if (tokens.is(at, "other", "remaining")) {
            int count = tokens.isNumber(at + 1) ? tokens.at(at + 1).wholeValue() : 0;
            int days = count > 0 ? at + 2 : at + 1;
            return tokens.is(days, "days")
                    ? new PhraseMatch<>(Schedule.otherDays(count), afterOfTheWeek(days + 1)) : null;
        }
        boolean rest = tokens.is(at, "rest") && tokens.is(at + 1, "of") && tokens.is(at + 2, "the")
                && tokens.is(at + 3, "week");
        return rest ? new PhraseMatch<>(Schedule.otherDays(0), at + 4) : null;
    }

    private int afterOfTheWeek(int i) {
        return tokens.is(i, "of") && tokens.is(i + 1, "the") && tokens.is(i + 2, "week") ? i + 3 : i;
    }

}
