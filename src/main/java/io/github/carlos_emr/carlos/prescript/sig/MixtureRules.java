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

import java.util.Set;

/**
 * The rule for what a dose is mixed with: {@code 1 sachet in 125 mL}, {@code 17 g in 250 mL of water},
 * {@code reconstitute with 5 mL}.
 *
 * <p>The volume is no dose, except in {@code 500 mg in 10 mL} of a liquid, where the two say the same.
 *
 * @since 2026-12-22
 */
final class MixtureRules {

    private static final int NOT_MINE = SigPhraseScan.NOT_MINE;

    /** Words that say a drug is mixed with something. */
    private static final Set<String> MIXING = Set.of("dissolve", "dissolved", "mix", "mixed", "dilute", "diluted",
            "reconstitute", "reconstituted", "stir", "stirred");
    static final Spec DILUENT_SPEC = PhraseRuleTable.specWords("MixtureRules.diluent",
            MixtureRules::diluent, PhraseRuleTable.union(MIXING, "in", "into", "with", "to"));
    private static final String[] INFUSIONS = {"iv", "ns", "d5w", "normal", "saline", "dextrose", "sterile"};
    private static final String[] INTO_THE_BODY = {"iv", "im", "sc"};

    /** One dose of a liquid drug is smaller than this many millilitres; more is a drink or an infusion. */
    private static final ExactAmount LEAST_DRINK = ExactAmount.of(50);
    /** Names of food have at most this many words: {@code apple sauce}. */
    private static final int LONGEST_NAME = 2;

    /**
     * A volume.
     *
     * @param most  ExactAmount the volume, or the larger limit of a range
     * @param named boolean whether a drink or an infusion follows, so that it cannot be the drug itself
     * @param next  int position after it
     */
    private record Volume(ExactAmount most, boolean named, int next) {
    }

    private MixtureRules() {
    }

    /** {@code in 125 mL}, {@code dissolved in 100 mL}, {@code reconstitute with 5 mL}. */
    static int diluent(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        boolean mixes = tokens.in(i, MIXING);
        int at = mixes ? tokens.skip(i + 1, "the", "contents", "content", "of", "powder", "medication", "it") : i;
        boolean counted = scan.last() instanceof Dose count && count.unit().isCounted();
        int other = mixes && tokens.is(at, "with") && scan.has(Dose.class) ? afterOtherDrug(scan, at + 1) : NOT_MINE;
        if (other > 0) {
            return other;
        }
        Volume volume = tokens.is(at, "in", "into", "with") || (mixes || counted) && tokens.is(at, "to")
                ? volume(scan, at + 1) : null;
        if (volume == null) {
            return NOT_MINE;
        }
        Dose dose = scan.last(Dose.class);
        boolean within = tokens.is(at, "in", "into");
        // "5 mL BID with 10 mL at bedtime": a second dose
        boolean second = !within && scan.has(Schedule.class)
                && scan.schedules.schedule(volume.next()) != null;
        boolean mixed = mixes || volume.named() || within && dose == null
                || dose != null && !second && !dose.unit().isStrength()
                || dose != null && dose.unit().isStrength() && isNoDose(scan, at, volume);
        if (mixed) {
            return volume.next();
        }
        boolean either = within && dose != null && scan.product.isUnknown();
        if (either) {
            scan.doubt(SigDoubt.TWO_DOSES, at + 1);                                // "500 mg in 10 mL" of what?
        }
        return either ? volume.next() : NOT_MINE;
    }

    /** {@code mixed with 1 nebule Ventolin}, {@code mixed with 2 mL of salbutamol}: another drug and its amount. */
    private static int afterOtherDrug(SigPhraseScan scan, int i) {
        PhraseMatch<Dose> amount = scan.doses.dose(i);
        int name = amount == null ? i : scan.tokens.skip(amount.next(), "of");
        if (name > i && scan.isUnknownWord(name) && !SigVocabulary.isNearlyDosing(scan.tokens.at(name).word())) {
            return name + 1;
        }
        boolean unnamed = amount != null && amount.phrase().unit().isCounted()
                && amount.phrase().unit() != DoseUnit.MILLILITRE;
        if (unnamed) {
            scan.doubt(SigDoubt.TWO_DOSES, i);                                     // "1 nebule mixed with 1 nebule"
        }
        return unnamed ? amount.next() : NOT_MINE;
    }

    /** Whether the volume beside an amount of drug is what the drug is mixed with, and not a liquid that holds it. */
    private static boolean isNoDose(SigPhraseScan scan, int i, Volume volume) {
        boolean liquid = scan.product.is(ProductForm.Trait.LIQUID);
        boolean large = !LEAST_DRINK.isAbove(volume.most());
        boolean single = volume.most().sameValue(ExactAmount.ONE);
        return volume.named() || large || scan.tokens.is(i - 1, INTO_THE_BODY)
                || !liquid && (!scan.product.isUnknown() || single);
    }

    private static Volume volume(SigPhraseScan scan, int i) {
        SigTokens tokens = scan.tokens;
        int at = tokens.skip(i, "a", "the", "at", "least", "about", "up", "to", "no", "not", "more", "than");
        int afterCarrier = afterDiluentName(tokens, at);
        boolean prefixed = afterCarrier > at;
        AmountParser.Range amount = scan.amounts.range(prefixed ? afterCarrier : at);
        AmountParser.Unit unit = amount == null ? null : scan.amounts.unit(amount.next());
        if (unit == null || unit.unit() != DoseUnit.MILLILITRE) {
            return null;
        }
        ExactAmount most = amount.max().times(unit.scale());
        int of = tokens.is(unit.next(), "of") ? unit.next() + 1 : unit.next();
        if (tokens.is(of, INFUSIONS) || tokens.is(of, "infusion", "nacl", "sodium")) {
            int end = tokens.skip(of, INFUSIONS);
            end = tokens.skip(end, "infusion", "solution", "nacl", "sodium", "chloride");
            return new Volume(most, true, end);                                    // "in 100 mL NS"
        }
        int next = tokens.skip(of, "cold", "warm", "cool", "clear");
        if (tokens.in(next, SigVocabulary.DRINKS)) {
            next++;
            while (tokens.is(next, "or", "and", "/") && tokens.in(next + 1, SigVocabulary.DRINKS)) {
                next += 2;
            }
            return new Volume(most, true, next);
        }
        next = of;
        while (of > unit.next() && next < of + LONGEST_NAME && scan.isUnknownWord(next)) {
            next++;                                                                // "in 5 mL of apple sauce"
        }
        return new Volume(most, prefixed || next > of, next);
    }

    /** {@code sodium chloride 0.9 %}, {@code 0.9 % NaCl}, {@code normal saline}, {@code D5W} before a volume. */
    private static int afterDiluentName(SigTokens tokens, int i) {
        int at = tokens.isNumber(i) && tokens.is(i + 1, "%") ? i + 2 : i;
        int end = at;
        if (tokens.is(end, "sodium") && tokens.is(end + 1, "chloride")) {
            end += 2;
        } else if (tokens.is(end, "nacl", "ns", "d5w", "dextrose", "saline", "water")
                || tokens.is(end, "normal", "sterile") && tokens.is(end + 1, "saline", "water", "dextrose")) {
            end = tokens.skip(end, "normal", "sterile", "saline", "water", "dextrose", "nacl", "ns", "d5w");
        }
        if (end == at) {
            return i;
        }
        end = tokens.isNumber(end) && tokens.is(end + 1, "%") ? end + 2 : end;
        return tokens.skip(end, "solution", "iv", "infusion", ",", "(");
    }
}
