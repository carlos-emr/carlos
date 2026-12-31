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
import io.github.carlos_emr.carlos.prescript.sig.SigPhrase.Link;
import io.github.carlos_emr.carlos.prescript.sig.SigToken.Kind;

import java.util.List;
import java.util.Set;

/**
 * Rules for the amount that is taken at a time.
 *
 * <p>A number that no rule can use leaves a {@link SigDoubt}, and so does a word that could change the amount: nothing
 * in a dosing clause is passed over in silence.
 *
 * <p>Each rule looks at one position and answers the position after what it read, or {@link SigPhraseScan#NOT_MINE}.
 *
 * @since 2026-12-22
 */
final class DoseRules {

    /** {@code 1 tab of hafl BID} does not name a product. */
    private static final Set<String> PARTS = Set.of("half", "quarter");

    static final Spec COUNTS_AT_TIMES_SPEC = PhraseRuleTable.specOn("DoseRules.countsAtTimes",
            DoseRules::countsAtTimes, Kind.NUMBER);
    static final Spec ROUGH_AMOUNT_SPEC = PhraseRuleTable.specWordsAnd("DoseRules.roughAmount",
            DoseRules::roughAmount, PhraseRuleTable.NUMBER_ONLY,
            PhraseRuleTable.union(AmountParser.RANGE_WORDS, SigVocabulary.ROUGH_SIZES,
                    "ftu", "ftus", "fingertip", "fingertips"));
    static final Spec DOSE_AFTER_TIME_SPEC = PhraseRuleTable.specWordsAnd("DoseRules.doseAfterTime",
            DoseRules::doseAfterTime, PhraseRuleTable.NUMBER_AND_RATIO, AmountParser.RANGE_WORDS);
    static final Spec COUNT_BESIDE_STRENGTH_SPEC = PhraseRuleTable.specWordsAnd("DoseRules.countBesideStrength",
            DoseRules::countBesideStrength, PhraseRuleTable.NUMBER_AND_RATIO, AmountParser.RANGE_WORDS);
    static final Spec DOSE_SPEC = PhraseRuleTable.specAny("DoseRules.dose", DoseRules::dose);
    static final Spec PRODUCT_NAME_SPEC = PhraseRuleTable.specWords("DoseRules.productName",
            DoseRules::productName, "of", "vitamin", "vit");

    private DoseRules() {
    }

    /** {@code 1 in the morning 2 at bedtime}: a second amount right after a time of day, with a time of its own. */
    static int doseAfterTime(SigPhraseScan scan, int i) {
        boolean afterTime = scan.mode() == Mode.DOSING && scan.last() instanceof Schedule before && before.isMoments();
        PhraseMatch<Dose> dose = afterTime ? scan.doses.bareDose(i) : null;
        if (dose == null || scan.schedules.dayTimes.timesOfDay(dose.next()) == null) {
            return NOT_MINE;
        }
        scan.join(Link.AND);
        return scan.dosing(dose);
    }

    /**
     * {@code Take 1 am and 2 pm}, {@code 4 capsules, 2 am and 2 pm}: small numbers before {@code am} and {@code pm} are
     * counts, not times on the clock, where a dose is expected or when they add up to the dose just written.
     */
    static int countsAtTimes(SigPhraseScan scan, int i) {
        List<DoseParser.CountAtTime> counts = scan.doses.countsAtTimes(i);
        if (counts.isEmpty()) {
            return NOT_MINE;
        }
        Dose said = scan.last(Dose.class);
        Schedule often = scan.last() instanceof Schedule schedule ? schedule : null;
        ExactAmount sum = counts.stream().map(DoseParser.CountAtTime::count)
                .reduce(ExactAmount.ZERO, ExactAmount::plus);
        if (isAmountAtTimes(said, scan.lastBeforeJoint(), counts)) {
            // "500 mg BID (1 am, 1 pm)": one unit has to hold the 500 mg
            ExactAmount count = counts.getFirst().count();
            scan.replace(said, Dose.of(count, count, DoseUnit.UNSTATED, false)
                    .withStrength(said.max(), said.unit(), Dose.Scope.TOTAL));
            return counts.getLast().time().next();
        }
        boolean restated = said != null && said.unit().isCounted()
                && sum.sameValue(often != null && often.isDailyRate() ? said.max().times(often.times()) : said.max());
        if (!restated && !scan.isDoseExpectedAt(i) && scan.hasStarted()) {
            return NOT_MINE;
        }
        if (restated && scan.lastBeforeJoint() instanceof Dose) {
            scan.dropLast();
        }
        for (DoseParser.CountAtTime each : counts) {
            if (each != counts.getFirst()) {
                scan.join(Link.AND);
            }
            scan.add(Dose.of(each.count(), each.count(), restated ? said.unit() : DoseUnit.UNSTATED, false));
            scan.add(each.time().phrase());
        }
        scan.enter(Mode.DOSING);
        return counts.getLast().time().next();
    }

    private static boolean isAmountAtTimes(Dose said, SigPhrase before, List<DoseParser.CountAtTime> counts) {
        return said != null && said.unit().isStrength() && said.isFixed() && said.strength() == null
                && before instanceof Schedule often && often.isDailyRate() && often.times() == counts.size()
                && counts.stream().allMatch(each -> each.count().sameValue(counts.getFirst().count()));
    }

    /**
     * {@code thin layer}, {@code pea-sized amount}, {@code 2 fingertip units}: no measure.
     * {@code 30 g (thin layer BID)} makes the weight the size of the tube.
     */
    static int roughAmount(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        AmountParser.Range count = scan.amounts.range(i);
        int finger = count == null ? i : count.next();
        int ends = tokens.is(finger, "ftu", "ftus") ? finger + 1
                : tokens.is(finger, "fingertip", "fingertips") ? tokens.skip(finger + 1, "unit", "units", "amount") : i;
        if (ends > i) {                                                            // "2 fingertip units (1 g)"
            return besideRoughAmount(scan, i, ends);
        }
        int size = tokens.is(i, "a") ? i + 1 : i;
        int amount = tokens.skip(size + 1, "-", "size", "sized");
        if (!tokens.in(size, SigVocabulary.ROUGH_SIZES) || !tokens.in(amount, SigVocabulary.ROUGH_AMOUNTS)) {
            return NOT_MINE;
        }
        return besideRoughAmount(scan, i, amount + 1);
    }

    private static int besideRoughAmount(SigPhraseScan scan, int i, int next) {
        if (scan.tokens.is(i - 1, "(") && scan.lastBeforeJoint() instanceof Dose
                && scan.schedules.schedule(next) != null) {
            scan.doubt(SigDoubt.PACKAGE_SIZE, i);
        }
        scan.enter(Mode.REMARK);
        return next;
    }

    /**
     * {@code 500 mg 2 po tid}, {@code 500 mg po 2 tid}, {@code 500 mg, 2 daily}: a number between an amount of drug
     * and its schedule counts the tablets.
     */
    static int countBesideStrength(SigPhraseScan scan, int i) {
        Dose drug = scan.mode() == Mode.DOSING || scan.isAfterComma() ? scan.untimedDose() : null;
        PhraseMatch<Dose> count = drug != null && drug.unit().isStrength() && drug.strength() == null
                ? scan.doses.bareDose(i) : null;
        if (count == null) {
            return NOT_MINE;
        }
        PhraseMatch<SigPhrase.Route> route = scan.sites.route(count.next());
        int at = route == null ? count.next() : route.next();
        // "60 mcg, 2 weekly": two of them each week, or one every two weeks.
        boolean interval = scan.tokens.is(at, "weekly", "monthly") && !count.phrase().max().sameValue(ExactAmount.ONE);
        if (interval || scan.schedules.schedule(at) == null) {
            return NOT_MINE;
        }
        // "500 mg two per day" is 500 mg twice. "500 mg, 2 daily" is that too or 500 mg in two tablets, so it is
        // counted only when a tablet holds 500 mg.
        boolean times = scan.tokens.is(at, "per", "a", "an", "/", "daily")
                || scan.tokens.is(at, "every", "each")
                && (scan.tokens.is(at + 1, "1") || SigVocabulary.DAYS_IN.containsKey(scan.tokens.at(at + 1).word()));
        boolean each = times || !count.phrase().isFixed();                         // "5 mg, 1-2 at bedtime"
        scan.replace(drug, count.phrase().withStrength(drug.max(), drug.unit(),
                each ? Dose.Scope.EACH : Dose.Scope.UNSAID));
        scan.enter(Mode.DOSING);
        return count.next();
    }

    /** {@code 1-2 tabs}, and {@code 1} where a dose is expected. */
    static int dose(SigPhraseScan scan, int i) {
        if (scan.tokens.isNumber(i) && scan.tokens.is(i + 1, "%") && scan.tokens.is(i + 2, "of")) {
            PhraseMatch<Dose> ofDose = scan.doses.dose(i + 3);
            if (ofDose != null) {
                ExactAmount pct = scan.tokens.at(i).value();
                if (!pct.isZero() && !pct.isAbove(ExactAmount.of(100)) && ofDose.phrase().isFixed()
                        && ofDose.phrase().unit().isCounted()) {
                    ExactAmount scaled = ofDose.phrase().max().times(pct).dividedBy(ExactAmount.of(100));
                    scan.endThen();
                    return scan.dosing(Dose.of(scaled, scaled, ofDose.phrase().unit(), false), ofDose.next());
                }
                scan.doubt(SigDoubt.NUMBER_UNCLEAR, i);
                return ofDose.next();
            }
        }
        // A numbered final day can omit the count unit only when the preceding course supplies it.
        if (scan.isAfterThen() && scan.tokens.is(i - 1, "then") && scan.hasOneDose()
                && scan.lastBeforeJoint() instanceof Course previous && previous.counted() == Course.Counted.TIME
                && scan.tokens.isNumber(i) && scan.tokens.is(i + 1, "on") && scan.tokens.is(i + 2, "day")
                && scan.tokens.isNumber(i + 3) && (scan.tokens.isEnd(i + 4) || scan.tokens.endsSentence(i + 4))
                && previous.days().wholeValue() > 0
                && scan.tokens.at(i + 3).value().wholeValue() == previous.days().wholeValue() + 1) {
            Dose prior = scan.last(Dose.class);
            ExactAmount amount = scan.tokens.at(i).value();
            Schedule schedule = scan.last(Schedule.class);
            if (schedule != null && schedule.isOnceADay() && prior.strength() == null
                    && (prior.unit() == DoseUnit.TABLET || prior.unit() == DoseUnit.CAPSULE) && amount.wholeValue() > 0) {
                scan.endThen();
                return scan.dosing(Dose.of(amount, amount, prior.unit(), false), i + 1);
            }
        }
        Dose counted = scan.isAfterThen() ? null : scan.last(Dose.class);
        PhraseMatch<Dose> dose = counted != null && counted.unit().isCounted() && counted.strength() == null
                ? scan.doses.strengths(i) : null;                                  // "2 puffs BID, 160 mcg / 4.5 mcg"
        dose = dose == null ? scan.doses.dose(i) : dose;
        if (dose == null && (scan.isDoseExpectedAt(i) || scan.isIn(Mode.OPENING, Mode.CONTINUING))) {
            dose = scan.doses.bareDose(i);
            dose = dose == null && !scan.hasStarted() ? scan.doses.unitBeforeCount(i) : dose;
        }
        if (dose == null || dose.next() == i + 1 && scan.tokens.in(i + 1, SigVocabulary.OTHER_MEASURES)) {
            return NOT_MINE;
        }
        if (dose.phrase().unit() == DoseUnit.UNSTATED && scan.tokens.is(i - 1, "for") && !scan.hasStarted()
                && !isScheduledForALength(scan, dose.next())) {
            scan.doubt(SigDoubt.UNREAD_NUMBER, i);                                 // "for 10 twice daily"
        }
        DoseUnit unit = dose.phrase().unit();
        if (scan.isOfLiquid() && (unit == DoseUnit.TABLET || unit == DoseUnit.CAPSULE)) {
            scan.doubt(SigDoubt.UNIT_OF_ANOTHER_FORM, i);                          // "250 mg/5 mL PO 1/2 tablet"
        }
        boolean restated = scan.isRestating() && !scan.isAfterThen() && scan.lastBeforeJoint() instanceof Course
                && (scan.last() instanceof Course || scan.isAfterComma());
        if (restated) {                                                            // "BID (3-day course 1 tab BID)"
            scan.dropJoint();
            scan.join(SigPhrase.Link.BRACKET);
        }
        scan.endThen();
        return scan.dosing(dose);
    }

    /** {@code for one twice daily x 7 days}: the number after {@code for} is no length, because that is written. */
    private static boolean isScheduledForALength(SigPhraseScan scan, int i) {
        PhraseMatch<Schedule> often = scan.schedules.schedule(i);
        return often != null && scan.courses.course(often.next(), false) != null;
    }

    /** {@code vitamin D3}, and the word after {@code 1 tab of}, whatever name the direction uses for the product. */
    static int productName(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean of = tokens.is(i, "of") && scan.last() instanceof Dose dose && dose.unit().isCounted();
        int at = of ? i + 1 : i;
        int next = at + 1;
        if (tokens.is(at, "vitamin", "vit") && isVitaminLetter(tokens.at(at + 1).word())) {
            boolean number = tokens.at(at + 1).word().length() == 1 && tokens.isNumber(at + 2)
                    && tokens.isNumber(at + 3);
            next = number ? at + 3 : at + 2;                                       // "vitamin D 3 1000 units"
        } else if (!of || !scan.isUnknownWord(at) || SigVocabulary.isNearlyDosing(tokens.at(at).word())
                || Spelling.isNearly(tokens.at(at).word(), PARTS)) {
            return NOT_MINE;
        }
        next = tokens.is(next, "#") && tokens.isNumber(next + 1) ? next + 2 : next;
        if (scan.isDoseExpectedAt(i)) {
            scan.expectDoseAt(next);
        }
        return next;
    }

    /** {@code D}, {@code d3}, {@code b12}. */
    private static boolean isVitaminLetter(String word) {
        return !word.isEmpty() && word.charAt(0) >= 'a' && word.charAt(0) <= 'k'
                && word.chars().skip(1).allMatch(c -> c >= '0' && c <= '9');
    }
}
