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
import io.github.carlos_emr.carlos.prescript.sig.SigToken.Kind;

import java.util.List;
import java.util.Set;

/**
 * Rules for what no other rule could use: numbers, dosing words and words without a meaning.
 *
 * <p>These rules stand last. Each of them decides whether what is left over is only a remark, or leaves a
 * {@link SigDoubt} so that no quantity is calculated: nothing in a dosing clause is passed over in silence.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or
 * {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class LeftoverRules {

    private static final int NOT_MINE = SigPhraseScan.NOT_MINE;

    /** {@code 21/28} is a cycle of days; larger pairs are strengths. */
    private static final int LONGEST_CYCLE = 42;

    /** Words between a count and its period: {@code 3 per week}. */
    private static final String[] PER = {"a", "per", "/", "each", "every"};

    /** How far a bracket is looked for around a number, in tokens. */
    private static final int LONGEST_BRACKET = 20;

    private static final Set<String> EXTRA_WITHOUT_AMOUNT_WORDS = Set.of("extra", "additional", "double");

    static final Spec LEFTOVER_NUMBER_SPEC = PhraseRuleTable.specOn("LeftoverRules.leftoverNumber",
            LeftoverRules::leftoverNumber, Kind.NUMBER, Kind.RATIO, Kind.UNREADABLE_NUMBER, Kind.CLOCK_TIME);
    static final Spec EXTRA_WITHOUT_AMOUNT_SPEC = PhraseRuleTable.specWords("LeftoverRules.extraWithoutAmount",
            LeftoverRules::extraWithoutAmount, EXTRA_WITHOUT_AMOUNT_WORDS);
    static final Spec LEFTOVER_RATIO_SPEC = PhraseRuleTable.specWords("LeftoverRules.leftoverRatio",
            LeftoverRules::leftoverRatio, "every", "each", "per");
    static final Spec LEFTOVER_SCHEDULING_WORD_SPEC = PhraseRuleTable.specWords("LeftoverRules.leftoverSchedulingWord",
            LeftoverRules::leftoverSchedulingWord, SigVocabulary.SCHEDULING_WORDS);
    static final Spec UNKNOWN_TIME_SPEC = PhraseRuleTable.specOn("LeftoverRules.unknownTime",
            LeftoverRules::unknownTime, Kind.WORD, Kind.MEASUREMENT);

    private LeftoverRules() {
    }

    /**
     * A number that belongs to nothing. In a dosing clause it withholds the quantity; in a
     * remark it is part of the remark.
     */
    static int leftoverNumber(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        SigToken.Kind kind = tokens.at(i).kind();
        if (!tokens.isNumber(i) && kind != SigToken.Kind.RATIO && kind != SigToken.Kind.UNREADABLE_NUMBER
                && kind != SigToken.Kind.CLOCK_TIME) {
            return NOT_MINE;
        }
        AmountParser.Range range = scan.amounts.range(i);
        int next = range == null ? i + 1 : range.next();
        if (isNumberOfADisease(scan, i, next)) {
            return next;
        }
        int complaints = countedComplaints(scan, i, range);
        if (complaints > 0) {
            return complaints;
        }
        int measured = afterMeasure(scan, i, next);
        if (measured > 0) {
            return measured;
        }
        int digits = impossibleAmount(tokens, i);
        if (digits >= 0 && scan.mode() != Mode.NOTE) {
            scan.add(new SigPhrase.Doubtful(SigDoubt.NOT_A_NUMBER, digits == i ? tokens.at(i).text()
                    : tokens.at(i).text() + " " + tokens.at(digits).text()));
            return digits + 1;
        }
        if (isPartOfTheDose(scan, i, next)) {
            scan.add(unread(tokens, i));
            return next;
        }
        boolean inDosing = scan.mode() == Mode.DOSING || scan.isDoseExpectedAt(i)
                // "10/325, 1 tab"
                || scan.isIn(Mode.OPENING, Mode.CONTINUING) && kind != SigToken.Kind.RATIO
                || scan.mode() == Mode.REMARK && scan.hasStarted() && !scan.isAfterPreposition();
        if (inDosing || isMisspeltDose(scan, next) || isMultiplied(scan, next) || isLeftoverLength(scan, i, next)
                || isLeftoverRate(scan, i, next)) {
            scan.add(unread(tokens, i));
        }
        return next;
    }

    /** {@code one metformin 500 mg tablet}: the card names the unknown word with its number. */
    private static SigPhrase.Doubtful unread(SigTokens tokens, int i) {
        SigToken after = tokens.at(i + 1);
        boolean counts = after.kind() == SigToken.Kind.WORD && !SigVocabulary.hasMeaning(after.word());
        String number = tokens.at(i).text();
        return new SigPhrase.Doubtful(SigDoubt.UNREAD_NUMBER, counts ? number + " " + after.text() : number);
    }

    /** Where the digits of {@code 1.2.5 tablets}, {@code 1 1/0 tablet} or {@code 1 3/2 tablets} end, or -1. */
    private static int impossibleAmount(SigTokens tokens, int i) {
        SigToken fraction = tokens.at(i + 1);
        boolean impossible = fraction.kind() == SigToken.Kind.UNREADABLE_NUMBER || fraction.isNumber()
                && fraction.value().isZero() || fraction.kind() == SigToken.Kind.RATIO;
        int last = tokens.at(i).kind() == SigToken.Kind.UNREADABLE_NUMBER ? i
                : tokens.at(i).wholeValue() > 0 && impossible ? i + 1 : NOT_MINE;
        return last >= 0 && DoseUnit.of(tokens.at(last + 1).word()) != null ? last : NOT_MINE;
    }

    /** {@code double check}, {@code extra care}: such a word without an amount after it. */
    static int extraWithoutAmount(SigPhraseScan scan, int i) {
        boolean note = scan.tokens.in(i, EXTRA_WITHOUT_AMOUNT_WORDS) && !scan.tokens.is(i + 1, "dose", "doses")
                && DoseUnit.of(scan.tokens.at(i + 1).word()) == null && scan.amounts.amount(i + 1) == null;
        if (note && !scan.tokens.is(i, "double") && OccasionRules.isAddedToSchedule(scan, i)) {
            scan.doubt(SigDoubt.EXTRA_DOSE, i);                                    // "BID and extra for pain"
        }
        return note ? scan.note(i) : NOT_MINE;
    }

    /** {@code 2 per tablet}: a ratio that no rule took. {@code 1 tab per dose} says nothing new. */
    static int leftoverRatio(SigPhraseScan scan, int i) {
        if (scan.tokens.is(i, "every", "each") && scan.tokens.is(i + 1, "dose") && scan.last() instanceof Dose) {
            return i + 2;                                                          // "1 tab every dose BID"
        }
        if (!scan.tokens.is(i, "per") || scan.amounts.unit(i + 1) == null || scan.tokens.is(i + 1, "dose")
                || !(scan.last() instanceof Dose)) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.UNREAD_NUMBER, i);
        return i + 2;
    }

    /** {@code alternate}, {@code divided}, {@code every}: a word that changes how much is taken. */
    static int leftoverSchedulingWord(SigPhraseScan scan, int i) {
        if (!scan.tokens.in(i, SigVocabulary.SCHEDULING_WORDS)) {
            return NOT_MINE;
        }
        String next = scan.tokens.at(i + 1).word();
        // "for cyclic vomiting"
        boolean complaint = scan.tokens.is(i - 1, "for") && scan.isUnknownWord(i + 1);
        boolean otherDrug = scan.tokens.is(i, "other", "another") && scan.isAfterPreposition()
                && scan.tokens.isWord(i + 1)
                // "with other drops"
                && !SigVocabulary.DAYS_IN.containsKey(next) && !SigVocabulary.DAY_PARTS.containsKey(next);
        if (!complaint && !otherDrug) {
            scan.doubt(SigDoubt.UNREAD_SCHEDULING_WORD, i);
        }
        return i + 1;
    }

    /** {@code please}, {@code patient}, {@code the}, {@code all in the morning}. */
    static int linkingWord(SigPhraseScan scan, int i) {
        boolean together = scan.has(Dose.class) && scan.tokens.is(i, "all")
                && (scan.tokens.is(i + 1, "together") || scan.schedules.single(i + 1) != null);
        return together || scan.tokens.in(i, SigVocabulary.LINKING_WORDS) ? i + 1 : NOT_MINE;
    }

    /** {@code in the morning, xyz, and at bedtime}: an unknown word in a list of times may be a time. */
    static int unknownTime(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean listed = scan.hasStarted() && tokens.is(i - 1, ",", "and", "&") && tokens.is(i + 1, ",", "and", "&")
                && scan.isUnknownWord(i);
        if (!listed || !(scan.lastBeforeJoint() instanceof Schedule before) || !before.isMoments()) {
            return NOT_MINE;
        }
        PhraseMatch<Schedule> after = scan.schedules.schedule(tokens.skip(i + 1, ",", "and", "&"));
        if (after == null || !after.phrase().isMoments()) {
            return NOT_MINE;
        }
        scan.doubt(SigDoubt.UNKNOWN_WORD, i);
        return i + 1;
    }

    /**
     * Any other word. One that opens a sentence begins a note. One inside a dosing clause is a remark when the clause
     * ends after it, and withholds the quantity when more dosing follows.
     */
    static int anyOtherWord(SigPhraseScan scan, int i) {
        // After "2 xyz" the schedule is still that of a dose.
        if (scan.mode() == Mode.OPENING && !(scan.last() instanceof SigPhrase.Doubtful)) {
            scan.openNameNote();
            return i + 1;
        }
        String word = scan.tokens.at(i).word();
        boolean lettered = !word.isEmpty() && Character.isLetterOrDigit(word.charAt(0));    // "4th weekly"
        boolean sameHour = scan.tokens.is(i, "hour") && scan.tokens.is(i - 1, "same");
        boolean unexplained = !scan.isAfterPreposition() && lettered && !sameHour
                && !SigVocabulary.REMARKS.contains(word) && !ComplaintWords.contains(word) && !isLevel(scan, i);
        boolean place = scan.hasStarted() && scan.tokens.is(i - 1, "both") && !scan.tokens.is(i - 2, "for", "of")
                && !(scan.lastBeforeJoint() instanceof SigPhrase.AsNeeded);
        if (unexplained && SigVocabulary.isNearlyDosing(word)) {
            scan.doubt(SigDoubt.UNKNOWN_WORD, i);                                  // "x 30 days weekdys"
        } else if (place && scan.isUnknownWord(i)) {
            scan.doubt(SigDoubt.SITES_UNKNOWN, i);                                 // "2 sprays in both xyz"
        } else if (unexplained) {
            scan.leaveUnexplained(i);
        }
        scan.enter(Mode.REMARK);
        return i + 1;
    }

    /** {@code low back pain}, {@code high dose}, but not the end of {@code BID or high}. */
    private static boolean isLevel(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int next = tokens.is(i + 1, "-") ? i + 2 : i + 1;
        return tokens.is(i, "low", "high") && (ComplaintWords.contains(tokens.at(next).word())
                || tokens.at(next).kind() == SigToken.Kind.MEASUREMENT
                || tokens.is(next, "dose", "doses", "vitamin", "vit",
                "risk", "salt", "fat", "protein", "potassium", "sodium", "magnesium", "ferritin",
                "testosterone", "libido"));
    }

    // ---- what makes a number a remark

    /**
     * {@code half of xyz}, {@code 25 to 150 to 300 mg}, {@code daily (2)}, {@code daily (21/28)}: a number that nothing
     * explains and that must have to do with the dose.
     */
    private static boolean isPartOfTheDose(SigPhraseScan scan, int i, int next) {
        SigTokens tokens = scan.tokens;
        if (scan.mode() == Mode.REMARK && scan.isAfterPreposition()) {
            return false;
        }
        SigToken number = tokens.at(i);
        if (number.kind() == SigToken.Kind.RATIO) {
            List<ExactAmount> parts = number.ratioParts();
            return scan.lastBeforeJoint() instanceof Schedule && parts.size() == 2
                    && isCycle(parts.getFirst().wholeValue(), parts.getLast().wholeValue());
        }
        if (!number.isNumber()) {
            return false;
        }
        boolean part = ExactAmount.ONE.isAbove(number.value()) && !number.value().isZero() && !tokens.is(next, "%");
        boolean range = tokens.is(next, "to", "-", "or") && tokens.isNumber(next + 1);
        return part || range || isAloneInBrackets(scan, i);
    }

    /** {@code 21/28}, {@code 5/7}: so many days of so many; {@code 21/7}: days on and days off. */
    private static boolean isCycle(int first, int second) {
        return second > 0 && second % 7 == 0 && second <= LONGEST_CYCLE
                && (first < second || second == 7 && first % 7 == 0);
    }

    /** {@code daily (2)}, but not {@code 2 tabs (2) TID (3)}. */
    private static boolean isAloneInBrackets(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int first = i;
        while (first > i - LONGEST_BRACKET && isInNumberList(tokens, first - 1)) {
            first--;
        }
        int last = i;
        while (last < i + LONGEST_BRACKET && isInNumberList(tokens, last + 1)) {
            last++;
        }
        if (!tokens.is(first - 1, "(") || !tokens.is(last + 1, ")")) {
            return false;
        }
        Dose dose = scan.last(Dose.class);
        Schedule often = scan.last(Schedule.class);
        ExactAmount value = tokens.at(i).value();
        boolean saidAgain = dose != null && dose.max().sameValue(value) || often != null
                && value.sameValue(ExactAmount.of(often.times()));
        return first < last || !saidAgain;
    }

    private static boolean isInNumberList(SigTokens tokens, int i) {
        return tokens.isNumber(i) || tokens.is(i, ",", "-", "+", "&", "and");
    }

    /**
     * {@code 8 oz}, {@code 70 kg}, {@code over 140}, {@code INR 2-3}: a measurement. Answers
     * the position after it, or -1.
     */
    private static int afterMeasure(SigPhraseScan scan, int i, int next) {
        SigTokens tokens = scan.tokens;
        int unit = tokens.is(next, "\u00b0", "/") ? next + 1 : next;
        if (tokens.in(unit, SigVocabulary.OTHER_MEASURES)) {
            return unit + 1;
        }
        boolean target = tokens.at(i - 1).kind() == SigToken.Kind.COMPARISON
                || tokens.is(i - 1, "over", "under", "above", "below", "than")
                || tokens.at(i - 1).kind() == SigToken.Kind.MEASUREMENT && scan.mode() == Mode.REMARK;
        return target ? next : NOT_MINE;
    }

    /** {@code 1 tabelt}, {@code 2 xyz BID}. */
    private static boolean isMisspeltDose(SigPhraseScan scan, int i) {
        boolean opens = scan.isIn(Mode.OPENING, Mode.CONTINUING) && scan.schedules.schedule(i + 1) != null;
        return scan.isUnknownWord(i) && (opens || DoseUnit.isNearly(scan.tokens.at(i).word()));
    }

    /** {@code type 2 diabetes}, {@code CKD 3}, {@code HSV 2 x 30 days}, but not {@code herpes 1 x daily}. */
    private static boolean isNumberOfADisease(SigPhraseScan scan, int i, int next) {
        SigTokens tokens = scan.tokens;
        return ComplaintWords.isNumbered(tokens.at(i - 1).word()) && scan.schedules.schedule(next) == null
                && (!tokens.is(next, "x", "per", "/", "-") || scan.courses.course(next, false) != null);
    }

    /** Where {@code for 2 infections}, {@code for two separate wounds} ends, or -1; not {@code for 2 days pain}. */
    private static int countedComplaints(SigPhraseScan scan, int i, AmountParser.Range range) {
        SigTokens tokens = scan.tokens;
        if (range == null || range.whole() < 2 || !tokens.is(i - 1, "for")) {
            return -1;
        }
        int complaint = tokens.skip(range.next(), "separate", "different", "small", "large", "bad", "broken",
                "infected");
        String word = tokens.at(complaint).word();
        boolean several = word.endsWith("s") && !word.endsWith("ss") && ComplaintWords.contains(word);
        return several && scan.schedules.period(complaint + 1) == null ? complaint + 1 : -1;
    }

    /** {@code 2 x 3}. */
    private static boolean isMultiplied(SigPhraseScan scan, int i) {
        return scan.tokens.is(i, "x") && scan.tokens.isNumber(i + 1);
    }

    /**
     * {@code to a maximim of 3 per day}, {@code 3 xyzzy per week}, but not {@code for type 2 diabetes},
     * {@code for covid 19 daily} or {@code for migraine, 4 attacks per month}.
     */
    private static boolean isLeftoverRate(SigPhraseScan scan, int i, int next) {
        SigTokens tokens = scan.tokens;
        boolean counted = tokens.is(next, PER) || tokens.is(i - 1, "of");
        boolean ofWord = !counted && scan.isUnknownWord(next) && tokens.is(next + 1, PER);
        return scan.hasStarted() && (counted && scan.schedules.period(next) != null
                || ofWord && scan.schedules.period(next + 1) != null);
    }

    /** {@code for pain 7 days}: a length inside a remark that no rule took as the course. */
    private static boolean isLeftoverLength(SigPhraseScan scan, int i, int unit) {
        boolean inRemark = scan.hasStarted()
                && (scan.mode() == Mode.REMARK && scan.isAfterPreposition() || scan.mode() == Mode.CONTINUING);
        String word = scan.tokens.at(unit).word();
        return inRemark && word.length() > 1 && SigVocabulary.DAYS_IN.containsKey(word)
                && !scan.tokens.in(i - 1, SigVocabulary.BEFORE_A_MOMENT)
                && !scan.tokens.is(unit + 1, "ago", "before", "after", "prior", "later");
    }
}
