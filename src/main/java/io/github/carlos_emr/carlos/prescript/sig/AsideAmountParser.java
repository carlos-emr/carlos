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
 * Recognises amounts, measures, totals, patch wear windows, cycle names, and dates that appear in
 * written directions alongside doses without stating the dose itself.
 *
 * <p>Every method answers the position after the phrase, or {@code -1} when there is none.
 *
 * @since 2026-12-25
 */
final class AsideAmountParser {

    private static final int NONE = -1;
    private static final int HOURS_A_DAY = 24;

    /** Verbs that name the first dose: {@code start with 2 tabs}. */
    private static final Set<String> START_WORDS = Set.of("start", "starting", "starts", "started", "begin",
            "beginning", "commence", "commencing", "initiate", "initiating");

    /** Words that can open {@link #leadToFirstDose(int)}. */
    static final Set<String> FIRST_DOSE_LEADERS = Set.of("start", "starting", "starts", "started", "begin",
            "beginning", "commence", "commencing", "initiate", "initiating", "initially");

    private final SigTokens tokens;
    private final AmountParser amounts;
    private final ScheduleParser schedules;
    private final DoseParser doses;

    /**
     * Reads non-dose amounts and dates of one direction.
     *
     * @param tokens    SigTokens the direction
     * @param amounts   AmountParser reader of its amounts
     * @param schedules ScheduleParser reader of its schedules
     * @param doses     DoseParser reader of its doses
     */
    AsideAmountParser(SigTokens tokens, AmountParser amounts, ScheduleParser schedules, DoseParser doses) {
        this.tokens = tokens;
        this.amounts = amounts;
        this.schedules = schedules;
        this.doses = doses;
    }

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
        if (tokens.is(i, "with") && tokens.in(i - 1, START_WORDS)) {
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
        boolean start = tokens.in(i, START_WORDS) && tokens.is(i + 1, "with", "at");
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
}
