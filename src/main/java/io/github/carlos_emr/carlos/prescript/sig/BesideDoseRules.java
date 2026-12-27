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

import static io.github.carlos_emr.carlos.prescript.sig.SigPhraseScan.NOT_MINE;

import io.github.carlos_emr.carlos.prescript.sig.PhraseRuleTable.Spec;
import io.github.carlos_emr.carlos.prescript.sig.ScanState.Mode;

import java.util.Set;

/**
 * Rules for what else the patient takes or checks: another drug, a glass of water, test strips, the blood pressure.
 * Its amounts and times are not those of the dose.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class BesideDoseRules {

    /** Words after {@code take with} that belong to a meal or a drink, not to another drug. */
    private static final Set<String> WITH_A_MEAL = Set.of("a", "the", "your", "full", "meals",
            "each", "every", "breakfast",
            "lunch", "supper", "dinner", "milk", "juice", "plenty", "or", "lots", "at");

    /** Words after {@code other} for what else the patient takes. Another tablet may be part of this dose. */
    private static final Set<String> OTHER_MEDICINES = Set.of("med", "meds", "medication", "medications", "medicine",
            "medicines", "drugs", "vitamins", "supplements", "prescriptions");

    private static final Set<String> GIVEN_WITH_WORDS = Set.of("in", "by", "via", "from", "using", "through", "with");
    private static final Set<String> TESTING_WORDS = Set.of("check", "test", "monitor", "measure");
    private static final Set<String> MONITORING_WORDS = Set.of("blood", "bloodwork", "lab", "labs", "lytes", "ecg",
            "ekg", "monitoring", "testing");
    private static final Set<String> TEST_SUPPLY_WORDS = Set.of("strip", "strips", "lancet", "lancets");

    static final Spec HYDRATION_SPEC = PhraseRuleTable.specWordsAnd("BesideDoseRules.hydration",
            BesideDoseRules::hydration, PhraseRuleTable.PUNCTUATION_ONLY, "and", "drink");
    static final Spec OTHER_INTAKE_SPEC = PhraseRuleTable.specWordsAnd("BesideDoseRules.otherIntake",
            BesideDoseRules::otherIntake, PhraseRuleTable.PUNCTUATION_ONLY,
            "and", "or", "any", "all", "the", "your", "other");
    static final Spec WITH_ANOTHER_PRODUCT_SPEC = PhraseRuleTable.specWordsAnd("BesideDoseRules.withAnotherProduct",
            BesideDoseRules::withAnotherProduct, PhraseRuleTable.PUNCTUATION_ONLY, "with", "alongside", "plus");
    static final Spec WITH_ANOTHER_DRUG_SPEC = PhraseRuleTable.specWords("BesideDoseRules.withAnotherDrug",
            BesideDoseRules::withAnotherDrug,
            PhraseRuleTable.union(SigVocabulary.METHODS, "on", "with", "alongside", "witnessed", "supervised",
                    "observed", "dose", "ingestion"));
    static final Spec GIVEN_WITH_SPEC = PhraseRuleTable.specWords("BesideDoseRules.givenWith",
            BesideDoseRules::givenWith, GIVEN_WITH_WORDS);
    static final Spec TESTING_SPEC = PhraseRuleTable.specWords("BesideDoseRules.testing",
            BesideDoseRules::testing, TESTING_WORDS);
    static final Spec SCHEDULED_CHECK_SPEC = PhraseRuleTable.specAny("BesideDoseRules.scheduledCheck",
            BesideDoseRules::scheduledCheck);
    static final Spec CHECKS_BESIDE_DOSE_SPEC = PhraseRuleTable.specWords("BesideDoseRules.checksBesideDose",
            BesideDoseRules::checksBesideDose, "with");
    static final Spec TEST_STRIPS_BESIDE_DRUG_SPEC = PhraseRuleTable.specWordsAnd(
            "BesideDoseRules.testStripsBesideDrug", BesideDoseRules::testStripsBesideDrug,
            PhraseRuleTable.NUMBER_AND_MEASUREMENT,
            PhraseRuleTable.union(AmountParser.RANGE_WORDS, TEST_SUPPLY_WORDS,
                    "blood", "glucose", "test", "ketone", "urine"));
    static final Spec MONITORING_SPEC = PhraseRuleTable.specWordsAnd("BesideDoseRules.monitoring",
            BesideDoseRules::monitoring, PhraseRuleTable.MEASUREMENT_ONLY, MONITORING_WORDS);

    private static final int LONGEST_LIST_OF_FOOD = 8;

    private BesideDoseRules() {
    }

    /** {@code using the syringe}, {@code in a prefilled pen}, {@code via spacer}: what the dose is given with. */
    static int givenWith(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!scan.hasStarted() || !tokens.in(i, GIVEN_WITH_WORDS)) {
            return NOT_MINE;
        }
        int at = tokens.skip(i + 1, "a", "an", "the", "your", "oral", "dosing", "measuring", "medicine", "same", "new");
        if (tokens.is(i, "from") && tokens.isNumber(at) && tokens.at(at).value().sameValue(ExactAmount.ONE)) {
            at++;                                                                  // "1 drop from 1 vial"
        }
        while (tokens.in(at, SigVocabulary.LOOKS)) {
            at++;
        }
        // "1 nebule with a vial of saline"
        boolean content = tokens.is(i, "with")
                && tokens.is(at, "vial", "vials", "ampoule", "ampoules", "tube", "bottle");
        if (!tokens.in(at, SigVocabulary.HOLDERS) || content || tokens.is(at + 1, "of")) {
            return NOT_MINE;
        }
        scan.openRemark();
        return at + 1;
    }

    /**
     * {@code with a 25 mg tab to equal 75 mg}, {@code with metformin 500 mg}, {@code + 37.5 mg cap = 112.5 mg}: another
     * product is taken with this one. Which of the two is prescribed here is checked with the product's strength.
     */
    static int withAnotherProduct(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean with = tokens.is(i, "with", "alongside");
        Dose dose = (with || tokens.is(i, "+", "plus")) && scan.hasOneDose() && !scan.isAfterThen()
                ? scan.last(Dose.class) : null;
        int at = tokens.skip(i + 1, "a", "the", "your", "another");
        boolean named = dose != null && tokens.isNumber(at + 1) && scan.isUnknownWord(at)
                && !SigVocabulary.isNearlyDosing(tokens.at(at).word());
        boolean scheduled = scan.isScheduled();
        DoseSumParser.Sum sum = dose == null ? null : scan.sums.withOther(dose, named ? at + 1 : at, scheduled);
        // "10 mg BID with 10 mg on Mon" is a second dose, and "1 tab + 25 mg" may be one
        boolean second = sum == null || !with && !sum.total() || scan.sites.site(sum.next()) != null
                || !sum.total() && scheduled && scan.schedules.schedule(sum.next()) != null;
        if (second) {
            return NOT_MINE;
        }
        if (sum.dose() == null) {
            scan.doubt(SigDoubt.TWO_DOSES, i);
        } else if (!named || sum.total()) {
            scan.replace(dose, sum.dose());
        }
        ScheduleParser.Period period = sum.total() && scheduled ? scan.schedules.period(sum.next()) : null;
        int name = tokens.skip(sum.next(), "of");                                  // "with 1000 mg acetaminophen"
        boolean behind = !named && !sum.total() && scan.isUnknownWord(name)
                && !SigVocabulary.isNearlyDosing(tokens.at(name).word());
        return period != null ? period.next() : behind ? name + 1 : sum.next();
    }

    /** {@code take with metformin}, {@code on top of your insulin}, {@code with the other 3 tablets}: another drug. */
    static int withAnotherDrug(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean onTop = tokens.is(i, "on") && tokens.is(i + 1, "top") && tokens.is(i + 2, "of");
        boolean withRest = tokens.is(i, "with", "alongside")
                && tokens.is(tokens.skip(i + 1, "the", "your", "all"), "other", "rest");
        boolean besides = scan.isScheduled() && (onTop || withRest);
        if (besides) {
            return scan.note(i);
        }
        if (tokens.is(i, "witnessed", "supervised", "observed")
                        && tokens.is(i + 1, "dose", "doses", "ingestion", "dosing")
                || tokens.is(i, "dose", "ingestion") && tokens.is(i + 1, "witnessed", "supervised", "observed")) {
            return scan.has(Schedule.class) ? scan.note(i) : NOT_MINE;
        }
        int beside = scan.isScheduled() && tokens.is(i, "with", "alongside") ? afterOtherDrug(scan, i + 1) : NOT_MINE;
        if (beside > 0) {
            return beside;
        }
        boolean other = tokens.in(i, SigVocabulary.METHODS) && tokens.is(i + 1, "with", "alongside")
                && !tokens.isEnd(i + 2)
                && !tokens.in(i + 2, SigVocabulary.REMARKS) && !tokens.isNumber(i + 2)
                && !tokens.in(i + 2, WITH_A_MEAL);
        return other ? scan.note(i) : NOT_MINE;
    }

    /** {@code with vitamin B6 25 mg}, {@code with metformin 500 mg BID} after the schedule of this drug. */
    private static int afterOtherDrug(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int name = tokens.skip(i, "the", "your", "a");
        boolean vitamin = tokens.is(name, "vitamin", "vit") && tokens.isWord(name + 1) && !tokens.isNumber(name + 1);
        boolean named = vitamin || scan.isUnknownWord(name) && !SigVocabulary.isNearlyDosing(tokens.at(name).word());
        AmountParser.Range amount = named ? scan.amounts.range(vitamin ? name + 2 : name + 1) : null;
        AmountParser.Unit unit = amount == null ? null : scan.amounts.unit(amount.next());
        if (unit == null || !unit.unit().isStrength()) {
            return NOT_MINE;
        }
        PhraseMatch<Schedule> often = scan.schedules.schedule(unit.next());
        return often == null ? unit.next() : often.next();
    }

    /**
     * The schedule in {@code drink 2 litres of water daily} belongs to the drink. Read the whole instruction
     * before a meal list can consume the verb. A direction to {@code mix in water and drink daily} has no
     * measured drink after the verb and keeps its schedule.
     */
    static int hydration(SigPhraseScan scan, int i) {
        int verb = scan.tokens.is(i, ",", "and", "&") ? i + 1 : i;
        if (!scan.tokens.is(verb, "drink")) {
            return NOT_MINE;
        }
        int end = scan.asides.measureOfDrink(verb + 1);
        if (end < 0) {
            return NOT_MINE;
        }
        PhraseMatch<Schedule> often = scan.schedules.single(end);
        return often == null ? end : often.next();
    }

    /**
     * {@code before breakfast and other medications}, {@code before the first food, drink or other medication of the
     * day}, {@code other meds 4 h after}: what else is taken, at another time.
     */
    static int otherIntake(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(i, ",", "/", "and", "&", "or");
        int named = tokens.skip(at, "any", "all", "the", "your", "other");
        boolean other = tokens.is(named - 1, "other") && named > at;
        boolean listed = at > i && isAfterMealTime(tokens, i);
        boolean medicine = other
                && (tokens.in(named, OTHER_MEDICINES) || listed && tokens.is(named, "pills", "tablets"));
        boolean eaten = listed && (tokens.in(named, SigVocabulary.DRINKS)
                || tokens.is(named, "food", "drink", "drinks", "beverages"));
        if (!scan.hasStarted() || !medicine && !eaten) {
            return NOT_MINE;
        }
        scan.enter(Mode.REMARK);
        boolean day = tokens.is(named + 1, "of") && tokens.is(named + 2, "the") && tokens.is(named + 3, "day");
        return day ? named + 4 : named + 1;
    }

    /** Whether {@code before breakfast} or {@code with food} stands right before a position, or a list after it. */
    private static boolean isAfterMealTime(SigTokens tokens, int i) {
        for (int at = i - 1; at >= Math.max(tokens.clauseStart(i), i - LONGEST_LIST_OF_FOOD); at--) {
            if (tokens.is(at, "before", "after", "with", "ac")) {
                return true;
            }
        }
        return false;
    }

    /** {@code 1 strip to test blood glucose TID}: the schedule after it is the schedule of the strips. */
    static int testing(SigPhraseScan scan, int i) {
        int strip = scan.tokens.in(i, TESTING_WORDS) ? stripAwaitingSchedule(scan, i) : NOT_MINE;
        if (strip < 0) {
            return NOT_MINE;
        }
        // "1 strip each time" refers back to the test already described. A new monitoring instruction
        // after the comma cannot tell us when that earlier test is done.
        if (scan.tokens.is(i - 1, ",") && scan.tokens.is(strip + 1, "each") && scan.tokens.is(strip + 2, "time")) {
            return scan.note(i);
        }
        int next = i + 1;
        while (scan.tokens.at(next).kind() == SigToken.Kind.MEASUREMENT
                || scan.tokens.is(next, "your", "blood", "glucose", "sugar", "sugars", "bg", "ketones")) {
            next++;
        }
        scan.enter(Mode.REMARK);
        return next;
    }

    private static int stripAwaitingSchedule(SigPhraseScan scan, int i) {
        if (!scan.has(Dose.class) || scan.has(Schedule.class)) {
            return NOT_MINE;
        }
        for (int at = scan.tokens.clauseStart(i); at < i; at++) {
            if (isTestSupply(scan.tokens, at)) {
                return at;
            }
        }
        return NOT_MINE;
    }

    private static boolean isTestSupply(SigTokens tokens, int i) {
        return tokens.in(i, TEST_SUPPLY_WORDS);
    }

    /** {@code use test strips daily}, beside a drug: the strips are not the product. */
    static int testStripsBesideDrug(SigPhraseScan scan, int i) {
        boolean beside = scan.hasStarted() && !scan.product.is(ProductForm.Trait.TEST_SUPPLY);
        int next = beside ? afterTestStrips(scan, i) : NOT_MINE;
        if (next > 0) {
            scan.openNegatedNote();
        }
        return next;
    }

    /** The position after {@code 2 blood glucose test strips}, or {@link SigPhraseScan#NOT_MINE}. */
    static int afterTestStrips(SigPhraseScan scan, int i) {
        AmountParser.Range count = scan.amounts.range(i);
        int at = scan.tokens.skip(count == null ? i : count.next(), "blood", "glucose", "blood glucose", "blood sugar",
                "test", "ketone", "urine");
        return isTestSupply(scan.tokens, at) ? at + 1 : NOT_MINE;
    }

    /** {@code BID with glucose checks 4 times daily}: how often something is measured. */
    static int checksBesideDose(SigPhraseScan scan, int i) {
        int what = scan.tokens.skip(i + 1, "your", "regular", "home", "frequent");
        boolean checks = scan.hasStarted() && scan.tokens.is(i, "with")
                && scan.tokens.at(what).kind() == SigToken.Kind.MEASUREMENT
                && scan.tokens.is(what + 1, "check", "checks", "test", "tests", "testing", "monitoring", "readings",
                        "measurements");
        return checks ? scan.note(i) : NOT_MINE;
    }

    /** {@code ... x 7 days BP daily}, {@code BID, BP check weekly}: monitoring written after the direction. */
    static int monitoring(SigPhraseScan scan, int i) {
        boolean measured = scan.tokens.at(i).kind() == SigToken.Kind.MEASUREMENT
                || scan.tokens.in(i, MONITORING_WORDS);
        if (measured && scan.tokens.is(i - 1, "for") && scan.schedules.schedule(i + 1) == null
                && !scan.tokens.is(i + 1, "check", "checks", "test", "tests", "testing", "monitoring", "readings")) {
            return i + 1;                                                          // "for BP", "for blood clot"
        }
        boolean complete = scan.hasStarted() && !scan.product.is(ProductForm.Trait.TEST_SUPPLY)
                && scan.has(Schedule.class)
                && (scan.isAfterJoint() || scan.has(Course.class));
        return measured && (complete || scan.isAfterFrequencyOrLength()) ? scan.note(i) : NOT_MINE;
    }

    /**
     * {@code BID x 7 days, daily weights}, {@code with weekly INR}, {@code , weekly blister packs}: how often something
     * is checked or handed out, not how often it is taken.
     */
    static int scheduledCheck(SigPhraseScan scan, int i) {
        boolean after = scan.has(Schedule.class)
                && (scan.isAfterJoint() || scan.isAfterPreposition() || scan.has(Course.class));
        boolean beside = !scan.product.is(ProductForm.Trait.TEST_SUPPLY)
                && (after || !scan.hasStarted() && scan.isAfterJoint());
        PhraseMatch<Schedule> often = beside ? scan.schedules.schedule(i) : null;
        if (often == null) {
            return NOT_MINE;
        }
        boolean packed = scan.tokens.in(often.next(), SigVocabulary.PACKING_WORDS)
                && scan.supplies.dispensed(often.next()) == null;
        boolean checked = scan.tokens.is(often.next(), "pregnancy", "urine", "dressing", "dressings", "visit", "visits",
                "counselling", "counseling", "assessment", "assessments");
        return packed || checked || scan.notes.isMeasured(i) ? scan.note(often.next() - 1) : NOT_MINE;
    }
}
