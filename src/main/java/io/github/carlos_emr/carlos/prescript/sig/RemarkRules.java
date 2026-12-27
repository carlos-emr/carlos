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

import java.util.Set;

/**
 * Rules for remarks that hold numbers or dosing words and are not part of the dose: who the patient is, what was taken
 * before, when the first dose is due and what a bracket adds.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or
 * {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class RemarkRules {

    private static final int NOT_MINE = SigPhraseScan.NOT_MINE;
    private static final int WEEK = 7;
    private static final int FOUR_WEEKS = 28;

    /** Words before a number that says something about the patient or the claim. */
    private static final Set<String> FACTS = Set.of("age", "aged", "wt", "weight", "ht", "height", "bmi",
            "bsa", "section", "sect", "pregnant");

    /** Words before {@code dose} that only describe the dose in the direction. */
    private static final Set<String> DESCRIBES_A_DOSE = Set.of("new", "current", "present", "low", "lower",
            "high", "higher", "reduced", "increased", "decreased", "renal", "elderly", "pediatric", "paediatric",
            "adult");

    /** What happened to a dose: {@code dose reduced}, {@code reduced from 2 tabs}, {@code reduced to 1 tab}. */
    private static final Set<String> CHANGED = Set.of("increased", "decreased", "reduced", "changed",
            "switched", "lowered", "raised", "titrated", "tapered", "doubled", "converted", "adjusted");

    private static final Set<String> CHANGED_DOSE_LEADERS = PhraseRuleTable.union(CHANGED, "switch", "change");
    private static final Set<String> SAME_TIME_PREFIX = Set.of("at", "about", "around", "on", "the", "a");
    private static final Set<String> SAME_TIME_ADJECTIVES = Set.of("same", "fixed", "set", "regular");
    private static final Set<String> CHOICE_LEADERS = Set.of("depending", "dependent", "according", "based");

    static final Spec COMPLAINT_SPEC = PhraseRuleTable.specWords("RemarkRules.complaint",
            RemarkRules::complaint, "for");
    static final Spec FACT_SPEC = PhraseRuleTable.specWordsAnd("RemarkRules.fact", RemarkRules::fact,
            PhraseRuleTable.NUMBER_ONLY, PhraseRuleTable.union(AmountParser.RANGE_WORDS, FACTS));
    static final Spec STRENGTH_LABEL_SPEC = PhraseRuleTable.specWords("RemarkRules.strengthLabel",
            RemarkRules::strengthLabel, "strength");
    static final Spec SICK_DAY_RULES_SPEC = PhraseRuleTable.specWords("RemarkRules.sickDayRules",
            RemarkRules::sickDayRules, "sick");
    static final Spec HISTORY_SPEC = PhraseRuleTable.specWords("RemarkRules.history", RemarkRules::history, "on");
    static final Spec PREVIOUS_DOSE_SPEC = PhraseRuleTable.specWords("RemarkRules.previousDose",
            RemarkRules::previousDose, PhraseRuleTable.union(CHANGED, "instead", "in", "up", "down", "switch",
                    "change", "was", "previously", "formerly", "replaces", "replacing"));
    static final Spec PREVIOUS_DOSE_IN_NOTE_SPEC = PREVIOUS_DOSE_SPEC.onlyWords("was");
    static final Spec CHANGED_DOSE_SPEC = PhraseRuleTable.specWords("RemarkRules.changedDose",
            RemarkRules::changedDose, CHANGED_DOSE_LEADERS);
    static final Spec DESCRIBED_DOSE_SPEC = PhraseRuleTable.specWords("RemarkRules.describedDose",
            RemarkRules::describedDose, PhraseRuleTable.union(DESCRIBES_A_DOSE, "dose", "dosage", "change"));
    static final Spec SAME_TIME_SPEC = PhraseRuleTable.specWords("RemarkRules.sameTime", RemarkRules::sameTime,
            PhraseRuleTable.union(SAME_TIME_PREFIX, SAME_TIME_ADJECTIVES, "new"));
    static final Spec CHOICE_BY_NEED_SPEC = PhraseRuleTable.specWords("RemarkRules.choiceByNeed",
            RemarkRules::choiceByNeed, CHOICE_LEADERS);
    static final Spec DAY_OF_TREATMENT_SPEC = PhraseRuleTable.specWords("RemarkRules.dayOfTreatment",
            RemarkRules::dayOfTreatment, "day");

    /** What people do about a day when they are ill: {@code sick day rules}. */
    private static final String[] GUIDANCE = {"rules", "rule", "plan", "guidance", "guideline",
            "guidelines", "management",
            "protocol", "instructions", "advice", "education", "medication", "medications"};

    /** Words in a bracket that may say where or how much. */
    private static final Set<String> DOSING_WORDS_IN_BRACKETS = Set.of("left", "right", "both", "bilateral",
            "bilaterally", "each",
            "per", "x", "total", "up", "ss", "a", "an", "same", "or", "and", "separate", "single",
            "entire", "remaining", "only");

    private RemarkRules() {
    }

    /**
     * A complaint can have its own length or location. Read the whole phrase before "lasting" can supply
     * a course, "for" can suggest an occasional dose or "both knees" can count as two sites for drops.
     */
    static int complaint(SigPhraseScan scan, int i) {
        int end = afterComplaint(scan, i);
        if (end > 0 && SigVocabulary.isSeveralLimbs(scan.tokens.at(end - 1).word())) {
            Dose dose = scan.last(Dose.class);
            if (dose != null && dose.unit() == DoseUnit.PATCH) {
                scan.doubt(SigDoubt.SITES_UNKNOWN, i);                             // no product form, but a patch
            }
        }
        return end;
    }

    /** The end of a recognised indication, also used to check what follows a dispensing count. */
    static int afterComplaint(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "for") || !ComplaintWords.contains(tokens.at(i + 1).word())) {
            return NOT_MINE;
        }
        if (tokens.is(i + 2, "lasting", "lasts", "of", "since")) {
            PhraseMatch<Course> history = scan.courses.numberOfDays(i + 3);
            return history == null ? NOT_MINE : history.next();
        }
        // Keep possible sites of application for local treatments ("apply 1 patch for pain in both knees").
        if (tokens.is(i + 2, "in", "on") && !scan.product.is(ProductForm.Trait.TOPICAL)
                && !scan.product.is(ProductForm.Trait.PATCH)) {
            int end = ComplaintWords.partOfBody(tokens, i + 3);
            if (end > 0 && tokens.in(end - 1, SigVocabulary.LIMBS)) {
                return end;
            }
        }
        return NOT_MINE;
    }

    // ---- the patient and the claim

    /** {@code age 65}, {@code wt: 12.5 kg}, {@code section 8}, {@code 28 weeks pregnant}. */
    static int fact(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        AmountParser.Range weeks = scan.amounts.range(i);
        if (weeks != null && SigVocabulary.DAYS_IN.containsKey(tokens.at(weeks.next()).word())
                && tokens.is(weeks.next() + 1, "pregnant", "gestation")) {
            return weeks.next() + 2;
        }
        AmountParser.Range value = tokens.in(i, FACTS)
                ? scan.amounts.range(tokens.skip(i + 1, ":", "=", "is", "of", "about")) : null;
        if (value == null) {
            return NOT_MINE;
        }
        boolean unit = tokens.in(value.next(), SigVocabulary.OTHER_MEASURES) || tokens.is(value.next(), "yo", "y")
                || SigVocabulary.DAYS_IN.containsKey(tokens.at(value.next()).word());
        return unit ? value.next() + 1 : value.next();
    }

    /** {@code Strength: 500 mg}: the product said again. */
    static int strengthLabel(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.is(i, "strength") ? tokens.skip(i + 1, ":", "=", "is", "of", "-") : i;
        if (at == i) {
            return NOT_MINE;
        }
        int concentration = scan.doses.concentration(at);
        AmountParser.Range amount = scan.amounts.range(at);
        int after = amount != null ? amount.next() : tokens.at(at).kind() == SigToken.Kind.RATIO ? at + 1 : i;
        AmountParser.Unit unit = after > i ? scan.amounts.unit(after) : null;
        boolean strength = unit != null && unit.unit().isStrength();
        return concentration > 0 ? concentration : strength ? unit.next() : NOT_MINE;
    }

    /** {@code sick day rules}: what to do on such a day, not a day of treatment. */
    static int sickDayRules(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        return tokens.is(i, "sick") && tokens.is(i + 1, "day", "days") && tokens.is(i + 2, GUIDANCE) ? i + 3 : NOT_MINE;
    }

    /** {@code on this for 6 months}: how long the patient has been on the drug. */
    static int history(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean before = scan.isAfterJoint() && scan.hasStarted() && tokens.is(i, "on")
                && tokens.is(i + 1, "this", "it", "same");
        PhraseMatch<Course> length = before
                ? scan.courses.course(tokens.skip(i + 2, "drug", "medication", "med", "dose"), false) : null;
        return length == null ? NOT_MINE : length.next();
    }

    // ---- the dose, now and before

    /**
     * {@code instead of 2 tabs BID}, {@code (was 1 tab daily)}, {@code increased from 5 mg},
     * {@code replaces ramipril}: what was taken before.
     */
    static int previousDose(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = afterPreviousWords(tokens, i);
        if (at < 0 || scan.mode() == Mode.NOTE && !(scan.isInName() && tokens.is(i, "was"))) {
            return NOT_MINE;
        }
        at = tokens.skip(at, "the", "previous", "old", "usual", "on", "taking", "a", ":");
        int afterName = at;
        if (tokens.isWord(at) && !SigVocabulary.hasMeaning(tokens.at(at).word())
                && scan.doses.dose(at) == null && scan.schedules.schedule(at) == null) {
            afterName = at + 1;
        }
        PhraseMatch<Dose> dose = scan.doses.dose(afterName);
        dose = dose == null ? scan.doses.bareDose(afterName) : dose;
        int next = dose == null ? afterName : dose.next();
        PhraseMatch<Schedule> often = scan.schedules.schedule(next);
        next = often == null ? next : often.next();
        int now = tokens.skip(next, ",", "and", "is");
        if (!scan.hasStarted() && dose != null && tokens.is(now, "now") && scan.doses.opensDose(now + 1)) {
            scan.open();
            return now + 1;                                                        // "was 5 mg, now 10 mg daily"
        }
        boolean past = often != null && scan.hasStarted() && !tokens.is(i, "instead", "in") && !tokens.is(i - 1, "(")
                && afterName == at;
        if (past && scan.courses.course(next, false) != null) {
            scan.doubt(SigDoubt.LENGTH_OPEN, i);                                 // "increased from 1 tab BID x 30 days"
        }
        if (scan.mode() != Mode.OPENING) {
            scan.enter(Mode.REMARK);
        }
        return next;
    }

    private static int afterPreviousWords(SigTokens tokens, int i) {
        if (tokens.is(i, "instead") && tokens.is(i + 1, "of")) {
            return i + 2;
        }
        if (tokens.is(i, "in") && tokens.is(i + 1, "place") && tokens.is(i + 2, "of")) {
            return i + 3;
        }
        if ((tokens.in(i, CHANGED) || tokens.is(i, "up", "down", "switch", "change")) && tokens.is(i + 1, "from")) {
            return i + 2;
        }
        return tokens.is(i, "was", "previously", "formerly", "replaces", "replacing") ? i + 1 : NOT_MINE;
    }

    /**
     * {@code dose increased to 2 tabs BID}, written after another dose: which of the two is meant is not said. The
     * same dose again is a remark.
     */
    static int changedDose(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean changed = scan.hasStarted() && tokens.in(i, CHANGED_DOSE_LEADERS)
                && tokens.is(i + 1, "to");
        PhraseMatch<Dose> dose = changed ? scan.doses.dose(i + 2) : null;
        PhraseMatch<Schedule> often = changed ? scan.schedules.schedule(dose == null ? i + 2 : dose.next()) : null;
        if (dose == null && often == null) {
            return NOT_MINE;
        }
        if (scan.isAfterThen() && dose != null && tokens.is(i, "switch", "change")) {
            scan.resumeDosingAfterThen();
            return i + 2;                                                      // "then switch to 2 tabs daily x 3 days"
        }
        Dose known = scan.last(Dose.class);
        Schedule knownOften = scan.last(Schedule.class);
        boolean same = (dose == null || known.sameAmount(dose.phrase()))
                && (often == null || knownOften != null && ScheduleCombiner.with(knownOften, often.phrase()) != null);
        if (!same) {
            scan.doubtChange(i);
        }
        return often == null ? dose.next() : often.next();
    }

    /** {@code new dose}, {@code dose reduced}, {@code renal dose}: a name for the dose that stands in the direction. */
    static int describedDose(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean before = tokens.in(i, DESCRIBES_A_DOSE) && tokens.is(i + 1, "dose", "dosage", "dosing");
        boolean after = tokens.is(i, "dose", "dosage") && (tokens.in(i + 1, CHANGED)
                || tokens.is(i + 1, "change", "increase", "reduction", "adjustment", "decrease"));
        after |= tokens.is(i, "change") && tokens.is(i + 1, "in") && tokens.is(i + 2, "dose", "dosage");
        int next = tokens.is(i + 1, "in") ? i + 3 : i + 2;
        if (after && tokens.is(next, "from") && tokens.in(i + 1, CHANGED)) {
            // "dose increased from 1 tab": the rest is read next
            return i + 1;
        }
        boolean open = tokens.is(next, "to", "by", "as", "if", "when", "of", ":", "=", "is", "every")
                || scan.amounts.range(next) != null;
        return scan.hasStarted() && !scan.isAfterThen() && (before || after) && !open ? next : NOT_MINE;
    }

    // ---- when

    /** {@code BID, same time each day}, {@code weekly, same day each week}: when, for a schedule that is known. */
    static int sameTime(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean renewed = scan.product.is(ProductForm.Trait.PATCH) && scan.untimedDose() != null && tokens.is(i, "new")
                && (tokens.at(i + 1).wholeValue() == 1 || tokens.is(i + 1, "patch"));
        if (renewed) {
            return i + 2;                                                          // "21 mg patch, new one every AM"
        }
        int at = tokens.skip(i, SAME_TIME_PREFIX);
        boolean hour = tokens.in(at, SAME_TIME_ADJECTIVES) && tokens.is(at + 1, "time", "times", "hour");
        boolean day = tokens.is(at, "same") && tokens.is(at + 1, "day", "days", "date", "weekday");
        if (!day && !hour) {
            return NOT_MINE;
        }
        if (!scan.isScheduled() && !scan.has(SigPhrase.WithMeals.class)) {
            // "1 tab same time every day": the schedule is read next
            return scan.untimedDose() != null && tokens.is(at + 2, "every", "each", "daily") ? at + 2 : NOT_MINE;
        }
        int period = tokens.skip(at + 2, "of", "the", "each", "every");
        boolean named = tokens.is(period, "day", "days", "daily", "morning", "evening", "night", "week", "wk", "month");
        // "daily, on the same day each week", "weekly, same date each month"
        int days = tokens.is(period, "month") ? FOUR_WEEKS : tokens.is(period, "week", "wk") ? WEEK : 0;
        int known = scan.daysBetweenDoses();
        if (day && known > 0 && known < days) {
            Schedule lastSchedule = scan.last(Schedule.class);
            Site lastSite = scan.last(Site.class);
            boolean fromOd = lastSchedule != null && lastSchedule.fromOd()
                    || lastSite != null && lastSite.fromOd();
            scan.doubt(fromOd ? SigDoubt.CONFLICTING_FREQUENCIES : SigDoubt.SCHEDULES_DIFFER, i);
        }
        return named ? period + 1 : day ? NOT_MINE : at + 2;
    }

    /**
     * {@code 1-2 tabs BID depending on pain}, {@code according to need}: which of the written amounts is taken. The
     * quantity is that of the highest use, so this changes nothing. {@code Depending on blood sugar} is a scale that
     * the direction does not give, and the weight of the patient decides on one of the amounts.
     */
    static int choiceByNeed(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean words = tokens.in(i, CHOICE_LEADERS)
                && tokens.is(i + 1, "on", "upon", "to");
        int need = tokens.skip(i + 2, "the", "your", "severity", "intensity", "level", "degree", "of");
        boolean named = ComplaintWords.contains(tokens.at(need).word())
                || tokens.is(need, "need", "needs", "symptom", "tolerance", "comfort");
        return words && named && !tokens.is(need, "weight") && scan.hasStarted() ? need + 1 : NOT_MINE;
    }

    /**
     * {@code 1 tab BID x 9 days (day 5 of 14)}: how far the treatment is. {@code 1 tab daily on day 1 of 28} says when
     * the dose is taken.
     */
    static int dayOfTreatment(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean status = tokens.is(i, "day") && !tokens.is(i - 1, "on")
                && (scan.has(Schedule.class) || scan.mode() == Mode.OPENING && !scan.hasStarted())
                && tokens.isNumber(i + 1) && tokens.is(i + 2, "of", "/") && tokens.isNumber(i + 3);
        int next = tokens.skip(i + 4, "day", "days", "today", "now");
        return status && !tokens.is(next, "cycle", "cycles", "-", "to", "week", "weeks") ? next : NOT_MINE;
    }

    // ---- brackets

    /**
     * Finds the end of a bracket that holds nothing but words that say nothing about the dose: {@code (ODB)},
     * {@code (water pill)}, {@code (dx: HTN)}.
     *
     * @param scan SigPhraseScan the reader
     * @param i    int position of the opening bracket
     * @return int the position after the closing bracket, or {@link SigPhraseScan#NOT_MINE}
     */
    static int remarkInBrackets(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int parts = partsOfTheCount(scan, i);
        if (parts > 0) {
            return parts;
        }
        boolean unknown = false;
        int at = i + 1;
        while (tokens.isWord(at) || tokens.is(at, ",", ":", "-", "/", "'")) {
            // "Thursday (MTX day)"
            boolean day = at > i + 1 && tokens.is(at, "day", "days") && scan.last() instanceof Schedule known
                    && !known.weekdays().isEmpty();
            boolean named = tokens.is(at + 1, ")") && (day || namesTheUnit(scan, at, at > i + 1));
            boolean look = tokens.in(at, SigVocabulary.LOOKS);
            if (tokens.isWord(at) && !named && !look && !isPlainRemark(scan, at)) {
                return NOT_MINE;
            }
            unknown |= named || look || tokens.isWord(at) && !SigVocabulary.hasMeaning(tokens.at(at).word());
            at++;
        }
        return unknown && tokens.is(at, ")") ? at + 1 : NOT_MINE;
    }

    /** {@code (water pill)}, {@code (blue tablets)}, {@code (prefilled syringe)}: what the drug comes as. */
    private static boolean namesTheUnit(SigPhraseScan scan, int i, boolean described) {
        if (described && scan.tokens.is(i, "pill", "tablet", "capsule")) {
            return true;
        }
        DoseUnit.Written unit = DoseUnit.of(scan.tokens.at(i).word());
        Dose dose = scan.last(Dose.class);
        boolean solid = unit != null && (unit.unit() == DoseUnit.TABLET || unit.unit() == DoseUnit.CAPSULE);
        return dose != null && (solid || scan.tokens.in(i, SigVocabulary.HOLDERS))
                && (!dose.unit().isCounted() || unit != null && unit.unit() == dose.unit());
    }

    /** {@code 3 tabs (2 pink + 1 white)}: what the count is made up of. */
    private static int partsOfTheCount(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        ExactAmount sum = ExactAmount.ZERO;
        int parts = 0;
        int at = i + 1;
        while (tokens.isNumber(at) && tokens.isWord(at + 1)
                && (tokens.in(at + 1, SigVocabulary.UNIT_ADJECTIVES) || isPlainRemark(scan, at + 1))) {
            sum = sum.plus(tokens.at(at).value());
            parts++;
            at = tokens.skip(at + 2, "tab", "tabs", "tablet", "tablets", "cap", "caps", "and", "+", "&", ",", "/");
        }
        Dose dose = scan.last() instanceof Dose last ? last : scan.hasOneDose() ? scan.last(Dose.class) : null;
        boolean counted = parts > 1 && tokens.is(at, ")") && dose != null && dose.isFixed()
                && dose.unit().isCounted() && dose.max().sameValue(sum);
        return counted ? at + 1 : NOT_MINE;
    }

    private static boolean isPlainRemark(SigPhraseScan scan, int i) {
        String word = scan.tokens.at(i).word();
        boolean remark = SigVocabulary.REMARKS.contains(word) || SigVocabulary.LINKING_WORDS.contains(word)
                || SigVocabulary.PREPOSITIONS.contains(word) || SigVocabulary.LOOKS.contains(word);
        boolean unknown = !SigVocabulary.hasMeaning(word) && word.length() > 1 && !SigVocabulary.isNearlyDosing(word)
                && !FrenchWords.isDosing(word);
        return (remark || unknown) && !DOSING_WORDS_IN_BRACKETS.contains(word)
                && !word.equals("awake") && !word.equals("waking") && scan.timings.wakingHours(i, true) < 0
                && scan.schedules.schedule(i) == null
                && scan.sites.route(i) == null && scan.sites.site(i) == null && scan.amounts.unit(i) == null;
    }
}
