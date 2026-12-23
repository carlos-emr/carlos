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
import java.util.Set;

/**
 * Reads what makes a dose depend on something: a condition, a change of the dose, and days that are left out.
 *
 * <p>Every method that reads a phrase answers the position after it, or -1 when there is none.
 *
 * @since 2026-12-22
 */
final class ConditionParser {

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
    static final Set<String> CHANGES_DOWN = Set.of("decrease", "reduce", "taper", "wean",
            "halve", "split", "cut");

    /** How many tokens after {@code if} a comparison is looked for. */
    private static final int CONDITION_REACH = 5;

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    private final DoseParser doses;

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
        for (int at = tokens.clauseStart(i); !tokens.isEnd(at) && !tokens.endsSentence(at)
                && !tokens.is(at, ")"); at++) {
            if (isComparison(at)
                    || tokens.is(at, "if", "when", "unless", "otherwise", "instead", "greater",
                            "higher", "lower", "exceeds")
                    || tokens.is(at, "above", "below", "over", "under") && tokens.isNumber(at + 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether everything in the clause before a position is a condition or a check, with no dose of its own:
     * {@code if BP is high then ...}, {@code (check BP, then ...}.
     *
     * @param i int position
     * @return boolean {@code true} when it is
     */
    boolean opensWithCondition(int i) {
        int start = tokens.clauseStart(i);
        for (int at = start; at < i; at++) {
            if (tokens.isNumber(at - 1) && amounts.isCountedUnit(at)) {
                return false;
            }
        }
        return isConditionalClause(i) || tokens.is(start - 1, "(");
    }

    /**
     * Whether a word such as {@code not} or {@code avoid} stands earlier in the clause. The one in {@code if not better
     * take 2 tabs} belongs to the condition.
     *
     * @param i int position
     * @return boolean {@code true} when the text at the position is forbidden, not prescribed
     */
    boolean isDenied(int i) {
        boolean condition = false;
        for (int at = tokens.clauseStart(i); at < i; at++) {
            condition |= tokens.is(at, "if", "when", "unless", "while");
            boolean ofVerb = tokens.in(at + 1, SigVocabulary.METHODS) || tokens.is(at + 1, "exceed", "repeat", "drive");
            if (tokens.is(at, "not", "don't", "dont", "never", "avoid", "no", "without", "cannot")
                    && (!condition || ofVerb)) {
                return true;
            }
        }
        return false;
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
        int at = tokens.skip(i + 1, "dose", "the", "your", "dosage", "gradually", "slowly", "back", "down", "as",
                "tolerated");
        boolean ofTheDose = tokens.is(at, "to", "by", "every", "weekly", "daily", "until", "if", "when", "once",
                "after");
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
            planned |= tokens.is(k, "when", "once", "after", "unless", "as");
        }
        if (tokens.is(at, "to") && amount && !advised && !planned && (afterThen || started)) {
            return Change.STEP;
        }
        // "if drowsy" is an exception. "When better" is part of the plan, and nobody knows when that is.
        return advised && tokens.in(i, CHANGES_DOWN) ? Change.REMARK : Change.OPEN;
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
     * Reads an even reduction to nothing: {@code decrease by 5 mg every 3 days until off}.
     *
     * @param i int position
     * @return PhraseMatch the reduction, or {@code null}
     */
    PhraseMatch<SigPhrase.StepDown> stepDown(int i) {
        if (!tokens.is(i, "decrease", "reduce", "taper", "wean", "lower", "decreasing", "tapering", "reducing")) {
            return null;
        }
        int at = tokens.skip(i + 1, "the", "dose", "dosage", "down", "gradually", "slowly");
        PhraseMatch<Dose> by = tokens.is(at, "by") ? doses.dose(at + 1) : null;
        PhraseMatch<Schedule> every = by == null ? null : schedules.schedule(by.next());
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
        return ofDoses && (onDays || tokens.isEnd(next) || tokens.endsSentence(next) || tokens.is(next, ",", ")"));
    }

    /**
     * Reads days on which the dose is left out: {@code skip on Sundays}, {@code hold on weekends}.
     *
     * @param i int position
     * @return PhraseMatch the days that remain, or {@code null}
     */
    PhraseMatch<Schedule> skippedDays(int i) {
        if (!tokens.is(i, "hold", "skip", "omit", "withhold", "no", "not", "none")) {
            return null;
        }
        int at = tokens.skip(i + 1, "it", "dose", "doses", "the", "this");
        PhraseMatch<Schedule> days = tokens.is(at, "on", "every", "each") || at > i ? schedules.single(at) : null;
        if (days == null || days.phrase().weekdays().isEmpty() || days.phrase().weekdays().size() == 7) {
            return null;
        }
        return new PhraseMatch<>(Schedule.on(EnumSet.complementOf(EnumSet.copyOf(days.phrase().weekdays()))),
                days.next());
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
        return new PhraseMatch<>(Schedule.on(EnumSet.complementOf(EnumSet.copyOf(days.phrase().weekdays()))), i + 1);
    }
}
