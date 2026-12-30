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

import java.util.Set;

/**
 * Rules for what a direction tells the pharmacy: the count to hand out, refills, packing and the total of a course.
 *
 * <p>A count for the pharmacy is compared with the calculated quantity and never multiplied.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or
 * {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class PharmacyRules {

    private static final int NOT_MINE = SigPhraseScan.NOT_MINE;

    private static final Set<String> REGISTRATION_CODES = Set.of("lu", "din", "tel", "phone", "fax");
    private static final Set<String> REGISTRATION_WORDS = PhraseRuleTable.union(SigVocabulary.REFILLS, REGISTRATION_CODES,
            "repeat", "r", "code");
    private static final Set<String> GIVE_WORDS = Set.of("give", "provide", "prescribe");

    static final Spec PACKAGE_LABEL_SPEC = PhraseRuleTable.specOn("PharmacyRules.packageLabel",
            PharmacyRules::packageLabel, SigToken.Kind.NUMBER);
    static final Spec RENEWAL_SPEC = PhraseRuleTable.specWords("PharmacyRules.renewal",
            PharmacyRules::renewal, "at");
    static final Spec REGISTRATION_NUMBER_SPEC = PhraseRuleTable.specWords("PharmacyRules.registrationNumber",
            PharmacyRules::registrationNumber, REGISTRATION_WORDS);
    static final Spec TOTAL_COUNT_SPEC = PhraseRuleTable.specWordsAnd("PharmacyRules.totalCount",
            PharmacyRules::totalCount, PhraseRuleTable.PUNCT_COMP_NUMBER,
            PhraseRuleTable.union(AmountParser.RANGE_WORDS, "for", "total"));
    static final Spec DISPENSED_SPEC = PhraseRuleTable.specAny("PharmacyRules.dispensed", PharmacyRules::dispensed);
    static final Spec CONTAINERS_AT_THE_END_SPEC = PhraseRuleTable.specWordsAnd("PharmacyRules.containersAtTheEnd",
            PharmacyRules::containersAtTheEnd, PhraseRuleTable.NUMBER_ONLY,
            PhraseRuleTable.union(AmountParser.RANGE_WORDS, "x"));
    static final Spec AMOUNT_AT_THE_END_SPEC = PhraseRuleTable.specWordsAnd("PharmacyRules.amountAtTheEnd",
            PharmacyRules::amountAtTheEnd, PhraseRuleTable.NUMBER_ONLY,
            PhraseRuleTable.union(AmountParser.RANGE_WORDS, GIVE_WORDS, "x"));
    static final Spec AMOUNT_ONLY_SPEC = PhraseRuleTable.specWordsAnd("PharmacyRules.amountOnly",
            PharmacyRules::amountOnly, PhraseRuleTable.NUMBER_ONLY,
            PhraseRuleTable.union(AmountParser.RANGE_WORDS, "only"));
    static final Spec PACKING_SPEC = PhraseRuleTable.specWords("PharmacyRules.packing",
            PharmacyRules::packing, SigVocabulary.PACKING_WORDS);

    /** Words before a number that is the name of something: {@code Rx #445566}, {@code Step #2}. */
    private static final Set<String> NUMBERED = Set.of("rx", "script", "prescription", "order", "file", "lot", "batch",
            "eap", "id", "ref", "reference", "authorization", "approval", "claim", "case", "ext", "extension", "step",
            "line", "room", "at", "pharmacy", "cassette", "pump", "clinic", "ward", "bed", "port", "lumen");

    /** Things that are numbered one after the other: {@code dose #2}, {@code patch #1}, but not {@code 1 patch #30}. */
    private static final Set<String> ONE_OF_SEVERAL = Set.of("dose", "injection", "needle", "infusion", "shot",
            "vaccine", "treatment", "session", "cycle", "patch", "bottle", "inhaler", "vial", "pen", "box", "tube");

    /** More than anyone hands out at once. After {@code #} it is a number of something else. */
    private static final ExactAmount MOST_HANDED_OUT = ExactAmount.of(10_000);

    /** Beside a dose with its schedule, an amount for at least this many days is not that of one day. */
    private static final ExactAmount LEAST_HANDED_OUT = ExactAmount.of(10);
    /** More tablets, strips or patches than one dose. */
    private static final ExactAmount MOST_AT_ONCE = ExactAmount.of(20);
    /** So many times the dose is no other dose. */
    private static final int MOST_DOSES_AT_ONCE = 3;
    /** The smallest tube that nobody uses up at once. */
    private static final ExactAmount LEAST_GRAMS = ExactAmount.of(15);
    /** The smallest bottle that is not one dose. */
    private static final ExactAmount LEAST_MILLILITRES = ExactAmount.of(100);
    private static final Set<String> ON_THE_SKIN = Set.of("apply", "rub", "massage", "spread", "dab");
    /** Where a second inhaler is kept. */
    private static final Set<String> KEPT_AT = Set.of("home", "school", "preschool", "daycare", "work", "office", "camp",
            "car", "purse", "bag", "travel", "backup", "spare", "mom", "mom's", "dad", "dad's", "each");
    /** A later step rarely takes more than three times the dose before it. */
    private static final int MOST_TIMES_THE_DOSE = 3;
    /** More places than containers are shared out to. */
    private static final int MOST_PLACES = 4;

    private PharmacyRules() {
    }

    /**
     * {@code mitte 30}, {@code #30}, {@code dispense 90 days supply}, {@code dispense weekly for 4 weeks}, but not the
     * number in {@code Tylenol #3}.
     */
    static int dispensed(SigPhraseScan scan, int i) {
        if (scan.tokens.is(i, "#") && scan.last() instanceof SigPhrase.Method && !scan.has(Dose.class)) {
            PhraseMatch<Dose> dose = scan.doses.dose(i + 1);                       // "Take #2 tabs BID"
            if (dose != null && scan.schedules.schedule(dose.next()) != null) {
                return i + 1;
            }
        }
        if (isNumberOfSomethingElse(scan, i)) {
            if (scan.hasStarted()) {
                scan.openNegatedNote();
            } else {
                scan.enter(Mode.OPENING);                                          // "Rx #445566 Take 1 tab BID"
            }
            return scan.tokens.is(i + 2, "of", "/") && scan.tokens.isNumber(i + 3) ? i + 4 : i + 2;   // "dose #1 of 3"
        }
        int supply = scan.supplies.afterFillWord(i);
        int containers = scan.supplies.containers(i);
        int parts = scan.supplies.afterParts(i, scan.has(Schedule.class));
        boolean onlyLength = scan.hasStarted() && !scan.has(Course.class) && !scan.hasSteps();
        boolean scheduledMitte = onlyLength && scan.tokens.is(i, "mitte") && scan.isScheduled();
        PhraseMatch<Course> length = parts > 0 ? scan.courses.course(parts, false)
                : supply < 0 ? null : scan.courses.supplied(containers > 0 ? containers : supply, scheduledMitte);
        if (length != null && onlyLength) {
            return scan.dosing(length);
        }
        if (length != null) {
            // A bottle of drops lasts as long as it lasts, and "renew x 1 year" is about later supplies.
            boolean one = scan.hasStarted() && !scan.tokens.is(i, "renew")
                    && (containers < 0 || scan.product.is(ProductForm.Trait.ORAL_SOLID));
            int all = one ? CourseRules.lengthOfSupply(scan, length) : NOT_MINE;
            if (all > 0) {
                scan.openNegatedNote();
                return all;
            }
            if (one) {
                scan.add(new SigPhrase.Supply(length.phrase()));
            }
            scan.openNegatedNote();
            return length.next();
        }
        if (parts > 0 || scan.supplies.isPart(i)) {
            scan.openNegatedNote();
            return Math.max(parts, supply);
        }
        if (containers > 0) {
            return afterPlaces(scan.tokens, containers);
        }
        // Before refills a bare count can be the only dose ("q12h, 4 doses, 1 tab") or the course
        // ("1 cap QID, 7/7"). Infer an unlabelled supply only after a dose and its schedule.
        if (scan.tokens.isNumber(i) && (!scan.hasStarted() || scan.courses.shortForm(i) != null
                || !scan.has(Schedule.class) && !scan.has(SigPhrase.AsNeeded.class))) {
            return NOT_MINE;
        }
        int numbered = scan.tokens.at(i + 1).wholeValue();
        boolean name = scan.tokens.is(i, "#") && scan.isUnknownWord(i - 1) && numbered > 0 && numbered < 10;
        PhraseMatch<SigPhrase.Dispensed> count = name ? null : scan.supplies.dispensed(i);
        if (count == null) {
            return NOT_MINE;
        }
        if (count.phrase().amount().isAbove(MOST_HANDED_OUT)) {
            scan.doubt(SigDoubt.IMPLAUSIBLE_COUNT, i);
        }
        // "dispense 8 tablets for 5 days": the count is compared, so its length says nothing new
        PhraseMatch<Course> lasting = scan.tokens.is(count.next(), "for") && scan.has(Course.class)
                ? scan.courses.course(count.next(), false) : null;
        return scan.dosing(count.phrase(), lasting == null
                ? afterPlaces(scan.tokens, afterPurposeOfCount(scan, count.next())) : lasting.next());
    }

    /**
     * Reads containers at the end: {@code Apply BID x 7 days, 1 tube}, {@code 2 puffs QID prn. 2 inhalers, one for
     * school}. The directions do not say how much they hold, so they are neither a dose nor a count.
     */
    static int containersAtTheEnd(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean bracket = tokens.is(i - 1, "(");
        // "1 drop OU BID x 1 bottle", "2 puffs QID prn x 1 inhaler"
        boolean dosed = scan.last() instanceof Schedule || scan.last() instanceof SigPhrase.AsNeeded;
        boolean part = i > 1 && (bracket || dosed || tokens.is(i - 1, ",") || tokens.endsSentence(i - 1))
                && (scan.has(Schedule.class) || tokens.is(i - 2, "directed"));
        AmountParser.Range count = part ? scan.amounts.range(tokens.skip(i, "x")) : null;
        int container = count == null ? i : tokens.skip(count.next(), "small", "large", "extra", "spare", "new");
        if (count == null || !tokens.in(container, SigVocabulary.CONTAINERS)) {
            return NOT_MINE;
        }
        int end = tokens.skip(afterPlaces(tokens, scan.supplies.afterSize(container + 1)), "please");
        boolean ends = bracket ? tokens.is(end, ")")
                : tokens.isEnd(end) || tokens.endsSentence(end) || tokens.is(end, ",", "with");
        return ends ? tokens.skip(end, ")") : NOT_MINE;
    }

    /** {@code 2 inhalers please, one for home and one for school}: the position after the places. */
    private static int afterPlaces(SigTokens tokens, int i) {
        int start = tokens.skip(i, "please");
        int end = start;
        for (int k = 0; k < MOST_PLACES; k++) {
            int share = tokens.skip(end, ",", ":", "-", "(", "and", "&");
            int at = tokens.isNumber(share) ? share + 1 : share;
            if (!tokens.is(at, "for") || !tokens.in(at + 1, KEPT_AT)) {
                break;
            }
            end = tokens.skip(at + 2, "use", "house", "home", "place");
        }
        return end > start && tokens.is(start, "(") && tokens.is(end, ")") ? end + 1 : end;
    }

    /** {@code Mitte 8 (2 visits)}, {@code Disp 24 = 3 outbreaks}: what the count is meant for. */
    private static int afterPurposeOfCount(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean bracket = tokens.is(i, "(");
        String word = tokens.at(i + 2).word();
        boolean named = (bracket || tokens.is(i, "=")) && tokens.isNumber(i + 1) && tokens.isWord(i + 2)
                && scan.amounts.unit(i + 2) == null && !SigVocabulary.DAYS_IN.containsKey(word)
                && !SigVocabulary.HOUR_WORDS.contains(word) && scan.schedules.schedule(i + 1) == null
                && scan.schedules.period(i + 2) == null;
        int end = i + 3;
        if (!named || bracket != tokens.is(end, ")") || !bracket && !tokens.isEnd(end) && !tokens.endsSentence(end)) {
            return i;
        }
        return bracket ? end + 1 : end;
    }

    /**
     * Reads an amount at the end that is too large for one dose: {@code As directed, 30 tabs}, {@code apply BID, 30 g},
     * {@code Test BID. 100 strips}.
     */
    static int amountAtTheEnd(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (tokens.is(i - 1, "dose", "doses")) {
            return NOT_MINE;                                                       // "morning dose 15 mL"
        }
        int whole = amountForThePeriod(scan, i);
        if (whole > 0) {
            return whole;
        }
        boolean bracket = tokens.is(i - 1, "(");
        // "1 tab BID x 60 tabs", "1 tab q6h prn 20 tabs"
        boolean dosed = scan.last() instanceof Schedule || scan.last() instanceof SigPhrase.AsNeeded;
        boolean part = i > 0 && (bracket || dosed || tokens.is(i - 1, ",") || tokens.endsSentence(i - 1));
        // A preceding sentence of advice cannot turn the first dose ("250 mL, QD") into a package.
        boolean separate = tokens.endsSentence(i - 1) && !scan.hasStarted() && !scan.has(Schedule.class)
                && !scan.product.is(ProductForm.Trait.TOPICAL) && !scan.product.is(ProductForm.Trait.TEST_SUPPLY);
        boolean open = part && !separate && !scan.has(SigPhrase.Dispensed.class);
        PhraseMatch<SigPhrase.Dispensed> amount = open ? scan.supplies.amountInAll(dosed && tokens.is(i, "x") ? i + 1 : i) : null;
        if (amount == null && open && scan.has(Schedule.class) && tokens.in(i, GIVE_WORDS)) {
            amount = scan.supplies.amountToGive(i + 1);                            // "1 enema every 3 days. Give 12."
        }
        if (amount == null || bracket && !tokens.is(amount.next(), ")")) {
            return NOT_MINE;
        }
        int end = bracket ? amount.next() + 1 : amount.next();
        int aside = tokens.is(end, "(") ? RemarkRules.afterComplaint(scan, end + 1) : NOT_MINE;
        boolean ends = tokens.isEnd(end) || tokens.endsSentence(end) || tokens.is(end, ",")
                || aside > 0 && tokens.is(aside, ")")
                || scan.courses.course(end, false) != null;                       // "1 cap TID, 21 caps x 7 days"
        if (ends && isWhatADayTakes(scan, amount.phrase())) {
            scan.doubt(SigDoubt.NUMBER_UNCLEAR, i);                                // "15 mL QID, 60 mL"
            return amount.next();
        }
        return ends && isMoreThanADose(scan, amount.phrase(), false) ? scan.dosing(amount) : NOT_MINE;
    }

    /**
     * Reads an amount with its period behind a dose and a frequency: {@code 1 tab BID x 10 days. 20 tabs/10 days}. It is
     * what is handed out and is compared with the doses, never a second step.
     */
    private static int amountForThePeriod(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean bracket = tokens.is(i - 1, "(");
        boolean part = i > 0 && (bracket || tokens.is(i - 1, ",", ";", "-", ":") || tokens.endsSentence(i - 1));
        Dose dose = scan.last(Dose.class);
        Course length = scan.last(Course.class);
        PhraseMatch<SigPhrase.Dispensed> amount = part && dose != null && scan.has(Schedule.class)
                && !scan.has(SigPhrase.Dispensed.class) ? scan.supplies.amountInAll(i) : null;
        if (amount == null || amount.phrase().unit() != dose.unit()
                || !amount.phrase().amount().isAbove(dose.max().times(MOST_TIMES_THE_DOSE))) {
            return NOT_MINE;
        }
        int joint = tokens.skip(amount.next(), "/", "per", "in", "over", "=", "to", "last", "for", "x");
        PhraseMatch<Course> period = joint > amount.next() ? scan.courses.course(joint, true) : null;
        int end = period == null ? NOT_MINE : bracket ? tokens.skip(period.next(), ")") : period.next();
        boolean ends = period != null && (tokens.isEnd(end) || tokens.endsSentence(end - 1) || tokens.endsSentence(end)
                || tokens.is(end, ",", ";", "."));
        if (!ends || length != null && !length.days().sameValue(period.phrase().days())) {
            return NOT_MINE;
        }
        if (length != null) {
            return scan.dosing(amount.phrase(), end);
        }
        scan.add(amount.phrase());
        return scan.dosing(period.phrase(), end);
    }

    /** Whether an amount too small to be the supply is that of a day or some days: {@code 1 tab BID, 8 tabs}. */
    private static boolean isWhatADayTakes(SigPhraseScan scan, SigPhrase.Dispensed count) {
        Dose dose = scan.last(Dose.class);
        Schedule often = scan.last(Schedule.class);
        boolean one = dose != null && often != null && dose.unit() == count.unit() && scan.hasOneDose()
                && !scan.has(Course.class) && !isMoreThanADose(scan, count, false);
        if (!one) {
            return false;
        }
        ExactAmount daily = dose.max().times(often.times()).dividedBy(ExactAmount.of(often.days()));
        return !daily.isAbove(count.amount()) && !dose.max().times(MOST_DOSES_AT_ONCE).isAbove(count.amount());
    }

    /** {@code 1 tab q6h prn pain, 10 tabs only}, {@code only 10 tabs}: the prescriber limits what is handed out. */
    static int amountOnly(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean open = scan.has(Schedule.class) && !scan.has(SigPhrase.Dispensed.class) && !tokens.isNumber(i - 2);
        boolean first = tokens.is(i, "only");
        PhraseMatch<SigPhrase.Dispensed> amount = open ? scan.supplies.amountInAll(first ? i + 1 : i) : null;
        if (amount == null || !first && !tokens.is(amount.next(), "only")) {
            return NOT_MINE;
        }
        int end = first ? amount.next() : amount.next() + 1;
        boolean ends = tokens.isEnd(end) || tokens.endsSentence(end) || tokens.is(end, ")");
        return ends && isMoreThanADose(scan, amount.phrase(), true)
                ? scan.dosing(new PhraseMatch<>(amount.phrase(), end)) : NOT_MINE;
    }

    /**
     * Whether an amount is too large for a dose and for the doses of one day, which {@code 10 mL TID, 30 mL} may name.
     *
     * @param limited boolean whether the text says that it is all there is: {@code 5 tabs only}
     */
    private static boolean isMoreThanADose(SigPhraseScan scan, SigPhrase.Dispensed count, boolean limited) {
        Dose dose = scan.last(Dose.class);
        Schedule often = scan.last(Schedule.class);
        if (dose != null && dose.unit() == DoseUnit.DROP && count.unit() == DoseUnit.MILLILITRE) {
            return true;                                                           // "1 drop OU QHS x 2.5 mL": the bottle
        }
        boolean sameThings = dose != null && (dose.unit() == count.unit() || count.unit() == DoseUnit.UNSTATED);
        if (sameThings && often != null && scan.hasOneDose()) {
            ExactAmount daily = dose.max().times(often.times()).dividedBy(ExactAmount.of(often.days()));
            return (limited || !LEAST_HANDED_OUT.isAbove(count.amount())) && count.amount().isAbove(daily)
                    && count.amount().isAbove(dose.max());
        }
        SigPhrase.Method method = scan.last(SigPhrase.Method.class);
        return switch (count.unit()) {
            case GRAM -> !LEAST_GRAMS.isAbove(count.amount()) && (scan.product.is(ProductForm.Trait.TOPICAL)
                    || method != null && ON_THE_SKIN.contains(method.verb()));
            case MILLILITRE -> !LEAST_MILLILITRES.isAbove(count.amount())
                    || !LEAST_GRAMS.isAbove(count.amount()) && scan.product.is(ProductForm.Trait.TOPICAL);
            default -> count.amount().isAbove(MOST_AT_ONCE);
        };
    }

    /**
     * {@code Rx #445566}, {@code Step #2}, {@code Call the pharmacy at #555-1234}: the sentence says nothing about the
     * dose, or the word before the sign has numbers of its own. {@code For sleep #30} is still a count of tablets.
     */
    private static boolean isNumberOfSomethingElse(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.is(i, "#") || !tokens.isNumber(i + 1)) {
            return false;
        }
        if (tokens.is(i - 1, "(") && scan.isUnknownWord(i - 2) && !scan.hasStarted()) {
            return true;                                                           // "see the handout (#2)"
        }
        int start = tokens.clauseStart(i);
        boolean sentenceOfRemarks = tokens.isWord(i - 1) && !scan.isUnknownWord(i - 1)
                && !tokens.is(start, "for") && !tokens.in(start, SigVocabulary.METHODS)
                && (scan.last() == null || scan.last() instanceof SigPhrase.Joint joint && joint.link() == Link.STOP);
        return sentenceOfRemarks || tokens.in(i - 1, NUMBERED)
                || tokens.in(i - 1, ONE_OF_SEVERAL) && !tokens.isNumber(i - 2)
                || tokens.at(i + 1).value().isAbove(MOST_HANDED_OUT);
    }

    /**
     * {@code LU 254}, {@code DIN 02242471}, {@code repeats: 2}: a number that identifies
     * something, or for the pharmacy.
     */
    static int registrationNumber(SigPhraseScan scan, int i) {
        boolean repeats = scan.tokens.in(i, SigVocabulary.REFILLS)
                || scan.tokens.is(i, "repeat", "r") && scan.tokens.is(i + 1, ":")
                || (scan.isAfterJoint() || scan.last() instanceof Course) && scan.tokens.is(i, "r")
                && scan.tokens.is(i + 1, "x");
        boolean none = repeats && scan.tokens.is(i - 1, "no", "not", "zero");      // "no refills x 30 days"
        boolean name = repeats || scan.tokens.in(i, REGISTRATION_CODES)
                || scan.tokens.is(i, "code") && scan.tokens.is(i + 1, ":");
        int number = name ? scan.tokens.skip(i + 1, "code", ":", "#", "number", "no", ".", "=", "x") : i;
        if (!name || none || !scan.tokens.isNumber(number)) {
            return NOT_MINE;
        }
        scan.openNegatedNote();
        return number + 1;
    }

    /** A bottle label may precede a distinct measured dose. Never turn package capacity into a dose. */
    static int packageLabel(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (scan.hasStarted() || !tokens.is(i - 2, "flacon", "bottle") || !tokens.is(i - 1, "of")
                || !tokens.isNumber(i) || tokens.at(i).value().isZero() || tokens.isNumber(i - 3)) {
            return NOT_MINE;
        }
        DoseUnit.Written size = DoseUnit.of(tokens.at(i + 1).word());
        int at = tokens.skip(i + 2, ",", "take", "give");
        PhraseMatch<Dose> dose = scan.doses.dose(at);
        if (size == null || size.unit() != DoseUnit.MILLILITRE || size.scale() != 1) {
            return NOT_MINE;
        }
        if (dose == null || dose.phrase().unit() != DoseUnit.MILLILITRE) {
            scan.doubt(SigDoubt.UNCONFIRMED_AMOUNT, i - 2, i + 2);
        }
        return i + 2;
    }

    /** Only a terminal refill count on a scheduled month-long course describes a later fill. */
    static int renewal(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        if (!tokens.isFrench() || !tokens.is(i, "at") || !tokens.is(i + 1, "renew") || !scan.hasStarted()) {
            return NOT_MINE;
        }
        Course course = scan.last(Course.class);
        boolean scheduled = course != null && course.unitDays() == 30 && !scan.hasSteps()
                && scan.has(Schedule.class) && !scan.has(SigPhrase.AsNeeded.class) && !scan.isConditional();
        if (scheduled && tokens.isNumber(i + 2) && tokens.at(i + 2).wholeValue() > 0 && tokens.is(i + 3, "times")
                && (tokens.isEnd(i + 4) || tokens.endsSentence(i + 4))) {
            return i + 4;
        }
        int next = tokens.is(i + 2, "in") && tokens.isNumber(i + 3)
                && tokens.in(i + 4, SigVocabulary.DAYS_IN.keySet()) ? i + 5 : i + 2;
        scan.doubt(SigDoubt.BOUNDARY_WORDS, i, next);
        return next;
    }

    /** {@code dispense weekly}, {@code blister pack}: words for the pharmacy. */
    static int packing(SigPhraseScan scan, int i) {
        if (!scan.tokens.in(i, SigVocabulary.PACKING_WORDS)) {
            return NOT_MINE;
        }
        if (scan.tokens.is(i, "blister", "bubble", "compliance", "dosette", "dossette")) {
            int next = scan.tokens.skip(i + 1, "pack", "packs", "packaging");
            if (scan.schedules.schedule(next) != null || scan.courses.course(next, false) != null) {
                return next;                                                       // "1 tab in blister pack BID x 7 days"
            }
        }
        scan.openNegatedNote();
        return i + 1;
    }

    /**
     * {@code (2 tabs total)}, {@code , 28 tabs in total}, {@code for a total of 28 tabs} and, after the
     * length, {@code (14 tabs)} or {@code = 14 tabs}: the dose said again, or the count for the pharmacy,
     * which is compared with the course.
     */
    static int totalCount(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean bracket = tokens.is(i, "(");
        int start = bracket || tokens.is(i, ",") ? i + 1 : i;
        int number = scan.mode() == Mode.NOTE && !bracket ? start : afterTotalWords(tokens, start);
        AmountParser.Range count = scan.hasStarted() && !scan.isAfterThen() ? scan.amounts.range(number) : null;
        AmountParser.Unit unit = count == null ? null : scan.amounts.unit(count.next());
        boolean afterLength = scan.lastBeforeJoint() instanceof Course;
        if (count != null && afterLength && tokens.in(count.next(), SigVocabulary.CONTAINERS)) {
            // "x 7 days (1 box)" cannot be compared
            return afterPlaces(tokens, count.next() + 1);
        }
        if (count == null || unit != null && !unit.unit().isCounted() && unit.unit() != DoseUnit.MILLILITRE) {
            return NOT_MINE;
        }
        int next = unit == null ? count.next() : unit.next();
        int tail = tokens.is(next, "in") ? next + 1 : next;
        boolean named = unit != null && (tokens.is(tail, "total") || tokens.is(next, "altogether"))
                && start > i && number == start;
        next = named ? tail + 1 : next;
        boolean ends = bracket
                ? tokens.is(next, ")") : tokens.isEnd(next) || tokens.endsSentence(next) || tokens.is(next, ",", ")");
        boolean equals = tokens.is(start, "=");
        boolean introduced = number > start && (afterLength || !equals && scan.has(Schedule.class))
                && (ends || unit != null && scan.schedules.schedule(next) == null
                        && scan.schedules.period(next) == null);
        boolean plain = number == start && afterLength && ends && (bracket || unit != null);
        if (!named && !introduced && !plain) {
            return NOT_MINE;
        }
        boolean again = unit != null && isLastDose(scan, count, unit);
        if (again && named && !bracket && !afterLength && scan.last() instanceof Site) {
            return NOT_MINE;                                                       // "1 drop each eye, 2 drops total"
        }
        if (equals || plain && !named || !again) {
            scan.add(SupplyParser.counted(count, unit).besideAStep());
        }
        return bracket && tokens.is(next, ")") ? next + 1 : next;
    }

    /** {@code for a total of}, {@code total:}, {@code =}: the position after them. */
    private static int afterTotalWords(SigTokens tokens, int i) {
        int at = tokens.skip(i, "for", "a", "=");
        if (tokens.is(at, "total")) {
            return tokens.skip(at + 1, "of", ":", "=", "quantity", "supply", "is", "#");
        }
        return tokens.is(i, "=") ? i + 1 : i;
    }

    /** Whether a count is the last dose at all its places together. */
    private static boolean isLastDose(SigPhraseScan scan, AmountParser.Range count, AmountParser.Unit unit) {
        Dose dose = null;
        int places = 1;
        for (SigPhrase phrase : scan.phrases()) {
            if (phrase instanceof Dose read) {
                dose = read;
                places = 1;
            } else if (phrase instanceof Site site && site.places() != Site.UNKNOWN) {
                places = site.places();
            }
        }
        return dose != null && dose.unit() == unit.unit() && dose.max().times(places).sameValue(count.max());
    }
}
