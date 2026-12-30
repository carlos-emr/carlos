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

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads what makes a dose depend on something: a condition, a change of the dose, and days that are left out.
 *
 * <p>Every method that reads a phrase answers the position after it, or -1 when there is none.
 *
 * @since 2026-12-22
 */
final class ConditionParser {

    /** Who writes it. */
    private static final String[] PRESCRIBERS = {"i", "we", "clinic", "office", "doctor", "dr", "md", "np", "gp",
            "physician", "prescriber", "specialist", "nurse", "pharmacist"};

    /** What a verb such as {@code increase} does where it stands. */
    enum Change {
        /** It is about something else: {@code reduce sun exposure}. */
        REMARK,
        /** It opens the next step: {@code then increase to 2 tabs daily}. */
        STEP,
        /** It changes the dose by an amount that is not known now: {@code increase as tolerated}. */
        OPEN
    }

    private static final int NONE = -1;
    private static final Set<String> CHANGES_DOWN = Set.of("decrease", "reduce", "taper", "wean",
            "halve", "split", "cut");

    /** Verbs starting a {@link #stepDown(int)} clause when followed by {@code down}/{@code back}. */
    private static final Set<String> STEP_DOWN_GOES = Set.of("go", "come", "step", "cut");

    /** Direct verbs starting a {@link #stepDown(int)} clause. */
    private static final Set<String> STEP_DOWN_VERBS = Set.of("decrease", "reduce", "taper", "wean", "lower",
            "decreasing", "tapering", "reducing");

    /** All words that can open {@link #stepDown(int)}. */
    static final Set<String> STEP_DOWN_LEADERS = Set.of("go", "come", "step", "cut", "decrease", "reduce", "taper",
            "wean", "lower", "decreasing", "tapering", "reducing");

    /** Direct words that open {@link #isLoweredTo(int)} without {@code down}/{@code back}. */
    private static final Set<String> LOWERED_DIRECT = Set.of("drop", "lower", "down");

    /** Movement words that open {@link #isLoweredTo(int)} before {@code down}/{@code back}. */
    private static final Set<String> LOWERED_MOVE = Set.of("go", "step", "come");

    /** All words that can open {@link #isLoweredTo(int)}. */
    static final Set<String> LOWERED_TO_LEADERS = Set.of("drop", "lower", "down", "go", "step", "come");

    /** Verbs that hold, skip, omit, or withhold a dose. */
    static final Set<String> HOLD_VERBS = Set.of("hold", "skip", "omit", "withhold");

    /** How many tokens after {@code if} a comparison is looked for. */
    private static final int CONDITION_REACH = 5;

    /** How many tokens after {@code increase} another frequency is looked for. */
    private static final int CHANGE_REACH = 20;

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    private final DoseParser doses;
    private final Map<Integer, Clause> clauses = new HashMap<>();

    /**
     * What the rules ask about a clause for each of its words. It is read once.
     *
     * @param condition   int position of the first condition, or behind the direction
     * @param denied      int position of the first word such as {@code not}, or behind the direction
     * @param counted     int position of the first unit that follows a number, or behind the direction
     */
    private record Clause(int condition, int denied, int counted) {
    }

    /**
     * Reads the conditions of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     * @param doses     DoseParser reader of its doses
     */
    ConditionParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules, DoseParser doses) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        this.doses = doses;
    }

    /**
     * Reads a condition on the dose just written: {@code if SBP > 140}.
     *
     * @param i int position
     * @return int the position after it, or -1
     */
    int condition(int i) {
        if (!tokens.is(i, "if", "when")) {
            return NONE;
        }
        int level = afterLevel(tokens.skip(i + 1, "your", "the"));
        if (level > 0) {
            return level;
        }
        for (int at = i + 1; at <= i + CONDITION_REACH; at++) {
            if (tokens.is(at, "than") && tokens.is(at - 1, "more") && tokens.is(at - 2, "no", "not")) {
                return NONE;                                                       // "if needed, no more than 4 per day"
            }
            if (isComparison(at) || tokens.is(at, "over", "above", "below", "under", "than")) {
                int value = at + 1;
                while (isComparison(value)) {
                    value++;
                }
                AmountParser.Range limit = amounts.range(value);
                return limit != null ? limit.next() : tokens.at(value).kind() == SigToken.Kind.RATIO ? value + 1 : NONE;
            }
        }
        return NONE;
    }

    /** {@code BP high}, {@code BP 120-140}, {@code INR between 2 and 3}: the position after it, or -1. */
    private int afterLevel(int i) {
        if (tokens.at(i).kind() != SigToken.Kind.MEASUREMENT) {
            return NONE;
        }
        int at = tokens.skip(i + 1, "is", "=", "too", "very", "between");
        if (tokens.is(at, "high", "low", "elevated", "raised", "normal")) {
            return at + 1;
        }
        AmountParser.Range target = amounts.range(at);
        if (target == null) {
            return tokens.at(at).kind() == SigToken.Kind.RATIO ? at + 1 : NONE;
        }
        boolean between = tokens.is(at - 1, "between") && tokens.is(target.next(), "and", "&")
                && tokens.isNumber(target.next() + 1);
        return between ? target.next() + 2 : target.next();
    }

    private boolean isComparison(int i) {
        return tokens.at(i).kind() == SigToken.Kind.COMPARISON;
    }

    /**
     * Whether the clause around a position depends on a condition.
     *
     * @param i int position
     * @return boolean {@code true} for {@code if}, {@code when}, a comparison and the like
     */
    boolean isConditionalClause(int i) {
        return clauseAround(i).condition() < tokens.size();
    }

    private Clause clauseAround(int i) {
        return clauses.computeIfAbsent(tokens.clauseStart(i),
                start -> new Clause(firstCondition(start), firstDenial(start), firstCount(start)));
    }

    private int firstCondition(int start) {
        for (int at = start; !tokens.isEnd(at) && !tokens.endsSentence(at) && !tokens.is(at, ")"); at++) {
            if (isComparison(at)
                    || tokens.is(at, "if", "when", "unless", "otherwise", "instead", "greater",
                            "higher", "lower", "exceeds")
                    || tokens.is(at, "above", "below", "over", "under") && tokens.isNumber(at + 1)) {
                return at;
            }
        }
        return tokens.size();
    }

    /**
     * Whether everything in the clause before a position is a condition or a check, with no dose of its own:
     * {@code if BP is high then ...}, {@code (check BP, then ...}.
     *
     * @param i int position
     * @return boolean {@code true} when it is
     */
    boolean opensWithCondition(int i) {
        return clauseAround(i).counted() >= i
                && (isConditionalClause(i) || tokens.is(tokens.clauseStart(i) - 1, "("));
    }

    private int firstCount(int start) {
        int at = start;
        while (isInClause(at, start) && !(tokens.isNumber(at - 1) && amounts.isCountedUnit(at))) {
            at++;
        }
        return isInClause(at, start) ? at : tokens.size();
    }

    private boolean isInClause(int at, int start) {
        return !tokens.isEnd(at) && tokens.clauseStart(at) == start;
    }

    /**
     * Whether a word such as {@code not} or {@code avoid} stands earlier in the clause. The one in {@code if not better
     * take 2 tabs} belongs to the condition.
     *
     * @param i int position
     * @return boolean {@code true} when the text at the position is forbidden, not prescribed
     */
    boolean isDenied(int i) {
        return clauseAround(i).denied() < i;
    }

    private int firstDenial(int start) {
        boolean condition = false;
        for (int at = start; isInClause(at, start); at++) {
            condition |= tokens.is(at, "if", "when", "unless", "while");
            boolean ofVerb = tokens.in(at + 1, SigVocabulary.METHODS) || tokens.is(at + 1, "exceed", "repeat", "drive");
            if (tokens.is(at, "not", "don't", "dont", "never", "avoid", "no", "without", "cannot")
                    && (!condition || ofVerb)) {
                return at;
            }
        }
        return tokens.size();
    }

    /**
     * Decides what a verb that changes a dose does.
     *
     * @param i         int position of the verb
     * @param afterThen boolean whether {@code then} stands before it
     * @param started   boolean whether a dose was read before it
     * @return Change what it does
     */
    Change change(int i, boolean afterThen, boolean started) {
        if (!afterThen && isLeftToThePrescriber(i)) {
            return Change.REMARK;
        }
        int at = tokens.skip(i + 1, "dose", "the", "your", "dosage", "gradually", "slowly", "back", "down", "as",
                "tolerated");
        boolean ofTheDose = tokens.is(at, "to", "by", "every", "weekly", "daily", "until", "if", "when", "once",
                "after") || started && isOpenChange(i);
        for (int k = i + 1; k < at; k++) {
            ofTheDose |= tokens.is(k, "dose", "dosage", "as");
        }
        if (afterThen && (tokens.isEnd(at) || tokens.is(at, ".", "off", "directed", "per", "over", ","))
                || started && isOpenAdjustment(i)) {
            return Change.OPEN;
        }
        boolean toAnAmount = tokens.is(at, "to", "by");
        boolean amount = doses.opensDose(at + 1);
        boolean nothingKnown = toAnAmount && !amount && !tokens.is(i + 1, "dose") && schedules.schedule(at + 1) == null
                && !tokens.isNumber(at + 1);
        if (!ofTheDose && doses.dose(at) == null || nothingKnown) {
            // "reduce sun exposure", but "titrate to effect": only a dose is titrated. "Titrate at next visit" is
            // later.
            return tokens.is(i, "titrate", "uptitrate") && !tokens.is(at, "at") ? Change.OPEN : Change.REMARK;
        }
        boolean advised = !afterThen && tokens.is(i - 1, "may", "can");            // "may reduce to 1 tab"
        boolean planned = false;
        for (int k = i + 1; !tokens.isEnd(k) && !tokens.endsSentence(k) && !tokens.is(k, "then"); k++) {
            advised |= tokens.is(k, "if");
            planned |= opensPlan(k);
        }
        boolean first = !started && (tokens.is(i, "increase", "decrease", "reduce", "change") || isLoweredTo(i));
        if (tokens.is(at, "to") && amount && !advised && !planned && (afterThen || started || first)) {
            return Change.STEP;                                                    // "increase to 2 tabs daily x 30 d"
        }
        // "if drowsy" is an exception. "When better" is part of the plan, and nobody knows when that is.
        return advised && isDownwards(i) ? Change.REMARK : Change.OPEN;
    }

    /** {@code when better}, {@code once stable}, {@code after 2 weeks}, not {@code once daily}, {@code after meals}. */
    private boolean opensPlan(int i) {
        PhraseMatch<Schedule> often = tokens.is(i, "once") ? schedules.schedule(i) : null;
        boolean meal = tokens.is(i, "after") && isMealAt(tokens.skip(i + 1, "each", "every", "the"));
        boolean usual = tokens.is(i, "as") && tokens.is(i + 1, "directed", "instructed", "prescribed", "needed");
        return tokens.is(i, "when", "once", "after", "unless", "as") && !meal && !usual
                && (often == null || often.phrase().isOnce());
    }

    private boolean isMealAt(int i) {
        return tokens.is(i, "meal", "meals", "food", "eating")
                || SigVocabulary.DAY_PARTS.containsKey(tokens.at(i).word());
    }

    /**
     * Whether a verb makes the dose smaller.
     *
     * @param i int position of the verb
     * @return boolean {@code true} for {@code reduce}, {@code halve} and {@code drop to 1 tab}
     */
    boolean isDownwards(int i) {
        return tokens.in(i, CHANGES_DOWN) || isLoweredTo(i);
    }

    /**
     * Whether plain words say what the dose goes down to: {@code down to 1 tab}, {@code drop to 1 tab},
     * {@code go down to 1 tab}, {@code step back to 1 tab}.
     *
     * @param i int position of the first word
     * @return boolean {@code true} when a dose follows
     */
    boolean isLoweredTo(int i) {
        int to = tokens.skip(i + 1, "down", "back");
        boolean lowered = tokens.in(i, LOWERED_DIRECT) || to > i + 1 && tokens.in(i, LOWERED_MOVE);
        // "1 drop to 1 eye"
        return lowered && tokens.is(to, "to")
                && (tokens.is(i, "drop") ? doses.dose(to + 1) != null : doses.opensDose(to + 1));
    }

    /**
     * Whether a verb changes the dose without saying to what: {@code may increase as tolerated}, {@code increase
     * slowly}, {@code may adjust the dose}. {@code Increase fluids} and {@code drowsiness may increase} are about
     * something else.
     *
     * @param i int position of the verb
     * @return boolean {@code true} when it is the dose that changes
     */
    boolean isOpenChange(int i) {
        boolean allowed = tokens.is(i, "increased", "doubled", "adjusted", "titrated") && tokens.is(i - 1, "be")
                && tokens.is(i - 2, "may", "can") && tokens.is(i - 3, "dose", "dosage");
        if (allowed || isOpenAdjustment(i)) {
            return true;
        }
        int subject = tokens.is(i - 1, "may", "can", "should", "will") ? i - 2 : i - 1;
        boolean ofSomethingElse = tokens.isWord(subject) && !tokens.is(subject, "and", "then", "or", "but", "also",
                "you", "dose", "dosage", "please", "patient", "pt", "day", "days", "week", "weeks", "month", "months",
                "gradually", "slowly");
        int at = tokens.skip(i + 1, "slowly", "gradually", "up", "further", "as", "tolerated", "accordingly");
        boolean open = tokens.isEnd(at) || tokens.endsSentence(at) || tokens.is(at, ",", ")", "if", "when", "weekly",
                "daily", "every", "after", "once", "until", "per", "based", "depending", "according")
                || at > i + 1 && tokens.is(at - 1, "as", "tolerated")
                || tokens.is(at, "in", "over", "q") && tokens.isNumber(at + 1);
        return tokens.is(i, "increase", "decrease", "reduce", "double") && !ofSomethingElse && open;
    }

    /**
     * Whether somebody else changes the dose, or the next visit does: {@code follow up in 2 weeks to titrate},
     * {@code INR clinic will adjust dose}, {@code increase dose at next visit}. That takes a new prescription, and
     * until then the course is as written.
     *
     * @param i int position of the verb
     * @return boolean {@code true} when the patient does not change the dose
     */
    boolean isLeftToThePrescriber(int i) {
        int start = tokens.clauseStart(i);
        boolean purpose = tokens.is(i - 1, "to") && (tokens.in(start, SigVocabulary.VISITS)
                || tokens.is(start, "see") && tokens.is(start + 1, "me", "us", "doctor", "dr", "md"));
        boolean byThem = tokens.is(i - 1, "to", "will", "may", "can", "should") && tokens.is(i - 2, PRESCRIBERS)
                || tokens.is(i + 1, "by", "per") && tokens.is(tokens.skip(i + 2, "the", "your", "inr"), PRESCRIBERS);
        int at = tokens.skip(i + 1, "the", "your", "dose", "dosage");
        int visit = tokens.is(at, "at", "on") ? tokens.skip(at + 1, "the", "your", "next") : at;
        return purpose || byThem || visit > at && tokens.in(visit, SigVocabulary.VISITS);
    }

    /** {@code adjust as needed}, {@code adjust up or down}, {@code change dose as needed}, but {@code change patch}. */
    private boolean isOpenAdjustment(int i) {
        int at = tokens.skip(i + 1, "the", "your", "this");
        boolean ofTheDose = tokens.is(at, "dose", "doses", "dosage", "amount");
        boolean toDose = tokens.is(at, "to", "by") && doses.opensDose(at + 1);     // "titrate to 2 tabs daily"
        boolean open = !toDose && (tokens.isEnd(at) || tokens.endsSentence(at)
                || tokens.is(at, "up", "down", "as", "prn", "if", "when", "according", "accordingly", "based",
                        "depending", "per", "until", "for", "to", "by", "with", ",", ")"));
        return tokens.is(i, "adjust", "vary", "modify", "titrate") && (ofTheDose || open)
                || tokens.is(i, "change") && ofTheDose;
    }

    /**
     * Whether the words of a change name another frequency: {@code increase to BID}, {@code an extra tablet at bedtime}.
     * {@code Increase by 1 tab weekly} says how often the dose goes up, not how often it is taken, and
     * {@code max 8 puffs/day} is a limit.
     *
     * @param i     int position of the change
     * @param known Schedule the frequency before it, or {@code null} when there is none
     * @return boolean {@code true} for such a frequency before the end of the sentence
     */
    boolean namesFrequency(int i, Schedule known) {
        for (int at = i; at < i + CHANGE_REACH && !tokens.isEnd(at) && !tokens.endsSentence(at)
                && !tokens.is(at, ".", ")", "max", "maximum", "no", "not"); at++) {
            PhraseMatch<Schedule> often = schedules.schedule(at);
            if (often != null && (often.phrase().days() == 1 || tokens.is(at - 1, "to"))
                    && (known == null || !isSameFrequency(often.phrase(), known))) {
                return true;
            }
        }
        return false;
    }

    /** {@code daily} and {@code at bedtime} are both once a day, but an extra tablet at bedtime has a time of its own. */
    private static boolean isSameFrequency(Schedule other, Schedule known) {
        return other.sameRate(known) && (!other.isMoments() || other.moments().equals(known.moments()));
    }

    /**
     * Reads an even reduction to nothing: {@code decrease by 5 mg every 3 days until off}, {@code come down by 5 mg a
     * day every week until off}.
     *
     * @param i int position
     * @return PhraseMatch the reduction, or {@code null}
     */
    PhraseMatch<SigPhrase.StepDown> stepDown(int i) {
        boolean goes = tokens.in(i, STEP_DOWN_GOES) && tokens.is(i + 1, "down", "back");
        if (!goes && !tokens.in(i, STEP_DOWN_VERBS)) {
            return null;
        }
        int at = tokens.skip(i + 1, "the", "dose", "dosage", "down", "back", "gradually", "slowly");
        PhraseMatch<Dose> by = tokens.is(at, "by") ? doses.dose(at + 1) : null;
        PhraseMatch<Schedule> amount = by == null ? null : schedules.single(by.next());
        PhraseMatch<Schedule> later = amount != null && amount.phrase().isOnceADay()
                ? schedules.single(amount.next()) : null;
        PhraseMatch<Schedule> every = later == null ? amount : later;              // "by 5 mg a day every 3 days"
        if (every == null || by.phrase().strength() != null || !by.phrase().isFixed() || every.phrase().times() != 1
                || every.phrase().isOnce() || every.phrase().isMoments()
                || !tokens.is(every.next(), "until", "till", "to")) {
            return null;
        }
        int end = tokens.skip(every.next() + 1, "you", "are", "is", "dose", "completely", "tapered", "it", "at");
        boolean off = tokens.is(end, "off", "finished", "done", "gone", "stopped", "complete",
                "completed", "discontinued")
                || tokens.isNumber(end) && tokens.at(end).value().isZero();
        return off ? new PhraseMatch<>(
                new SigPhrase.StepDown(by.phrase().max(), by.phrase().unit(), every.phrase().days()), end + 1)
                : null;
    }

    /**
     * Whether some of the doses of a day are left out: {@code skip the evening dose}, {@code hold at night},
     * {@code omit the noon dose on weekends}, {@code hold between 10 pm and 6 am}. {@code Hold the morning dose before
     * bloodwork} is about one day.
     *
     * @param i int position of the verb that holds the dose
     * @return boolean {@code true} when it happens again and again
     */
    boolean leavesOutPartOfTheDay(int i) {
        int at = tokens.skip(i + 1, "the", "your", "this", "dose", "doses", "at", "in");
        if (tokens.is(at, "between", "from")) {
            return schedules.dayTimes.window(at, true) > 0;
        }
        if (!SigVocabulary.DAY_PARTS.containsKey(tokens.at(at).word())) {
            return false;
        }
        int next = tokens.skip(at + 1, "dose", "doses");
        boolean ofDoses = next > at + 1 || tokens.is(at - 1, "dose", "doses") || tokens.is(at - 2, "dose", "doses")
                || tokens.is(i + 1, "at", "in");
        PhraseMatch<Schedule> days = schedules.single(next);
        boolean onDays = days != null && !days.phrase().weekdays().isEmpty();
        return ofDoses && (onDays || tokens.isEnd(next) || tokens.endsSentence(next)
                || tokens.is(next, ",", "(", ")", "with", "without", "if", "when", "unless", "for"));
    }

    /** End of an omission such as “skip every second dose” or “hold the last week”, or -1. */
    int omissionEnd(int i) {
        int at = tokens.skip(i + 1, "for", "the", "your", "this");
        int end = NONE;
        if (tokens.is(at, "every", "each") && (tokens.is(at + 1, "other") || schedules.ordinal(at + 1) > 0)
                && isDoseOrCountedUnit(at + 2)) {
            end = at + 3;
        } else if (tokens.is(at, "alternate") && isDoseOrCountedUnit(at + 1)) {
            end = at + 2;
        } else if (schedules.ordinal(at) > 0 || tokens.is(at, "last", "final")) {
            AmountParser.Range count = amounts.range(at + 1);
            int unit = count == null ? at + 1 : count.next();
            if (SigVocabulary.DAYS_IN.containsKey(tokens.at(unit).word())) {
                end = unit + 1;
            }
        }
        return end > 0 && isRequiredCourseChange(i, end) ? end : NONE;
    }

    /** “Stop tomorrow” cannot be compared with a duration without knowing the start and final dose. */
    int relativeStopEnd(int i) {
        int at = tokens.skip(i + 1, "taking", "it", "this", "the", "medication", "drug");
        if (tokens.is(at, "right", "after")) {
            at++;
        }
        return tokens.is(at, "now", "today", "tonight", "tomorrow", "immediately", "stat")
                && isRequiredCourseChange(i, at + 1) ? at + 1 : NONE;
    }

    private boolean isDoseOrCountedUnit(int at) {
        return tokens.is(at, "dose", "doses") || amounts.isCountedUnit(at);
    }

    /** A course trigger needs both instructions, when to start and to continue even without symptoms. */
    boolean initiatesCourse(int at) {
        int end = tokens.sentenceEnd(at);
        return tokens.is(at, "begin") && tokens.is(at + 1, "the") && tokens.is(at + 2, "treatment")
                && tokens.is(at + 3, "then") && tokens.is(at + 4, "take")
                && tokens.is(end - 3, "same") && tokens.is(end - 2, "no") && tokens.is(end - 1, "symptoms");
    }

    /** A conditional omission of one specified daily dose can only reduce the full course. */
    int conditionalDayOmission(int i, Course course, Schedule schedule) {
        int at = tokens.skip(i + 1, "the");
        if (course == null || schedule == null || schedule.days() != 1 || schedule.times() != 1
                || !(schedule.isDailyRate() || schedule.isMoments())
                || !tokens.is(at, "day") || !tokens.isNumber(at + 1) || !tokens.is(at + 2, "dose")
                || !tokens.is(at + 3, "if") || !tokens.is(at + 4, "dizzy", "drowsy", "nauseated")
                || tokens.sentenceEnd(i) != at + 5 || tokens.clauseStart(i) != i) {
            return NONE;
        }
        int day = tokens.at(at + 1).wholeValue();
        return day > 0 && day <= course.days().wholeValue() ? at + 5 : NONE;
    }

    /** In “skip every other dose and call if dizzy” only the call depends on dizziness. */
    private boolean isRequiredCourseChange(int i, int end) {
        int start = tokens.clauseStart(i);
        for (int at = i - 1; at >= start; at--) {
            if (tokens.is(at, ")", ",")) {
                // A leading condition can govern the next imperative across a comma.
                // Conditions following a dose belong to that dose.
                if (tokens.is(at, ",") && firstCondition(start) < at && firstCount(start) >= at) {
                    return false;
                }
                start = at + 1;
                break;
            }
        }
        int qualifier = i - 1;
        while (qualifier >= start && tokens.is(qualifier, "please", "also", "temporarily")) {
            qualifier--;
        }
        if (tokens.is(qualifier, "may", "can", "could", "not", "never", "don't", "dont", "avoid", "without")
                || firstCondition(start) < i) {
            return false;
        }
        int condition = firstCondition(end);
        for (int at = end; !tokens.isEnd(at) && !tokens.endsSentence(at) && !tokens.is(at, ")"); at++) {
            if (at == condition || doses.asNeeded(at) >= 0) {
                return false;
            }
            // “Please call if dizzy” and any PRN on a following instruction have their own scope.
            if (tokens.in(at, SigVocabulary.ADVICE) || tokens.in(at, SigVocabulary.METHODS)) {
                break;
            }
        }
        return true;
    }

    /**
     * Whether an unconditional hold, skip or omit leaves out a specific upcoming dose or day:
     * {@code Skip tomorrow}, {@code Hold the next dose}, {@code Omit the first 2 doses}, {@code Skip 2 doses}.
     * Denied, conditional, permitted, one-day procedure/lab holds, and a singular {@code Hold the next dose}
     * immediately following missed-dose advice are excluded.
     *
     * @param i int position of the verb that holds or skips the dose
     * @return boolean {@code true} when an unconditional specific dose or day is omitted
     */
    boolean leavesOutSpecificDose(int i) {
        if (isDenied(i) || isConditionalClause(i) || isPermittedInClause(i) || isOneDayEventHold(i)) {
            return false;
        }
        int at = tokens.skip(i + 1, "the", "your", "this");
        if (tokens.is(at, "tomorrow", "today", "tonight")) {
            return true;
        }
        if (tokens.is(at, "first", "1st", "next")) {
            int after = at + 1;
            AmountParser.Range count = tokens.isNumber(after) ? amounts.range(after) : null;
            int unit = count == null ? after : count.next();
            if (!tokens.is(unit, "dose", "doses")) {
                return false;
            }
            boolean bareSingularNext = count == null && tokens.is(at, "next") && tokens.is(unit, "dose");
            return !(bareSingularNext && isAfterMissedDoseSentence(i));
        }
        AmountParser.Range count = tokens.isNumber(at) ? amounts.range(at) : null;
        return count != null && tokens.is(count.next(), "dose", "doses");
    }

    private boolean isPermittedInClause(int i) {
        for (int at = tokens.clauseStart(i); !tokens.isEnd(at) && !tokens.endsSentence(at) && !tokens.is(at, ")"); at++) {
            if (tokens.is(at, "may", "can", "could", "prn")) {
                return true;
            }
        }
        return false;
    }

    private boolean isOneDayEventHold(int i) {
        return HoldClauseDetector.isOneDayEventHold(tokens, i);
    }

    private boolean isAfterMissedDoseSentence(int i) {
        int end = i - 1;
        while (end >= 0 && tokens.is(end, ".", ";", "\n", "!", "?")) {
            end--;
        }
        if (end < 0 || end == i - 1) {
            return false;
        }
        for (int at = end; at >= 0 && !tokens.endsSentence(at); at--) {
            if (tokens.is(at, "miss", "missed", "forget", "forgot")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Reads days on which the dose is left out: {@code skip on Sundays}, {@code hold on weekends}.
     *
     * @param i int position
     * @return PhraseMatch the days that remain, or {@code null}
     */
    PhraseMatch<Schedule> skippedDays(int i) {
        PhraseMatch<Schedule> free = SigVocabulary.WEEKDAYS.containsKey(tokens.at(i).word()) || tokens.is(i, "weekends", "weekend")
                ? schedules.single(i) : null;
        if (free != null && tokens.is(free.next(), "off") && free.phrase().weekdays().size() < 7) {
            return new PhraseMatch<>(Schedule.on(EnumSet.complementOf(EnumSet.copyOf(free.phrase().weekdays()))),
                    free.next() + 1);                                              // "weekends off"
        }
        if (!tokens.is(i, "hold", "skip", "omit", "withhold", "no", "not", "none", "off")) {
            return null;
        }
        int at = tokens.skip(i + 1, "it", "dose", "doses", "the", "this");
        PhraseMatch<Schedule> days = tokens.is(at, "on", "every", "each")
                || !tokens.is(i, "off") && at > i ? schedules.single(at) : null;
        if (days == null || days.phrase().weekdays().isEmpty() || days.phrase().weekdays().size() == 7) {
            return null;
        }
        return new PhraseMatch<>(otherWeekdays(days.phrase()), days.next());
    }

    /**
     * Reads {@code except on methotrexate day}. That drug is taken once a week, so six days are left.
     *
     * @param i int position
     * @return PhraseMatch the days that are left, or {@code null}
     */
    PhraseMatch<Schedule> dayOfWeeklyDrug(int i) {
        int at = tokens.is(i, "except", "but", "not", "skip", "omit", "hold", "withhold")
                ? tokens.skip(i + 1, "not", "for", "on", "the", "your", "day", "days", "of", "when", "you", "take",
                        "taking") : i;
        if (at == i || !tokens.is(at, "methotrexate", "mtx")) {
            return null;
        }
        int next = tokens.is(at + 1, "day", "days") ? at + 2 : at + 1;
        boolean day = next > at + 1;
        for (int word = i + 1; word < at; word++) {
            day |= tokens.is(word, "day", "days");
        }
        return day ? new PhraseMatch<>(Schedule.daysAWeek(6), next) : null;
    }

    /**
     * Reads {@code except 2 tabs on Sundays}: the dose before it is taken on the days that are left.
     *
     * @param i int position
     * @return PhraseMatch the days that are left and the position of the other dose, or {@code null}
     */
    PhraseMatch<Schedule> daysWithAnotherDose(int i) {
        PhraseMatch<Dose> dose = tokens.is(i, "except", "but") ? doses.dose(i + 1) : null;
        PhraseMatch<Schedule> days = dose == null ? null : schedules.single(dose.next());
        if (days == null || days.phrase().weekdays().isEmpty() || days.phrase().weekdays().size() == 7) {
            return null;
        }
        return new PhraseMatch<>(otherWeekdays(days.phrase()), i + 1);
    }

    /** Skipping every other Monday still leaves some Mondays. A weekly complement cannot express that. */
    private static Schedule otherWeekdays(Schedule excluded) {
        return excluded.days() == ScheduleCodes.WEEK
                ? Schedule.on(EnumSet.complementOf(EnumSet.copyOf(excluded.weekdays())))
                : Schedule.otherDays(0).doubted(SigDoubt.OTHER_DAYS);
    }
}
