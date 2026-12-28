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

import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Spec;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;
import io.github.carlos_emr.carlos.prescript.sig.SigToken.Kind;

import java.util.Set;

/**
 * Rules for what stands between the parts of a direction: sentence ends, commas, brackets,
 * {@code and}, {@code or} and {@code then}.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or
 * {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class SeparatorRules {

    private static final int NOT_MINE = SigPhraseScan.NOT_MINE;

    /** A larger number before a bracket or a full stop is not the number of an item in a list. */
    private static final ExactAmount LONGEST_LIST = ExactAmount.of(9);

    private static final Set<String> THEN_WORDS = Set.of("then", "thereafter", "afterwards");
    private static final Set<String> LIST_IN_REMARK_WORDS = Set.of("and", "or");
    private static final Set<String> BESIDE_WORDS = Set.of("with", "also");
    private static final Set<String> AND_WORDS = Set.of("and", "plus");
    private static final Set<String> OR_WORDS = Set.of("or", "ou");

    static final Spec SENTENCE_END_SPEC = PhraseRuleTable.specOn("SeparatorRules.sentenceEnd",
            SeparatorRules::sentenceEnd, Kind.PUNCTUATION, Kind.LINE_BREAK);
    static final Spec LIST_NUMBER_SPEC = PhraseRuleTable.specOn("SeparatorRules.listNumber",
            SeparatorRules::listNumber, Kind.NUMBER);
    static final Spec LIST_IN_REMARK_SPEC = PhraseRuleTable.specWordsAnd("SeparatorRules.listInRemark",
            SeparatorRules::listInRemark, PhraseRuleTable.PUNCTUATION_ONLY, LIST_IN_REMARK_WORDS);
    static final Spec THEN_SPEC = PhraseRuleTable.specWords("SeparatorRules.then",
            SeparatorRules::then, THEN_WORDS);
    static final Spec COMMA_SPEC = PhraseRuleTable.specOn("SeparatorRules.comma",
            SeparatorRules::comma, Kind.PUNCTUATION);
    static final Spec BESIDE_SPEC = PhraseRuleTable.specWords("SeparatorRules.beside",
            SeparatorRules::beside, BESIDE_WORDS);
    static final Spec AND_SPEC = PhraseRuleTable.specWordsAnd("SeparatorRules.and",
            SeparatorRules::and, PhraseRuleTable.PUNCTUATION_ONLY, AND_WORDS);
    static final Spec COUNT_AFTER_STRENGTH_SPEC = PhraseRuleTable.specOn("SeparatorRules.countAfterStrength",
            SeparatorRules::countAfterStrength, Kind.PUNCTUATION);
    static final Spec DAILY_TOTAL_SPEC = PhraseRuleTable.specOn("SeparatorRules.dailyTotal",
            SeparatorRules::dailyTotal, Kind.PUNCTUATION, Kind.COMPARISON);
    static final Spec SUM_OF_DOSE_SPEC = PhraseRuleTable.specWordsAnd("SeparatorRules.sumOfDose",
            SeparatorRules::sumOfDose, PhraseRuleTable.PUNCT_AND_COMPARISON, "total");
    static final Spec OPENING_BRACKET_SPEC = PhraseRuleTable.specOn("SeparatorRules.openingBracket",
            SeparatorRules::openingBracket, Kind.PUNCTUATION);
    static final Spec CLOSING_BRACKET_SPEC = PhraseRuleTable.specOn("SeparatorRules.closingBracket",
            SeparatorRules::closingBracket, Kind.PUNCTUATION);
    static final Spec SLASH_BETWEEN_DOSES_SPEC = PhraseRuleTable.specOn("SeparatorRules.slashBetweenDoses",
            SeparatorRules::slashBetweenDoses, Kind.PUNCTUATION);
    static final Spec STRAY_SYMBOL_SPEC = PhraseRuleTable.specOn("SeparatorRules.straySymbol",
            SeparatorRules::straySymbol, Kind.PUNCTUATION, Kind.COMPARISON);
    static final Spec OR_SPEC = PhraseRuleTable.specWords("SeparatorRules.or",
            SeparatorRules::or, OR_WORDS);

    private SeparatorRules() {
    }

    /** A full stop, a semicolon or a line end. */
    static int sentenceEnd(SigPhraseScan scan, int i) {
        if (!scan.tokens.endsSentence(i)) {
            return NOT_MINE;
        }
        if (scan.mode() == Mode.NOTE && (scan.notes.isMeasurementHeading(i) || scan.notes.isCheckContinued(i))) {
            // "BP" and "twice weekly" on the next line
            return i + 1;
        }
        scan.join(Link.STOP);
        scan.open();
        return i + 1;
    }

    /** {@code then}, {@code thereafter}: the next step. */
    static int then(SigPhraseScan scan, int i) {
        if (!scan.tokens.in(i, THEN_WORDS)) {
            return NOT_MINE;
        }
        boolean monitoring = scan.mode() == Mode.NOTE && scan.notes.isAboutMeasurement(i)
                && !scan.doses.opensDose(i + 1) && !scan.tokens.in(i + 1, SigVocabulary.METHODS);
        if (monitoring) {
            return i + 1;                                                          // "INR in 2 days then twice weekly"
        }
        boolean handling = scan.hasStarted() && scan.tokens.in(i + 1, SigVocabulary.TECHNIQUES)
                && !scan.tokens.is(i + 1, "hold")
                && !scan.doses.opensDose(i + 2);
        if (handling) {
            // "gargle 10 mL, then spit, twice daily"
            scan.join(Link.COMMA);
            scan.beginPart(Mode.CONTINUING);
            return i + 1;
        }
        if (scan.isAwaitingSchedule() && scan.schedules.schedule(i + 1) != null) {
            scan.doubt(SigDoubt.UNKNOWN_WORD, i - 1);                              // "1 tab right away then BID"
        }
        scan.startNextStep(i);
        return scan.tokens.skip(i + 1, ",", ":");
    }

    /** {@code for pain and fever BID}, {@code on tongue or nipple}: a list inside a remark. */
    static int listInRemark(SigPhraseScan scan, int i) {
        boolean inRemark = scan.mode() == Mode.REMARK && scan.isAfterPreposition()
                && (scan.tokens.in(i, LIST_IN_REMARK_WORDS) || scan.tokens.is(i, "&", ",", "/"));
        int next = scan.tokens.is(i, ",") && scan.tokens.is(i + 1, "and", "&", "or") ? i + 2 : i + 1;
        String word = scan.tokens.at(next).word();
        boolean unknown = scan.tokens.at(next).isWord() && !SigVocabulary.hasMeaning(word) && !DoseUnit.isNearly(word)
                && scan.supplies.afterSupplyWord(next) < 0;
        boolean remark = unknown || SigVocabulary.REMARKS.contains(word) || SigVocabulary.LIMBS.contains(word);
        boolean amount = scan.tokens.is(next, "only") && scan.tokens.isNumber(next + 1) // "prn, only 5 tabs"
                || scan.tokens.is(next, "then", "thereafter", "afterwards",
                        "again", "repeat", "repeated", "skip", "hold", "omit", "withhold",
                        "may", "can", "extra", "another", "additional", "more");
        boolean unread = !inRemark || !remark || amount || scan.schedules.schedule(next) != null
                || scan.sites.route(next) != null
                || scan.sites.site(next) != null || scan.conditions.stepDown(next) != null;
        return unread ? NOT_MINE : next + 1;
    }

    /** A comma, a colon or a dash between two parts. */
    static int comma(SigPhraseScan scan, int i) {
        boolean dash = scan.tokens.is(i, "-") && !scan.tokens.at(i).attached();
        boolean colon = scan.tokens.is(i, ":");
        if (!dash && !colon && !scan.tokens.is(i, ",")) {
            return NOT_MINE;
        }
        if (!colon) {
            scan.join(Link.COMMA);
        }
        int next = i + 1;
        if (colon && scan.mode() == Mode.NOTE && scan.notes.isResultOrDose(scan.noteStart(), i)) {
            scan.doubt(SigDoubt.NUMBER_UNCLEAR, i);                                // "INR: 2.5 mg daily"
        }
        if (colon && scan.mode() == Mode.NOTE
                && (scan.notes.isCheckContinued(i) || scan.notes.isResult(scan.noteStart(), i))) {
            return next;                                                           // "BP: twice weekly", "INR: 2.5"
        }
        if (scan.mode() != Mode.NOTE || colon || leavesNote(scan, next)) {
            scan.beginPart(colon ? Mode.OPENING : Mode.CONTINUING);
        }
        return next;
    }

    /**
     * After a comma, a verb with a dose ends a note, unless the note is a condition or a
     * check that the dose depends on.
     */
    private static boolean leavesNote(SigPhraseScan scan, int i) {
        boolean dependent = scan.hasStarted() && (scan.notes.isInAdviceBracket(i)
                || scan.conditions.opensWithCondition(i) && scan.conditions.isConditionalClause(i));
        // "do not crush, for 10 days", "blister pack, 28 days", but not "recheck BP, 2 weeks"
        boolean bare = !scan.tokens.is(i, "for");
        boolean ofNote = bare && (!scan.has(Dose.class) || !scan.has(Schedule.class)
                || scan.notes.isAboutLater(scan.noteStart(), i) || scan.notes.isLengthOfComplaint(scan.noteStart()));
        PhraseMatch<Course> length = scan.isConditional() || !scan.hasStarted() || ofNote ? null
                : scan.courses.course(i, bare);
        boolean course = length != null && !scan.has(Course.class)
                && (scan.tokens.isEnd(length.next()) || scan.tokens.endsSentence(length.next()));
        boolean plainNote = !scan.isConditional() && scan.hasStarted()
                && !scan.notes.isAboutLater(scan.noteStart(), i)
                && !scan.notes.isLengthOfCheck(scan.noteStart(), i)
                && !scan.notes.isLengthOfHold(scan.noteStart(), i);
        boolean prn = plainNote && scan.doses.asNeeded(i) > 0;
        PhraseMatch<Schedule> lateSchedule = plainNote && !scan.has(Schedule.class)
                ? scan.schedules.schedule(i) : null;
        boolean schedule = lateSchedule != null && !lateSchedule.phrase().isOnce()
                && (scan.tokens.isEnd(lateSchedule.next()) || scan.tokens.endsSentence(lateSchedule.next())
                        || scan.tokens.is(lateSchedule.next(), ",", ")"));
        return course || prn || schedule || (NoteRules.opensNewDose(scan, i) || opensTimedDose(scan, i)) && !dependent;
    }

    /** {@code do not crush, 2 tabs at HS}: a count with its schedule is a dose of its own. */
    private static boolean opensTimedDose(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> dose = scan.isConditional() || !scan.hasStarted() ? null : scan.doses.dose(i);
        if (dose == null || !dose.phrase().unit().isCounted()) {
            return false;
        }
        PhraseMatch<Site> site = scan.sites.site(dose.next());
        return scan.schedules.schedule(site == null ? dose.next() : site.next()) != null;
    }

    /** {@code x 10 days with 1 tab at bedtime x 30 days}: a course that runs beside the one before it. */
    static int beside(SigPhraseScan scan, int i) {
        if (scan.mode() == Mode.NOTE || !scan.hasLength() || !scan.tokens.in(i, BESIDE_WORDS)
                || !scan.doses.opensDose(i + 1)) {
            return NOT_MINE;
        }
        scan.join(Link.AND);
        scan.enter(Mode.CONTINUING);
        return i + 1;
    }

    /** {@code and}, {@code plus}. */
    static int and(SigPhraseScan scan, int i) {
        if (!scan.tokens.in(i, AND_WORDS) && !scan.tokens.is(i, "&", "+")) {
            return NOT_MINE;
        }
        // "BID (with food and at bedtime)": the bedtime may be one of the two times
        boolean afterRemark = scan.isInBracket() && scan.last() instanceof SigPhrase.Joint joint
                && joint.link() == Link.BRACKET && !scan.tokens.is(i - 1, "(")
                && scan.schedules.dayTimes.timesOfDay(i + 1) != null;
        int drink = scan.has(Dose.class) ? scan.asides.measureOfDrink(i + 1) : NOT_MINE;
        if (drink > 0) {
            return drink;                                                          // "with food and a glass of water"
        }
        if (addsTimeToMeals(scan, i)) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);
        }
        if (!afterRemark) {
            scan.join(Link.AND);
        }
        if (scan.mode() != Mode.NOTE) {
            scan.enter(Mode.CONTINUING);
        }
        return i + 1;
    }

    /** {@code TID x 14 days, before meals and at hs}: three times a day, or four. */
    private static boolean addsTimeToMeals(SigPhraseScan scan, int i) {
        Schedule often = scan.last() instanceof SigPhrase.WithMeals ? scan.last(Schedule.class) : null;
        return often != null && often.isDailyRate() && often.times() < 4
                && scan.isAfter(Course.class, Schedule.class)
                && scan.schedules.dayTimes.timesOfDay(i + 1) != null;
    }

    /** {@code or}. */
    static int or(SigPhraseScan scan, int i) {
        boolean french = scan.tokens.is(i, "ou") && scan.sites.site(i) == null;    // "TID x 10 days, matin ou soir"
        if (!french && !scan.tokens.is(i, "or")) {
            return NOT_MINE;
        }
        if (scan.mode() == Mode.NOTE) {
            return i + 1;
        }
        // "TID or less often", "2 tabs or less BID": what is written is the most. "q8h or less" may mean less time.
        int less = scan.tokens.is(i + 1, "less", "fewer") ? scan.tokens.skip(i + 2, "often", "frequently") : i;
        boolean most = scan.last() instanceof Dose || scan.last() instanceof Schedule often && often.isDailyRate()
                && (less > i + 2 || !often.isHourly());
        if (most && less > i) {
            return less;
        }
        boolean andOr = SigText.sameAscii(scan.tokens.at(i).text(), "and/or")
                && scan.last() instanceof Schedule && scan.schedules.schedule(i + 1) != null;
        scan.join(andOr ? Link.AND : Link.OR);
        scan.enter(Mode.CONTINUING);
        return i + 1;
    }

    // ---- brackets

    /** {@code 1) take 1 tab}, {@code 2. take with food}: the number of an item in a list. */
    static int listNumber(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean item = scan.mode() == Mode.OPENING && scan.isAfterJoint() && tokens.isNumber(i)
                && tokens.at(i).wholeValue() > 0
                && !tokens.at(i).value().isAbove(LONGEST_LIST) && tokens.is(i + 1, ")", ".")
                && (tokens.in(i + 2, SigVocabulary.METHODS) || tokens.isNumber(i + 2));
        return item ? i + 2 : NOT_MINE;
    }

    /**
     * {@code 500 mg (2 tabs BID)}, {@code 500 mg (1 BID)}, {@code 200/5 mcg/2 puffs}: the count is the dose, the amount
     * before it its strength.
     */
    static int countAfterStrength(SigPhraseScan scan, int i) {
        boolean bracket = scan.tokens.is(i, "(");
        if (!bracket && !scan.tokens.is(i, "/") || !(scan.last() instanceof Dose dose) || !dose.awaitsCount()) {
            return NOT_MINE;
        }
        PhraseMatch<Dose> count = scan.doses.dose(i + 1);
        PhraseMatch<Dose> bare = bracket && count == null ? scan.doses.bareDose(i + 1) : null;
        count = bare != null && scan.schedules.schedule(bare.next()) != null ? bare : count;
        if (count == null || count.phrase().unit().isStrength() || count.phrase().strength() != null
                || dose.unit() == DoseUnit.GRAM && scan.product.is(ProductForm.Trait.TOPICAL)) {
            return NOT_MINE;
        }
        scan.replaceLast(count.phrase().asCountOf(dose));
        scan.enter(Mode.DOSING);
        if (bracket) {
            scan.openBracket();
        }
        return count.next();
    }

    /**
     * {@code 2 tablets QID (80 mg per day)}, {@code 1 tab BID = 20 mg daily}: the amount of drug in a day. Each dose
     * holds its share, which the product's strength is checked against.
     */
    static int dailyTotal(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean bracket = tokens.is(i, "(");
        int start = tokens.skip(i, "(", "=");
        boolean equals = tokens.is(start - 1, "=");
        Schedule often = (bracket || equals) && scan.last() instanceof Schedule known && known.isDailyRate()
                && known.times() > 1 ? known : null;
        Dose dose = often == null ? null : scan.last(Dose.class);
        boolean open = dose != null && dose.unit().isCounted() && dose.isFixed() && dose.strength() == null;
        AmountParser.Amount amount = open ? scan.amounts.amount(start) : null;
        AmountParser.Unit unit = amount == null ? null : scan.amounts.unit(amount.next());
        if (unit == null || !unit.unit().isStrength()) {
            return NOT_MINE;
        }
        int day = tokens.skip(unit.next(), "total");
        int end = tokens.is(day, "/", "per", "a") && tokens.is(day + 1, "day", "d") ? day + 2
                : tokens.is(day, "daily") ? day + 1 : day;
        int close = tokens.skip(end, "total", "dose");
        // "(20 mg daily)" may be a mistake
        boolean total = equals || day > unit.next() || close > end || end == day + 2;
        if (end == day || !total || bracket && !tokens.is(close, ")")) {
            return NOT_MINE;
        }
        ExactAmount each = amount.value().times(unit.scale()).dividedBy(ExactAmount.of(often.times()));
        scan.replace(dose, dose.withStrength(each, unit.unit(), Dose.Scope.TOTAL));
        return bracket ? close + 1 : close;
    }

    /**
     * {@code 2 tabs po (250 mg x 2)}, {@code 3 mg BID (1 mg tablets)}: how the dose is made up. A sum that does not
     * add up leaves the dose open.
     */
    static int sumOfDose(SigPhraseScan scan, int i) {
        boolean opens = scan.tokens.is(i, "(") || scan.last() instanceof Dose && scan.tokens.is(i, "=")
                || scan.tokens.is(i, "total") && !scan.isScheduled();
        Dose dose = opens && scan.mode() != Mode.NOTE && scan.hasOneDose() && !scan.isAfterThen()
                ? scan.last(Dose.class) : null;
        int times = scan.last(Schedule.class) instanceof Schedule often && often.isDailyRate() ? often.times() : 1;
        DoseSumParser.Sum sum = dose == null ? null : scan.sums.sum(dose, i, times);
        if (sum == null) {
            return NOT_MINE;
        }
        if (sum.dose() == null) {
            scan.doubt(SigDoubt.TWO_DOSES, i);
        } else {
            scan.replace(dose, sum.dose());
        }
        return sum.next();
    }

    /** An opening bracket: advice in it is a note, anything else usually repeats what came before. */
    static int openingBracket(SigPhraseScan scan, int i) {
        if (!scan.tokens.is(i, "(")) {
            return NOT_MINE;
        }
        int remark = scan.mode() == Mode.NOTE ? NOT_MINE : RemarkRules.remarkInBrackets(scan, i);
        if (remark > 0) {
            return remark;
        }
        int again = scan.mode() != Mode.NOTE && scan.last() instanceof Schedule often
                ? scan.doses.scheduleInBrackets(scan.last(Dose.class), often, i + 1) : NOT_MINE;
        if (again > 0) {
            return again;
        }
        scan.openBracket();
        if (scan.mode() == Mode.NOTE) {
            return i + 1;
        }
        scan.join(Link.BRACKET);
        // "(with metronidazole 500 mg TID)"
        boolean otherDrug = scan.has(Schedule.class) && scan.tokens.is(i + 1, "with", "plus")
                && scan.isUnknownWord(i + 2) && scan.doses.dose(i + 3) != null;
        // Let NoteRules.advice check a stop against the course before treating it as a note.
        boolean advice = scan.tokens.in(i + 1, SigVocabulary.ADVICE) && !scan.tokens.is(i + 1, "stop", "discontinue");
        if (otherDrug || scan.tokens.at(i + 1).kind() == SigToken.Kind.MEASUREMENT || advice) {
            scan.openNegatedNotePreservingCondition();
        } else {
            scan.enter(Mode.CONTINUING);
        }
        return i + 1;
    }

    /** A closing bracket. */
    static int closingBracket(SigPhraseScan scan, int i) {
        if (!scan.tokens.is(i, ")")) {
            return NOT_MINE;
        }
        scan.closeBracket();
        return i + 1;
    }

    // ---- other symbols

    /**
     * {@code 1 am / 2 pm}, {@code ac/hs}: a slash between two doses at named times, or between the times of one dose.
     * {@code TID/HS} may be three or four times a day.
     */
    static int slashBetweenDoses(SigPhraseScan scan, int i) {
        if (!scan.hasStarted() || !scan.tokens.is(i, "/")) {
            return NOT_MINE;
        }
        PhraseMatch<Dose> next = scan.doses.bareDose(i + 1);
        boolean afterTime = scan.last() instanceof SigPhrase.WithMeals
                || scan.last() instanceof Schedule known && known.isMoments();
        PhraseMatch<Schedule> time = scan.schedules.dayTimes.timesOfDay(next == null ? i + 1 : next.next());
        if (time == null || next == null && !afterTime) {
            return NOT_MINE;
        }
        Schedule often = scan.last(Schedule.class);
        if (scan.last() instanceof SigPhrase.WithMeals && often != null && often.isDailyRate() && often.times() < 4) {
            scan.doubt(SigDoubt.TIMES_UNCLEAR, i);                                 // "TID ac/hs"
        }
        scan.join(Link.AND);
        scan.enter(Mode.CONTINUING);
        return i + 1;
    }

    /** Any other symbol says nothing. A slash may open {@code /day} or {@code /eye}. */
    static int straySymbol(SigPhraseScan scan, int i) {
        SigToken token = scan.tokens.at(i);
        boolean symbol = token.kind() == SigToken.Kind.PUNCTUATION && !token.is("#", "-", "\u00b0")
                || token.is("=") && token.kind() == SigToken.Kind.COMPARISON;
        boolean opensRate = token.is("/") && scan.mode() != Mode.NOTE
                && (scan.schedules.schedule(i) != null || scan.sites.site(i) != null);
        boolean total = token.is("=") && scan.has(Schedule.class) && scan.asides.aside(i) > 0;
        return symbol && !opensRate && !total ? i + 1 : NOT_MINE;                  // "= 150 mg/day"
    }
}
