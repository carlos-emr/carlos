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
 * Recognises the parts of a direction that carry numbers or dosing words and are not doses: what a
 * tablet is taken with, when a dose is taken in relation to a meal or a procedure, dates, conditions
 * and changes.
 *
 * <p>Every method answers the position after the phrase, or -1 when there is none.
 *
 * @since 2026-12-22
 */
final class NoteParser {

    private static final int NONE = -1;
    /** Verbs that hold a drug for some time. */
    static final String[] HOLDS = {"hold", "withhold", "skip", "omit", "stop", "pause"};
    /** Verbs that name the first dose: {@code start with 2 tabs}. */
    private static final String[] STARTS = {"start", "starting", "starts", "started", "begin", "beginning", "commence",
            "commencing", "initiate", "initiating"};

    /** What stands before a dose on top of the others: {@code another tablet}, {@code a second dose}. */
    private static final String[] FURTHER = {"another", "extra", "additional", "second", "third", "fourth"};
    /** What follows {@code another} and {@code one more} when no unit does. */
    private static final String[] AFTER_ONE_MORE = {"if", "when", "for", "as", "prn", "in", "after", "at", "later",
            "tonight", "tomorrow", ",", ")", ";"};

    /** What a sentence about the patient's complaint opens with. */
    private static final String[] COMPLAINTS = {"symptoms", "sx", "hx", "history", "had", "has", "having",
            "cough", "rash", "fever",
            "pain", "headache", "nausea", "vomiting", "diarrhea", "diarrhoea", "constipation",
            "insomnia", "itch", "itching",
            "swelling", "sick", "ill", "unwell", "off"};

    /** Verbs that say how a dose is handled each time it is taken. */
    private static final String[] HANDLED = {"rinse", "shake", "spit", "swish", "gargle", "crush",
            "crushed", "chew", "chewed",
            "dissolve", "swallow", "mix", "massage", "rub", "wipe", "blot", "rotate", "clean", "wash",
            "tilt", "breathe", "exhale",
            "press", "wait"};

    /** Verbs of advice that is followed for some time: {@code wear sling x 2 weeks}. */
    static final String[] LASTING = {"wear", "sleep", "rest", "elevate", "stay", "remain", "avoid", "ice",
            "soak", "limit", "refrain", "abstain", "drive", "drink", "swim", "exercise", "work"};
    /** {@code no sex x 7 days}. */
    static final String[] ABSTAINED_FROM = {"sex", "sexual", "intercourse", "alcohol", "sports", "gym",
            "swimming", "lifting", "driving", "work", "school", "exercise"};
    /** What is kept dry or clean for some time, unlike a bottle that is kept in the fridge. */
    private static final String[] KEPT = {"dressing", "area", "cast", "splint", "brace", "sling", "site", "incision",
            "bandage", "skin", "off", "still", "elevated"};

    /** Words that open a check of something measured. */
    static final String[] CHECKS = {"check", "recheck", "monitor", "measure", "test", "record", "track"};

    /** Words of something that is measured or done some time later. */
    static final Set<String> LATER = Set.of("follow", "followup", "follow-up", "fu", "f", "rtc", "rv", "appt",
            "appointment", "return", "review", "reassess", "re-assess", "reevaluate", "re-evaluate", "recheck",
            "re-check", "check", "monitor", "test", "tests", "measure", "weigh", "see", "seen", "call", "book",
            "report", "contact", "refill", "refills", "renew", "renewal", "replace", "discard", "cancel", "visit",
            "back", "lab", "labs", "bloodwork", "blood", "bw", "level", "levels", "culture", "swab", "x-ray",
            "ultrasound", "scan", "referral", "refer", "consult", "surgery", "op", "postop", "until", "next", "last",
            "since", "wait", "good", "expires", "expiry", "keep", "store", "reduce", "increase", "stop", "hold");

    private static final int HOURS_A_DAY = 24;
    private static final int MOST_MEALS = 6;

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    private final DoseParser doses;

    /**
     * Reads the notes of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     * @param doses     DoseParser reader of its doses
     */
    NoteParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules, DoseParser doses) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        this.doses = doses;
    }

    // ---- amounts that are not doses

    /**
     * Reads an amount that is not a dose.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int aside(int i) {
        int next = doses.concentration(i);
        next = next < 0 ? perBodyWeight(i) : next;
        next = next < 0 ? packageSize(i) : next;
        next = next < 0 ? amountOfElement(i) : next;
        next = next < 0 ? takenWith(i) : next;
        next = next < 0 ? statedTotal(i) : next;
        next = next < 0 ? hoursOnAndOff(i) : next;
        next = next < 0 ? cycleName(i) : next;
        return next < 0 ? date(i) : next;
    }

    /** {@code 80 mg/kg/day divided}: how the dose was worked out, not what is taken. */
    private int perBodyWeight(int i) {
        AmountParser.Range amount = amounts.range(i);
        AmountParser.Unit unit = amount == null ? null : amounts.unit(amount.next());
        if (unit == null || !tokens.is(unit.next(), "/", "per")) {
            return NONE;
        }
        int body = unit.next() + 1;
        boolean perBody = !tokens.is(body, "square", "sq")
                && (doses.isOfTheBody(body) || !unit.unit().isCounted() && tokens.is(body, "min"));
        if (!perBody) {
            return NONE;
        }
        int next = tokens.isNumber(body) ? body + 2 : body + 1;
        while (tokens.is(next, "/", "per")
                && tokens.is(next + 1, "dose", "day", "d", "24h", "hr", "h", "hour", "min", "week")) {
            next += 2;
        }
        int divided = tokens.skip(next, "in", ",");
        divided = tokens.isNumber(divided) ? divided + 1 : divided;                // "in 3 divided doses"
        return tokens.is(divided, "divided", "div") ? tokens.skip(divided + 1, "doses") : next;
    }

    /** {@code 30 g tube}, {@code 2 x 100 mL bottles}: how much was handed out. */
    private int packageSize(int i) {
        AmountParser.Range size = amounts.range(i);
        boolean several = size != null && (tokens.is(size.next(), "x") || tokens.isNumber(size.next()));
        size = several ? amounts.range(tokens.skip(size.next(), "x")) : size;
        AmountParser.Unit unit = size == null ? null : amounts.unit(size.next());
        boolean measured = unit != null && (unit.unit().isStrength() || unit.unit() == DoseUnit.MILLILITRE);
        int container = measured && tokens.is(unit.next(), "-") ? unit.next() + 1 : measured ? unit.next() : i;
        return measured && tokens.in(container, SigVocabulary.CONTAINERS) ? container + 1 : NONE;
    }

    /**
     * {@code (65 mg elemental iron)}, {@code 60 mg of elemental calcium}: what a tablet holds of the element alone,
     * which is less than the strength its label may name.
     */
    private int amountOfElement(int i) {
        AmountParser.Range amount = amounts.range(i);
        AmountParser.Unit unit = amount == null ? null : amounts.unit(amount.next());
        int at = unit == null || !unit.unit().isStrength() ? i : tokens.skip(unit.next(), "of");
        return at > i && tokens.is(at, "elemental")
                ? tokens.skip(at + 1, "iron", "fe", "calcium", "ca", "magnesium", "zinc", "zn") : NONE;
    }

    /**
     * Reads a measure of something to drink: {@code a full glass of water}, {@code 8 oz of juice}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int measureOfDrink(int i) {
        int next = afterMeasure(i);
        return next > 0 && tokens.in(next - 1, SigVocabulary.DRINKS) ? next : NONE;
    }

    /** The position after {@code a full glass of water}, {@code 8 oz}, or -1. */
    private int afterMeasure(int i) {
        int at = tokens.skip(i, "a", "the", "at", "least", "about", "full", "large", "small", "tall", "no", "not",
                "more", "than");
        AmountParser.Range count = amounts.range(at);
        int measure = count == null ? at : count.next();
        if (!tokens.in(measure, SigVocabulary.OTHER_MEASURES) || count == null && tokens.is(measure, "l")) {
            return NONE;                                                           // "in L eye"
        }
        int next = tokens.skip(measure + 1, "of");
        boolean choice = tokens.in(next, SigVocabulary.DRINKS) && tokens.is(next + 1, "or", "/")
                && tokens.in(next + 2, SigVocabulary.DRINKS);
        next = choice ? next + 2 : next;                                           // "in 1/2 cup water or juice"
        return tokens.in(next, SigVocabulary.DRINKS) ? next + 1 : next;
    }

    /** {@code with a full glass of juice}, {@code in 8 oz}, {@code with 1 tab} of another drug. */
    private int takenWith(int i) {
        if (tokens.is(i, "with") && tokens.is(i - 1, STARTS)) {
            return NONE;                                                           // "start with 2 tabs"
        }
        int measured = tokens.is(i, "in", "with", "into") ? afterMeasure(i + 1) : NONE;
        if (measured > 0) {
            return measured;
        }
        PhraseMatch<Dose> other = tokens.is(i, "with", "alongside") && tokens.isNumber(i + 1)
                ? doses.dose(i + 1) : null;
        return other == null ? NONE : other.next();
    }

    /**
     * Reads the words that lead to the dose a treatment begins with: {@code start with}, {@code beginning at},
     * {@code initially}.
     *
     * @param i int position
     * @return int the position after them, or -1
     */
    int leadToFirstDose(int i) {
        boolean start = tokens.is(i, STARTS) && tokens.is(i + 1, "with", "at");
        return start ? tokens.skip(i + 2, "only", "just", "taking") : tokens.is(i, "initially") ? i + 1 : NONE;
    }

    /** {@code total daily dose 1000 mg}: a strength that sums up what was written before. */
    private int statedTotal(int i) {
        if (!tokens.is(i, "total", "=")) {
            return NONE;
        }
        AmountParser.Range amount = amounts.range(tokens.skip(i + 1, "daily", "dose", "of", "=", ":"));
        AmountParser.Unit unit = amount == null ? null : amounts.unit(amount.next());
        if (unit == null || !unit.unit().isStrength()) {
            return NONE;
        }
        ScheduleParser.Period period = schedules.period(unit.next());
        return period != null ? period.next() : tokens.is(i, "=") ? NONE : unit.next();
    }

    /** {@code 12 hours on, 12 hours off}: how long a patch stays on. */
    private int hoursOnAndOff(int i) {
        AmountParser.Range on = amounts.range(i);
        if (on == null || !tokens.in(on.next(), SigVocabulary.HOUR_WORDS) || !tokens.is(on.next() + 1, "on")) {
            return NONE;
        }
        AmountParser.Range off = amounts.range(tokens.skip(on.next() + 2, ",", "and", "/", "&", "then"));
        return off != null && tokens.in(off.next(), SigVocabulary.HOUR_WORDS) && tokens.is(off.next() + 1, "off")
                ? off.next() + 2 : NONE;
    }

    /**
     * Reads {@code 12 hours on, 12 hours off} when it fills a day.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int partsOfADay(int i) {
        int next = hoursOnAndOff(i);
        AmountParser.Range on = next < 0 ? null : amounts.range(i);
        AmountParser.Range off = on == null ? null
                : amounts.range(tokens.skip(on.next() + 2, ",", "and", "/", "&", "then"));
        return off != null && on.whole() + off.whole() == HOURS_A_DAY ? next : NONE;
    }

    /** {@code on a 28 day cycle}. */
    private int cycleName(int i) {
        if (!tokens.is(i, "on") || !tokens.is(i + 1, "a") || !tokens.isNumber(i + 2)) {
            return NONE;
        }
        return tokens.is(i + 4, "cycle") ? i + 5 : tokens.is(i + 5, "cycle") ? i + 6 : NONE;
    }

    /**
     * Reads numbers that may be a date or a part of the dose: {@code 500 mg on 1/4 BID}. At the end of a part they are
     * a date.
     *
     * @param i int position
     * @return int the position after them, or -1
     */
    int dateOrCount(int i) {
        int next = tokens.is(i, "on") && tokens.at(i + 1).kind() != SigToken.Kind.DATE ? numericDate(i + 1) : NONE;
        boolean ends = tokens.isEnd(next) || tokens.endsSentence(next)
                || tokens.is(next, ",", ")", "and", "&", "then");
        return ends ? NONE : next;
    }

    /** {@code starting tomorrow}, {@code from March 3, 2026}, {@code until 12/31}. */
    private int date(int i) {
        if (!tokens.is(i, "starting", "start", "from", "until", "till", "since", "beginning", "by")) {
            return tokens.is(i, "on") ? numericDate(i + 1) : NONE;
        }
        int at = tokens.skip(i + 1, "on", "date", ":", "from");
        if (tokens.is(at, "tomorrow", "today", "tonight", "now", "immediately")
                || SigVocabulary.WEEKDAYS.containsKey(tokens.at(at).word())
                && !(tokens.is(i, "from") && tokens.is(at + 1, "to", "-", "through", "thru", "till", "until", "and", ","))) {
            return at + 1;
        }
        boolean day = tokens.at(at + 1).wholeValue() > 0;
        if (tokens.in(at, SigVocabulary.MONTHS) && day) {
            return afterYear(at + 2);
        }
        if (tokens.at(at).wholeValue() > 0 && tokens.in(at + 1, SigVocabulary.MONTHS)) {
            return afterYear(at + 2);
        }
        return numericDate(at);
    }

    /** {@code 12/31}, {@code 2026-01-05}, {@code 1-4}. */
    private int numericDate(int i) {
        if (amounts.unit(i + 1) != null) {
            return NONE;                                                           // "Start 1/2 tab"
        }
        SigToken.Kind kind = tokens.at(i).kind();
        if (kind == SigToken.Kind.DATE || kind == SigToken.Kind.RATIO || tokens.isNumber(i)
                && tokens.at(i).word().contains("/")) {
            return i + 1;
        }
        boolean dashes = tokens.isNumber(i) && tokens.is(i + 1, "-") && tokens.isNumber(i + 2);
        return dashes ? i + 3 : NONE;
    }

    private int afterYear(int i) {
        int year = tokens.is(i, ",") ? i + 1 : i;
        int value = tokens.at(year).wholeValue();
        return value >= 2000 && value < 2100 ? year + 1 : i;
    }

    // ---- when a dose is taken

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
     * A dose on top of the others.
     *
     * @param amount int where an amount of its own may stand: the {@code 2} of {@code another 2 tablets}
     * @param next   int the position after the phrase
     */
    record Further(int amount, int next) {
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
            if (tokens.is(at, "if", "when", "unless", "prn")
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
        return tokens.is(next, "if", "when", "unless") ? NONE : next;              // "not at night if drowsy"
    }

    /**
     * Reads {@code before each of your 3 main meals}, {@code with 2 meals a day}: so many doses a day.
     *
     * @param i int position
     * @return PhraseMatch the schedule, or {@code null}
     */
    PhraseMatch<Schedule> countedMeals(int i) {
        int at = tokens.is(i, "with", "before", "after", "during", "at", "w")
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
        if (tokens.is(i, "ac", "pc", "cc")) {
            return new PhraseMatch<>(new SigPhrase.WithMeals(false), i + 1);
        }
        int at = tokens.is(i, "with", "before", "after", "during", "at", "w") ? i + 1 : i;
        at = tokens.skip(at, "the", "your");
        boolean each = tokens.is(at, "each", "every", "all");
        at = each ? at + 1 : at;
        at = tokens.is(at, "main") ? at + 1 : at;
        return tokens.is(at, "meals") || each && tokens.is(at, "meal")
                ? new PhraseMatch<>(new SigPhrase.WithMeals(each), at + 1) : null;
    }

    // ---- checks, holds and handling

    /**
     * Whether the clause around a position is about something measured: {@code recheck INR in 2 days}.
     *
     * @param i int position
     * @return boolean {@code true} when a measurement opens the clause
     */
    boolean isAboutMeasurement(int i) {
        int at = tokens.skip(tokens.clauseStart(i), "check", "recheck", "repeat", "monitor", "measure",
                "test", "your", "the",
                "please", "home", "serum", "fasting");
        return tokens.at(at).kind() == SigToken.Kind.MEASUREMENT || tokens.is(at, "blood", "bloodwork", "lab", "labs");
    }

    /**
     * Whether a length says how long something is checked, not how long the drug
     * is taken: {@code check BP daily x 7 days}, {@code INR weekly x 30 days},
     * but not {@code eGFR 60 x 30 days}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when it directly follows a check, without a comma or a full stop
     */
    boolean isLengthOfCheck(int opened, int i) {
        int opens = i;
        while (opens > opened && !tokens.endsSentence(opens - 1)
                && !tokens.is(opens - 1, ",", "(", ")", "and", "&", "then")) {
            opens--;
        }
        if (tokens.is(opens - 1, "with")) {
            return false;                                                          // "BID with weekly INR x 30 days"
        }
        opens = tokens.skip(opens, "please", "also", "with", "to");
        if (opens >= i || tokens.is(opens, CHECKS)) {
            return opens < i;
        }
        boolean often = isMeasured(opens);
        int at = opens;
        while (often && at < i && schedules.schedule(at) == null) {
            at++;
        }
        return often && at < i;
    }

    /**
     * Whether something is measured at a position, with or without how often: {@code BP}, {@code weekly INR},
     * {@code daily weights}.
     *
     * @param i int position
     * @return boolean {@code true} when a measurement follows
     */
    boolean isMeasured(int i) {
        PhraseMatch<Schedule> often = schedules.schedule(i);
        int what = often == null ? i : often.next();
        return tokens.at(what).kind() == SigToken.Kind.MEASUREMENT
                || tokens.is(what, "blood", "bloodwork", "lab", "labs")
                || often != null
                && tokens.is(what, "weight", "weights", "weighing", "test", "tests", "testing", "monitoring");
    }

    /**
     * Whether a line holds nothing but a measurement and its target, and the next line says how often it is checked.
     *
     * @param i int position of the line end
     * @return boolean {@code true} for {@code INR 2.0-3.0} above {@code twice weekly}
     */
    boolean isMeasurementHeading(int i) {
        boolean heading = tokens.at(i).kind() == SigToken.Kind.LINE_BREAK && isAboutMeasurement(i)
                && schedules.schedule(i + 1) != null && !doses.opensDose(i + 1);
        for (int at = tokens.clauseStart(i); heading && at < i; at++) {
            heading = tokens.at(at).kind() != SigToken.Kind.WORD
                    || tokens.is(at, "target", "goal", "check", "recheck", "repeat", "monitor");
        }
        return heading;
    }

    /**
     * Whether a semicolon or a colon only separates two parts of a check: {@code Monitor BP weekly; daily if high},
     * {@code BP: twice weekly}.
     *
     * @param i int position of the semicolon or the colon
     * @return boolean {@code true} when a schedule without a dose follows a measurement
     */
    boolean isCheckContinued(int i) {
        int next = tokens.skip(i + 1, "\n");
        return tokens.is(i, ";", ":") && isAboutMeasurement(i) && schedules.schedule(next) != null
                && !doses.opensDose(next);
    }

    /**
     * Whether a colon stands before a result: {@code Last INR on 1/4: 2.5}, {@code INR: 2.5 daily}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the colon
     * @return boolean {@code true} when something was measured and a number without a unit of dosing follows
     */
    boolean isResult(int opened, int i) {
        AmountParser.Range result = tokens.is(i, ":") && isMeasurementNamed(opened, i) ? amounts.range(i + 1) : null;
        return result != null && amounts.unit(result.next()) == null;
    }

    /**
     * Whether a colon stands between something measured and a number that may be its result or the dose:
     * {@code INR: 2.5 mg daily}. No dose is written as {@code INR: 1 tab daily} for its result.
     *
     * @param opened int position where the note opened
     * @param i      int position of the colon
     * @return boolean {@code true} when the number is not a whole one and has a unit of dosing
     */
    boolean isResultOrDose(int opened, int i) {
        boolean heading = tokens.is(i, ":") && opened == i - 1 && tokens.at(opened).kind() == SigToken.Kind.MEASUREMENT;
        AmountParser.Range result = heading ? amounts.range(i + 1) : null;
        return result != null && result.whole() < 0 && amounts.unit(result.next()) != null;
    }

    /**
     * Whether something measured is named in a note.
     *
     * @param opened int position where the note opened
     * @param end    int position up to which it is read
     * @return boolean {@code true} for {@code Last INR on 1/4}
     */
    boolean isMeasurementNamed(int opened, int end) {
        int at = opened;
        while (at < end && tokens.at(at).kind() != SigToken.Kind.MEASUREMENT) {
            at++;
        }
        return at < end;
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

    /**
     * Whether a length says how long a drug is held, not how long it is taken: {@code hold x 2 days},
     * {@code hold metformin x 3 days}, but not {@code hold if SBP < 100 x 7 days}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when only the name of what is held stands between
     */
    boolean isLengthOfHold(int opened, int i) {
        int before = i - 1;
        while (tokens.is(before, "dose", "doses", "it", "the", "drug", "medication", "med", "for")) {
            before--;
        }
        if (tokens.is(before, HOLDS)) {
            return true;
        }
        boolean names = tokens.is(opened, HOLDS);
        for (int at = opened + 1; names && at < i; at++) {
            names = tokens.isWord(at)
                    && !tokens.is(at, "if", "when", "unless", "for", "before", "until", "while", "during", "as", "and");
        }
        return names;
    }

    /**
     * Whether a note that is a sentence of its own tells how long a complaint has lasted: {@code Rash x 2 weeks}.
     *
     * @param opened int position where the note opened
     * @return boolean {@code true} when it opens with a complaint
     */
    boolean isLengthOfComplaint(int opened) {
        return tokens.clauseStart(opened) == opened && tokens.is(opened, COMPLAINTS);
    }

    /**
     * Whether a length may be that of the advice before it: {@code wear sling x 2 weeks}. After a comma it is that of
     * the treatment, as in {@code avoid alcohol, x 10 days}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when the note opens with such advice
     */
    boolean isLengthOfAdvice(int opened, int i) {
        int at = tokens.skip(opened, "please", "also", "and", "do", "not", "don't", "no", "to");
        int kept = tokens.skip(at + 1, "the", "your", "affected", "all");
        boolean lasting = tokens.is(at, LASTING) && !tokens.is(at + 1, "upright", "seated", "sitting")
                || tokens.is(at - 1, "no") && tokens.is(at, ABSTAINED_FROM) && tokens.clauseStart(opened) == opened
                || tokens.is(at, "keep") && (tokens.is(kept, KEPT) || ComplaintWords.contains(tokens.at(kept).word()));
        for (int k = opened; k < i && lasting; k++) {
            // "keep ear upward 5 minutes x 7 days"
            lasting = !tokens.in(k, SigVocabulary.HOUR_WORDS) && !tokens.is(k, "min", "mins", "minute", "minutes");
        }
        return lasting && !tokens.is(i - 1, ",", ")", ";") && !isMeasurementNamed(opened, i);
    }

    /**
     * Whether a note is about something that is measured or done later, so that a number of days after it says when:
     * {@code recheck BP, 2 weeks}.
     *
     * @param opened int position where the note opened
     * @param i      int position of the length
     * @return boolean {@code true} when such a word stands between
     */
    boolean isAboutLater(int opened, int i) {
        for (int at = opened; at < i; at++) {
            if (LATER.contains(tokens.at(at).word()) || tokens.at(at).kind() == SigToken.Kind.MEASUREMENT) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a note says how each dose is handled: {@code rinse mouth after use}, {@code do not crush or chew}.
     *
     * @param opened int position where the note opened
     * @return boolean {@code true} when it opens with such a verb
     */
    boolean isAboutHandling(int opened) {
        int at = tokens.skip(opened, "do", "not", "don't", "dont", "never", "please", "may", "can", "be", "should",
                "must");
        int old = tokens.skip(at + 1, "the", "your", "any");
        // "remove old patch first", "remove at bedtime", but not "remove for 3 days"
        boolean patch = tokens.is(at, "remove", "removing")
                && (SigVocabulary.DAY_PARTS.containsKey(tokens.at(old).word())
                || tokens.is(old, "old", "previous", "prior", "existing", "used", "last", "patch", "at", "in", "every",
                "each", "before", "after"));
        return patch || tokens.is(at, HANDLED);
    }

    /**
     * Whether a position lies in a bracket that opens with advice or a measurement.
     *
     * @param i int position
     * @return boolean {@code true} for {@code (check BP ...}
     */
    boolean isInAdviceBracket(int i) {
        int start = tokens.clauseStart(i);
        return tokens.is(start - 1, "(")
                && (tokens.in(start, SigVocabulary.ADVICE) || tokens.at(start).kind() == SigToken.Kind.MEASUREMENT);
    }

}
