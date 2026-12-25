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

/**
 * Bundle of sub-parsers bound to one direction's {@link SigTokens} and {@link ProductForm},
 * together with cached first-dose lookup and unknown-word classification.
 *
 * @since 2026-12-25
 */
final class SigReaders {

    final SigTokens tokens;
    final ProductForm product;
    final AmountParser amounts;
    final ScheduleParser schedules;
    final SiteParser sites;
    final CycleParser cycles;
    final CourseParser courses;
    final EventLengthParser eventLengths;
    final EventDoseParser events;
    final DoseParser doses;
    final DoseSumParser sums;
    final AlternatingDoseParser alternatingDoses;
    final SupplyParser supplies;
    final AsideAmountParser asides;
    final NoteTimingParser timings;
    final NoteParser notes;
    final ConditionParser conditions;

    private Dose firstDose;
    /** Up to here there is no dose, so that a long text is searched once only. */
    private int firstDoseSearched;

    SigReaders(SigTokens tokens, ProductForm product) {
        this.tokens = tokens;
        this.product = product;
        amounts = new AmountParser(tokens, product);
        schedules = new ScheduleParser(tokens, amounts);
        cycles = new CycleParser(tokens, amounts, schedules);
        courses = new CourseParser(tokens, amounts, schedules, cycles);
        eventLengths = new EventLengthParser(tokens, amounts);
        events = new EventDoseParser(tokens, amounts);
        sites = new SiteParser(tokens, product, schedules, courses);
        sums = new DoseSumParser(tokens, amounts);
        doses = new DoseParser(tokens, product, amounts, sums, schedules, sites, courses);
        alternatingDoses = new AlternatingDoseParser(tokens, amounts, schedules, sites, doses);
        supplies = new SupplyParser(tokens, amounts, schedules);
        asides = new AsideAmountParser(tokens, amounts, schedules, doses);
        timings = new NoteTimingParser(tokens, amounts, schedules);
        notes = new NoteParser(tokens, amounts, schedules, doses);
        conditions = new ConditionParser(tokens, amounts, schedules, doses);
    }

    /**
     * The first dose of the whole direction, wherever the reader is: {@code For ear infection. 5 mL TID}. What the
     * pharmacy hands out is none: {@code Mitte 30 g}, and {@code , 30 g} at the end of the direction for a cream.
     *
     * @return Dose the dose, or {@code null} when none has a unit
     */
    Dose firstDose() {
        while (firstDose == null && !tokens.isEnd(firstDoseSearched)) {
            int i = firstDoseSearched;
            PhraseMatch<SigPhrase.Dispensed> supply = supplies.dispensed(i);
            PhraseMatch<Dose> dose = supply == null ? doses.dose(i) : null;
            firstDose = dose == null || isWeightAtTheEnd(i, dose) ? null : dose.phrase();
            firstDoseSearched = supply == null ? i + 1 : Math.max(i + 1, supply.next());
        }
        return firstDose;
    }

    private boolean isWeightAtTheEnd(int i, PhraseMatch<Dose> dose) {
        return product.is(ProductForm.Trait.TOPICAL) && dose.phrase().unit() == DoseUnit.GRAM
                && tokens.isEnd(dose.next()) && (tokens.is(i - 1, ",") || i > 0 && tokens.endsSentence(i - 1));
    }

    /**
     * Whether a word has no meaning in a direction, alone or with the words after it.
     *
     * @param i int position
     * @return boolean {@code true} for a name or a misspelling
     */
    boolean isUnknownWord(int i) {
        String word = tokens.at(i).word();
        return !word.isEmpty() && Character.isLetter(word.charAt(0)) && !SigVocabulary.hasMeaning(word)
                && schedules.schedule(i) == null && sites.route(i) == null && sites.site(i) == null;
    }
}
