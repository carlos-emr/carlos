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

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Reads the times of day at which a dose is taken: parts of the day and times on the clock.
 *
 * @since 2026-12-22
 */
final class DayTimeParser {

    /**
     * A time on the clock.
     *
     * @param clock   DayMoment.Clock the time
     * @param certain boolean whether the words say that it is a time; a bare {@code 8} may be an amount
     * @param next    int position after it
     */
    private record TimeOfDay(DayMoment.Clock clock, boolean certain, int next) {
    }

    /**
     * A later time in a list.
     *
     * @param moment DayMoment the time
     * @param next   int position after it
     */
    private record ListedTime(DayMoment moment, int next) {
    }

    /** Two times this many minutes apart, or closer, are one occasion. */
    private static final int LONGEST_SPAN = 2 * 60;

    private static final int HOURS_A_DAY = 24;
    /** Larger numbers before {@code am} are never a count of tablets. */
    private static final int MOST_COUNTED = 4;

    /** More times than a day has hours: such a list is not read any further. */
    private static final int MOST_LISTED = 24;
    private static final Set<String> COMPLAINTS_OF_A_TIME = Set.of("sickness", "stiffness", "sweats", "terrors",
            "blindness", "sleepiness", "drowsiness", "shift");

    private final SigTokens tokens;
    private final AmountParser amounts;

    /**
     * Reads times of day in one direction.
     *
     * @param tokens  SigTokens the direction
     * @param amounts AmountParser reader of its amounts
     */
    DayTimeParser(SigTokens tokens, AmountParser amounts) {
        this.tokens = tokens;
        this.amounts = amounts;
    }

    /**
     * Reads named parts of the day and times on the clock: {@code at bedtime}, {@code in the morning},
     * {@code at 8 am and 8 pm}, {@code at midnight}.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> timesOfDay(int i) {
        int awake = waking(i);
        if (awake > 0) {
            return new PhraseMatch<>(partOfDay(DayMoment.Part.MORNING), awake);
        }
        int at = afterPreposition(i);
        int name = tokens.at(at).wholeValue() == 12 ? at + 1 : at;                 // "12 midnight", "12 noon"
        if (tokens.is(name, "midnight")) {
            return new PhraseMatch<>(Schedule.at(Set.of(new DayMoment.Clock(0))), name + 1);
        }
        if (at == i && tokens.in(i + 1, COMPLAINTS_OF_A_TIME)) {
            return null;                                                           // "for morning sickness"
        }
        DayMoment.Part part = SigVocabulary.DAY_PARTS.get(tokens.at(name).word());
        if (part != null && (name == at || part == DayMoment.Part.NOON)) {
            int next = tokens.is(name + 1, "time", "meal") ? name + 2 : name + 1;
            int bed = tokens.is(next, "before", "at") ? tokens.skip(next + 1, "the") : -1;
            if (part == DayMoment.Part.EVENING && bed > next
                    && SigVocabulary.DAY_PARTS.get(tokens.at(bed).word()) == DayMoment.Part.BEDTIME) {
                next = bed + 1;                                                    // "evening before bed"
            }
            return withClockTimes(part, next);
        }
        if (tokens.in(at, SigVocabulary.HOUR_WORDS) && tokens.is(at + 1, "of") && tokens.is(at + 2, "sleep")) {
            return new PhraseMatch<>(partOfDay(DayMoment.Part.BEDTIME), at + 3);
        }
        boolean introduced = at > i && tokens.is(i, "at");
        TimeOfDay first = introduced || at == i || middle(at) != null ? clock(at) : null;
        boolean age = first != null && tokens.is(first.next(), "to", "-") && tokens.isNumber(first.next() + 1)
                && SigVocabulary.DAYS_IN.containsKey(tokens.at(first.next() + 2).word());                  // "at 2 to 4 months"
        boolean interval = tokens.is(at - 1, "every", "each") && isDuration(at)
                || isDuration(at) && !tokens.is(at + 1, "h");                      // "at every 8 hours"
        if (first == null || age || interval
                || (introduced ? isAnAmount(first.next()) : !first.certain() || isDuration(at))) {
            return null;
        }
        return clockTimes(first, tokens.is(at, "between"));
    }

    /**
     * Whether two or more times of the day stand here: {@code in the morning and at bedtime}, {@code at 8 am and 8 pm}.
     *
     * @param i int position
     * @return boolean {@code true} for more than one
     */
    boolean listsTimes(int i) {
        PhraseMatch<Schedule> first = timesOfDay(i);
        int joint = first == null ? i : tokens.skip(first.next(), "and", "&", "+");
        PhraseMatch<Schedule> second = first == null || joint == first.next() ? null : timesOfDay(joint);
        return first != null && (first.phrase().times() > 1
                || second != null && !ScheduleCombiner.namesTimesOf(first.phrase(), second.phrase()));
    }

    /**
     * Reads a part of the day between two times on the clock: {@code from 8 to 20}, {@code between 0800 and 2000}.
     *
     * @param i      int position
     * @param hourly boolean whether a dose is taken every so many hours, so that even two hours limit it
     * @return int the position after it, or -1
     */
    int window(int i, boolean hourly) {
        if (!hourly && span(i, false) != null) {
            return -1;                                                             // "between 10 and 11 pm"
        }
        TimeOfDay start = tokens.is(i, "from", "between") ? limitOfWindow(i + 1) : null;
        TimeOfDay end = start != null && tokens.is(start.next(), "to", "-", "and", "&", "until", "till")
                ? limitOfWindow(start.next() + 1) : null;
        boolean amount = end != null && !end.certain()
                && (isAnAmount(end.next()) || SigVocabulary.DAYS_IN.containsKey(tokens.at(end.next()).word()));
        return end == null || amount ? -1 : end.next();
    }

    /**
     * Reads two times on the clock with a dash or {@code to} between them: {@code 8 am - 8 pm}. Two hours or less are
     * one time, and three times in a row are a list.
     *
     * @param i int position
     * @return int the position after the second time, or -1
     */
    int fromTo(int i) {
        int at = tokens.skip(i, "from", "between", "at");
        TimeOfDay start = span(at, false) == null ? oneTime(at) : null;
        TimeOfDay end = start != null && start.certain() && tokens.is(start.next(), "-", "to", "until", "till")
                ? oneTime(start.next() + 1) : null;
        boolean list = end != null && tokens.is(end.next(), "-") && oneTime(end.next() + 1) != null;
        return end == null || !end.certain() || list ? -1 : end.next();
    }

    private TimeOfDay limitOfWindow(int i) {
        TimeOfDay time = oneTime(i);
        int value = time == null && tokens.at(i).text().length() == 4 ? tokens.at(i).wholeValue() : -1;
        boolean military = value >= 0 && value < 2400 && value % 100 < 60;         // "from 0800 to 2000"
        return military ? new TimeOfDay(new DayMoment.Clock(value / 100 * 60 + value % 100), true, i + 1) : time;
    }

    /** {@code on waking}, {@code when you wake up}. */
    private int waking(int i) {
        if (!tokens.is(i, "on", "upon", "after", "when", "at")) {
            return -1;
        }
        int at = tokens.skip(i + 1, "you", "patient", "first");
        boolean named = tokens.is(at, "waking", "awakening", "wakening", "rising", "arising")
                || tokens.is(i, "when") && tokens.is(at, "wake", "wakes", "awaken", "awakens", "rise", "arise");
        return named && !tokens.in(at + 1, SigVocabulary.HOUR_WORDS) ? tokens.skip(at + 1, "up") : -1;
    }

    private int afterPreposition(int i) {
        int at = tokens.is(i, "in", "at", "on", "every", "each", "with", "before", "after", "during", "w") ? i + 1 : i;
        return tokens.skip(at, "the", "your", "each", "every", "early", "late");
    }

    private PhraseMatch<Schedule> clockTimes(TimeOfDay first, boolean between) {
        Set<DayMoment> times = new LinkedHashSet<>();
        times.add(first.clock());
        int next = addListed(times, first.next(), first.certain(), between);
        if (!first.certain() && (first.clock().minutes() == 0 || isPartOfALength(next))) {
            return null;                                                           // "at 0, 2 and 6 months"
        }
        next = times.size() == 1 ? dashedTimes(next, times) : next;
        return new PhraseMatch<>(Schedule.at(times), next);
    }

    /** The numbers before {@code months} in {@code at 2 months} and {@code at 2, 4 and 6 months} are no hours. */
    private boolean isPartOfALength(int i) {
        return SigVocabulary.DAYS_IN.containsKey(tokens.at(i).word()) || tokens.is(i, "and", "&")
                && tokens.isNumber(i + 1) && SigVocabulary.DAYS_IN.containsKey(tokens.at(i + 2).word());
    }

    /**
     * Adds the times that follow in a list: {@code at 8 am, noon and 8 pm}.
     *
     * @param times   Set of DayMoment the first time, to which the others are added
     * @param i       int position after the first time
     * @param certain boolean whether the first is certainly a time, so that a bare number after it is none
     * @param between boolean whether each time may be the start of an hour: {@code between 8 and 9 am and 8 and 9 pm}
     * @return int the position after the list
     */
    private int addListed(Set<DayMoment> times, int i, boolean certain, boolean between) {
        DayMoment first = times.iterator().next();
        int last = first.usualMinute();
        int next = i;
        for (int k = 0; k < MOST_LISTED && tokens.is(next, "and", ",", "&", "+"); k++) {
            boolean comma = tokens.is(next, ",") && !tokens.is(next + 1, "and", "&");
            int at = tokens.is(next, ",") && !comma ? next + 2 : next + 1;
            TimeOfDay span = between ? span(at, true) : null;                      // "and 8 and 9 pm"
            TimeOfDay more = span == null ? clock(at) : span;
            if (more == null) {
                ListedTime named = otherTime(at, times);
                if (named == null || comma && named.moment().usualMinute() <= last) {
                    break;
                }
                last = named.moment().usualMinute();
                times.add(named.moment());
                next = named.next();
                continue;
            }
            if (comma && more.certain() && times.stream().anyMatch(known -> isSameTime(known, more.clock()))) {
                next = more.next();                                                // "at bedtime, 10 pm"
                continue;
            }
            // "1 am and 2 pm" counts tablets, "at noon and 2 pm" does not
            boolean count = first instanceof DayMoment.Part && !tokens.is(i - 2, "at") && at == next + 1
                    && tokens.at(at).isNumber() && tokens.at(at).wholeValue() <= MOST_COUNTED;
            if (count || isBeforeOrAfter(at, first) || isAnAmount(more.next()) || certain && !more.certain()
                    || SigVocabulary.DAYS_IN.containsKey(tokens.at(more.next()).word())) {
                break;
            }
            // "at 8, 2 and 8": without am or pm the hours run on through the day.
            boolean afternoon = !more.certain() && more.clock().minutes() <= last && more.clock().minutes() < 12 * 60;
            last = more.clock().minutes() + (afternoon ? 12 * 60 : 0);
            times.add(new DayMoment.Clock(last));
            next = more.next();
        }
        return next;
    }

    /**
     * {@code noon} or {@code at bedtime} in a list with times on the clock. {@code 8 am and in the morning} may be one
     * time, and in {@code 1 tab at 8 am and at bedtime 2 tabs} the bedtime belongs to the next dose.
     */
    private ListedTime otherTime(int i, Set<DayMoment> times) {
        int at = afterPreposition(i);
        TimeOfDay clock = at > i && !isBeforeOrAfter(at, times.iterator().next()) ? clock(at) : null;
        DayMoment.Part part = SigVocabulary.DAY_PARTS.get(tokens.at(at).word());
        if (part == null && (clock == null || !clock.certain())) {
            return null;
        }
        DayMoment found = part == null ? clock.clock() : part;
        int next = part == null ? clock.next() : tokens.is(at + 1, "time", "meal") ? at + 2 : at + 1;
        boolean ownTime = !tokens.isNumber(next) && times.stream().noneMatch(known -> isSameTime(known, found));
        return ownTime ? new ListedTime(found, next) : null;
    }

    private static boolean isSameTime(DayMoment first, DayMoment second) {
        return first.equals(second) || first instanceof DayMoment.Part part && second instanceof DayMoment.Clock clock
                && part.admits(clock) || second instanceof DayMoment.Part name && first instanceof DayMoment.Clock time
                && name.admits(time);
    }

    /**
     * {@code 8 am - 1 pm - 6 pm}: three or more. Two times with a dash between them are the
     * start and the end of a period.
     */
    private int dashedTimes(int i, Set<DayMoment> times) {
        Set<DayMoment> more = new LinkedHashSet<>();
        int next = i;
        TimeOfDay time = tokens.is(next, "-") ? clock(next + 1) : null;
        for (int count = 0; time != null && time.certain() && count < HOURS_A_DAY; count++) {
            more.add(time.clock());
            next = time.next();
            time = tokens.is(next, "-") ? clock(next + 1) : null;
        }
        if (more.size() < 2) {
            return i;
        }
        times.addAll(more);
        return next;
    }

    /**
     * What looks like a time is an amount or a count: {@code at 8 tablets}, {@code at 2x daily},
     * but not {@code at 8 x 7 days}.
     */
    private boolean isAnAmount(int next) {
        return amounts.unit(next) != null || tokens.is(next, "times") || tokens.is(next, "x")
                && !tokens.isNumber(next + 1) && tokens.at(next + 1).kind() != SigToken.Kind.RATIO;
    }

    /** {@code 8 h} without {@code at} is a length of time. */
    private boolean isDuration(int i) {
        return tokens.isNumber(i) && tokens.in(i + 1, SigVocabulary.HOUR_WORDS);
    }

    /** {@code each night, two hours before bed} and {@code at 8 am, 2 h before food} name one time, not two. */
    private boolean isBeforeOrAfter(int i, DayMoment first) {
        boolean word = first instanceof DayMoment.Part && !tokens.is(i + 1, "h");  // "matin et 20 h"
        return isDuration(i) && (word || tokens.is(i + 2, "before", "after", "prior", "later", "apart", "from",
                "following", "between"));
    }

    /**
     * Reads the times on the clock after a part of the day: {@code in the morning (8 am)} is one time,
     * {@code every morning at 9 am and 9 pm} contradicts itself.
     *
     * @param part DayMoment.Part the part of the day
     * @param next int position after it
     * @return PhraseMatch the schedule
     */
    PhraseMatch<Schedule> withClockTimes(DayMoment.Part part, int next) {
        Schedule named = partOfDay(part);
        TimeOfDay time = tokens.is(next, "at", "@", "(", "around") ? clock(next + 1) : null;
        if (time == null || !time.certain()) {
            Set<DayMoment> times = new LinkedHashSet<>(Set.of(part));
            int last = addListed(times, next, true, false);
            boolean mixed = times.stream().anyMatch(DayMoment.Clock.class::isInstance);  // "at noon and 8 pm"
            boolean supper = tokens.is(next - 1, "supper", "dinner") && times.contains(DayMoment.Part.BEDTIME);
            return mixed || supper ? new PhraseMatch<>(Schedule.at(times), last)
                    : new PhraseMatch<>(named, times.size() == 1 ? last : next);
        }
        boolean agrees = true;
        int after = next;
        while (time != null && time.certain()) {
            agrees &= part.admits(time.clock());
            after = time.next();
            time = tokens.is(after, "and", ",", "&") ? clock(after + 1) : null;
        }
        after = tokens.is(next, "(") && tokens.is(after, ")") ? after + 1 : after;
        return new PhraseMatch<>(agrees ? named : named.doubted(SigDoubt.SCHEDULES_DIFFER), after);
    }

    /** One time on the clock, or the hour or two in which one dose is taken. */
    private TimeOfDay clock(int i) {
        TimeOfDay span = span(i, false);
        return span == null ? oneTime(i) : span;
    }

    /** {@code between 10 and 11 pm}, {@code at 8-9 am}. {@code 1-2 am} may count tablets. */
    private TimeOfDay span(int i, boolean listed) {
        boolean between = listed || tokens.is(i, "between", "from");
        TimeOfDay start = oneTime(tokens.is(i, "between", "from") ? i + 1 : i);
        boolean joined = start != null
                && (tokens.is(start.next(), "-", "to") || between && tokens.is(start.next(), "and", "&"));
        TimeOfDay end = joined ? oneTime(start.next() + 1) : null;
        if (end == null || !end.certain()) {
            return null;
        }
        int last = end.clock().minutes();
        int first = start.clock().minutes();
        first += !start.certain() && last > 12 * 60 && first < 12 * 60 ? 12 * 60 : 0;
        boolean count = !between && !tokens.is(i - 1, "at", "around", "about", "@") && !start.certain()
                && start.clock().minutes() <= MOST_COUNTED * 60;
        return !count && last > first && last - first <= LONGEST_SPAN
                ? new TimeOfDay(new DayMoment.Clock(first), true, end.next()) : null;
    }

    /**
     * {@code 8 am}, {@code 8:30 pm}, {@code 0800}, {@code 20:00 h}, {@code 8 o'clock}, or a bare
     * {@code 8} that is not certain.
     */
    private TimeOfDay oneTime(int i) {
        TimeOfDay middle = middle(i);
        if (middle != null) {
            return middle;
        }
        SigToken token = tokens.at(i);
        int minutes;
        boolean certain = token.kind() == SigToken.Kind.CLOCK_TIME;
        if (certain) {
            minutes = token.wholeValue();
        } else if (isMilitaryTime(i)) {
            certain = true;
            minutes = token.wholeValue() / 100 * 60 + token.wholeValue() % 100;
        } else {
            minutes = token.isNumber() && token.wholeValue() >= 0 && token.wholeValue() <= 24
                    ? token.wholeValue() * 60 : -1;
        }
        if (minutes < 0 || minutes > 24 * 60) {
            return null;
        }
        int next = i + 1;
        if (tokens.is(next, "am", "pm")) {
            if (minutes >= 13 * 60) {
                return null;
            }
            minutes = minutes % (12 * 60) + (tokens.is(next, "pm") ? 12 * 60 : 0);
            certain = true;
            next++;
        } else if (tokens.is(next, "o") && tokens.is(next + 1, "clock")) {
            certain = true;
            next += 2;
        } else if (tokens.in(next, SigVocabulary.HOUR_WORDS) || tokens.is(next, "o'clock", "oclock")) {
            certain = true;
            next++;
        } else if (minutesAfterHour(next) >= 0) {
            certain = true;
            minutes += minutesAfterHour(next);
            next++;
        }
        return new TimeOfDay(new DayMoment.Clock(minutes % (24 * 60)), certain, next);
    }

    /** {@code mid-morning}, {@code mid-afternoon}: between two of the named times, so none of them is meant. */
    private TimeOfDay middle(int i) {
        int part = tokens.is(i, "mid") ? tokens.skip(i + 1, "-") : i;
        int hour = part > i && tokens.is(part, "morning", "am") || tokens.is(i, "midmorning") ? 10
                : part > i && tokens.is(part, "afternoon", "pm") || tokens.is(i, "midafternoon") ? 15
                : part > i && tokens.is(part, "day") ? 12 : 0;
        return hour == 0 ? null : new TimeOfDay(new DayMoment.Clock(hour * 60), true, part + 1);
    }

    /** The minutes in {@code h30}, the second half of the French time {@code 8h30}, or -1. */
    private int minutesAfterHour(int i) {
        String word = tokens.at(i).word();
        boolean time = word.length() == 3 && word.charAt(0) == 'h' && Character.isDigit(word.charAt(1))
                && Character.isDigit(word.charAt(2))
                && word.charAt(1) < '6' && tokens.at(i).attached() && tokens.at(i - 1).wholeValue() < 24;
        return time ? Character.getNumericValue(word.charAt(1)) * 10 + Character.getNumericValue(word.charAt(2)) : -1;
    }

    private boolean isMilitaryTime(int i) {
        String digits = tokens.at(i).text();
        // not "four"
        boolean typed = tokens.at(i).isNumber() && digits.length() == 4 && Character.isDigit(digits.charAt(0));
        int value = typed ? tokens.at(i).wholeValue() : -1;
        // "500 mg am, 1000 mg pm"
        boolean time = value >= 0 && value < 2400 && value % 100 < 60 && amounts.unit(i + 1) == null;
        return time && (digits.startsWith("0") || tokens.is(i - 1, "at", "and", ",", "&")
                || tokens.in(i + 1, SigVocabulary.HOUR_WORDS));
    }

    static Schedule partOfDay(DayMoment.Part part) {
        return Schedule.at(Set.of(part));
    }
}
